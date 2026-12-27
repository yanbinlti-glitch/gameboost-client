package mobilev2

import (
	"encoding/binary"
	"encoding/hex"
	"encoding/json"
	"sync"
	"sync/atomic"
	"time"
)

const maxGameFlows = 48

type gameMonitor struct {
	mu         sync.Mutex
	seed       string
	flows      map[gameTuple]*gameFlow
	generation int64
	lost       atomic.Uint64
	retired    []gameFlow
}
type gameFlow struct {
	Ref                        string `json:"flow_ref"`
	Generation                 int64  `json:"generation"`
	Confidence                 string `json:"confidence"`
	Game                       string `json:"game,omitempty"`
	Protocol                   string `json:"protocol"`
	Core                       bool   `json:"core"`
	TunUp                      uint64 `json:"tun_up"`
	Tx                         uint64 `json:"tx"`
	Rx                         uint64 `json:"rx"`
	TxBytes                    uint64 `json:"tx_bytes"`
	RxBytes                    uint64 `json:"rx_bytes"`
	TunFailures                uint64 `json:"tun_failures"`
	FilterDrops                uint64 `json:"up_drops"`
	ResetIn                    uint64 `json:"reset_in"`
	ResetOut                   uint64 `json:"reset_out"`
	Fin                        uint64 `json:"fin"`
	AgeMs                      int64  `json:"sample_age_ms"`
	TxAgeMs                    int64  `json:"tx_age_ms"`
	RxAgeMs                    int64  `json:"rx_age_ms"`
	syn                        uint32
	hasSyn, ignore             bool
	last, txAt, rxAt, lookupAt time.Time
	lookups                    int
}

func (c *Client) EnableGameMonitor(leaseRef string) {
	if c.filter == nil {
		return
	}
	if leaseRef == "" {
		c.filter.game.Store(nil)
		return
	}
	if len(leaseRef) != 16 {
		return
	}
	if _, e := hex.DecodeString(leaseRef); e != nil {
		return
	}
	c.filter.game.Store(&gameMonitor{seed: leaseRef, flows: make(map[gameTuple]*gameFlow)})
}

// Called at the filter boundary. A contended reader drops an observation, never
// the actual packet. The next sample exposes the gap to the state machine.
func (m *gameMonitor) observe(packet []byte, down, delivered, failed bool) {
	h, ok := parseGameHeader(packet, down)
	if !ok || !h.core() {
		return
	}
	if !m.mu.TryLock() {
		m.lost.Add(1)
		return
	}
	defer m.mu.Unlock()
	now := time.Now()
	f := m.flows[h.tuple]
	syn := !down && h.flags&2 != 0
	if f != nil && (now.Sub(f.last) > 90*time.Second ||
		(h.tuple[0] == 17 && now.Sub(f.last) > 15*time.Second) ||
		(syn && (!f.hasSyn || f.syn != h.syn || f.Fin+f.ResetIn+f.ResetOut > 0))) {
		if f.Game != "" && now.Sub(f.last) <= 90*time.Second {
			if len(m.retired) < 8 {
				m.retired = append(m.retired, *f)
			} else {
				m.lost.Add(1)
			}
		}
		delete(m.flows, h.tuple)
		f = nil
	}
	if f == nil {
		if down {
			return
		}
		if len(m.flows) >= maxGameFlows {
			var drop gameTuple
			var oldest time.Time
			for key, other := range m.flows {
				if (other.ignore || now.Sub(other.last) > 90*time.Second) && (oldest.IsZero() || other.last.Before(oldest)) {
					oldest = other.last
					drop = key
				}
			}
			if oldest.IsZero() {
				m.lost.Add(1)
				return
			}
			delete(m.flows, drop)
		}
		m.generation++
		f = &gameFlow{Ref: gameRef(m.seed, h.tuple), Generation: m.generation, Protocol: "tcp", Confidence: "unknown",
			syn: h.syn, hasSyn: syn, Core: true}
		if f.Core {
			f.Confidence = "port"
		}
		if h.tuple[0] == 17 {
			f.Protocol = "udp"
		}
		m.flows[h.tuple] = f
	}
	f.last = now
	if f.ignore {
		return
	}
	business := h.size > 0 && h.flags&6 == 0
	if !down && business {
		f.TunUp++
	}
	if failed {
		if down {
			f.TunFailures++
		} else if business {
			f.FilterDrops++
		}
		return
	}
	if !delivered {
		return
	}
	if h.flags&4 != 0 {
		if down {
			f.ResetIn++
		} else {
			f.ResetOut++
		}
	}
	if h.flags&1 != 0 {
		f.Fin++
	}
	if !business {
		return
	}
	if down {
		f.Rx++
		f.RxBytes += uint64(h.size)
		f.rxAt = now
	} else {
		f.Tx++
		f.TxBytes += uint64(h.size)
		f.txAt = now
	}
}

// Local-only request for ConnectivityManager. No five-tuple is included in
// GameTelemetryJSON or the diagnostic API. A result binds to this generation.
func (c *Client) PendingGameOwnersJSON() string {
	if c.filter == nil {
		return ""
	}
	m := c.filter.game.Load()
	if m == nil {
		return ""
	}
	type query struct {
		Ref                   string `json:"flow_ref"`
		Generation            int64  `json:"generation"`
		IP, Remote            uint32
		LocalPort, RemotePort uint16
		Protocol              byte
	}
	var batch [8]query
	count := 0
	m.mu.Lock()
	now := time.Now()
	for key, f := range m.flows {
		if f.ignore || f.Game != "" || now.Sub(f.last) > 5*time.Second || f.lookups >= 5 ||
			(f.lookups > 0 && now.Sub(f.lookupAt) < time.Second) {
			continue
		}
		batch[count] = query{f.Ref, f.Generation, binary.BigEndian.Uint32(key[1:]), binary.BigEndian.Uint32(key[5:]),
			binary.BigEndian.Uint16(key[9:]), binary.BigEndian.Uint16(key[11:]), key[0]}
		count++
		f.lookups++
		f.lookupAt = now
		if count == len(batch) {
			break
		}
	}
	m.mu.Unlock()
	if count == 0 {
		return "[]"
	}
	b, _ := json.Marshal(batch[:count])
	return string(b)
}
func (c *Client) MarkGameOwner(ref string, generation int64, game string) {
	if c.filter == nil {
		return
	}
	m := c.filter.game.Load()
	if m == nil {
		return
	}
	m.mu.Lock()
	defer m.mu.Unlock()
	for _, f := range m.flows {
		if f.Generation != generation || f.Ref != ref || f.Game != "" || f.ignore {
			continue
		}
		switch game {
		case "coc", "cr", "bs", "hayday", "boombeach":
			f.Game = game
			f.Confidence = "owner"
		case "ignore":
			f.ignore = true
		}
		return
	}
}

func gameAge(now, at time.Time) int64 {
	if at.IsZero() {
		return -1
	}
	return now.Sub(at).Milliseconds()
}

func (c *Client) GameTelemetryJSON() string {
	if c.filter == nil {
		return ""
	}
	m := c.filter.game.Load()
	if m == nil {
		return ""
	}
	rows := make([]gameFlow, 0, maxGameFlows+8)
	m.mu.Lock()
	now := time.Now()
	rows = append(rows, m.retired...)
	m.retired = m.retired[:0]
	for key, f := range m.flows {
		if now.Sub(f.last) > 90*time.Second {
			delete(m.flows, key)
			continue
		}
		if !f.ignore && (f.Core || f.Game != "") {
			rows = append(rows, *f)
		}
	}
	m.mu.Unlock()
	for i := range rows {
		f := &rows[i]
		f.AgeMs = gameAge(now, f.last)
		f.TxAgeMs = gameAge(now, f.txAt)
		f.RxAgeMs = gameAge(now, f.rxAt)
	}
	b, _ := json.Marshal(map[string]any{"flows": rows, "gap_count": m.lost.Load()})
	return string(b)
}
