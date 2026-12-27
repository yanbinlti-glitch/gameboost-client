package mobilev2

import (
	"encoding/binary"
	"encoding/json"
	"io"
	"strings"
	"testing"
	"time"
)

func businessPacket(down bool, port uint16, flags byte, payload string) []byte {
	raw := make([]byte, 40+len(payload))
	raw[0] = 0x45
	raw[9] = 6
	binary.BigEndian.PutUint16(raw[2:], uint16(len(raw)))
	local, remote := []byte{10, 0, 0, 2}, []byte{8, 8, 8, 8}
	a, b := uint16(50000), port
	if down {
		local, remote = remote, local
		a, b = b, a
	}
	copy(raw[12:], local)
	copy(raw[16:], remote)
	binary.BigEndian.PutUint16(raw[20:], a)
	binary.BigEndian.PutUint16(raw[22:], b)
	raw[32] = 5 << 4
	raw[33] = flags
	copy(raw[40:], payload)
	return raw
}

type monitorDevice struct{ bad bool }

func (*monitorDevice) Read([]byte) (int, error) { return 0, io.EOF }
func (*monitorDevice) Close() error             { return nil }
func (d *monitorDevice) Write(b []byte) (int, error) {
	if d.bad {
		return 0, io.ErrClosedPipe
	}
	return len(b), nil
}
func TestGameObserverAdapterMatchesLandingButNeverReturnsPackets(t *testing.T) {
	dev := &monitorDevice{}
	f := &filteredTUN{tun: dev, packetMTU: 1350}
	c := &Client{filter: f}
	if c.GameTelemetryJSON() != "" {
		t.Fatal("must be off by default")
	}
	c.EnableGameMonitor("0123456789abcdef")
	packet := businessPacket(false, 9339, 0x18, "payload-do-not-export")
	out := make([]byte, 1350)
	if n := f.filterRead(out, packet); n != len(packet) || string(out[:n]) != string(packet) {
		t.Fatal("packet changed")
	}
	var lookups []map[string]any
	if json.Unmarshal([]byte(c.PendingGameOwnersJSON()), &lookups) != nil || len(lookups) != 1 {
		t.Fatal("missing local lookup")
	}
	ref := "9aa2d3fe46d01951"
	if lookups[0]["flow_ref"] != ref {
		t.Fatal("cross-host reference mismatch")
	}
	c.MarkGameOwner(ref, 11, "coc")
	if strings.Contains(c.GameTelemetryJSON(), "owner") {
		t.Fatal("stale UID lookup")
	}
	c.MarkGameOwner(ref, 1, "coc")
	for _, p := range [][]byte{businessPacket(true, 9339, 0x10, ""), businessPacket(true, 9339, 0x18, "abc")} {
		if n, e := f.Write(p); n != len(p) || e != nil {
			t.Fatal("write changed")
		}
	}
	dev.bad = true
	if _, e := f.Write(businessPacket(true, 9339, 0x18, "lost")); e == nil {
		t.Fatal("write failure hidden")
	}
	dev.bad = false
	_, _ = f.Write(businessPacket(true, 9339, 0x04, ""))
	s := c.GameTelemetryJSON()
	for _, bad := range []string{"payload", "50000", "8.8.8.8", "0123456789abcdef", "local_addr", "remote_addr", "UID", "key"} {
		if strings.Contains(s, bad) {
			t.Fatal("sensitive data exported", bad)
		}
	}
	for _, want := range []string{ref, "\"confidence\":\"owner\"", "\"game\":\"coc\"", "\"tx\":1", "\"rx\":1", "\"rx_bytes\":3", "\"reset_in\":1", "\"tun_failures\":1"} {
		if !strings.Contains(s, want) {
			t.Fatalf("missing %s in %s", want, s)
		}
	}
	c.EnableGameMonitor("")
	if c.GameTelemetryJSON() != "" {
		t.Fatal("monitor still active")
	}
}
func TestGameObserverSkipsControlAndIsBounded(t *testing.T) {
	c := &Client{filter: &filteredTUN{}}
	c.EnableGameMonitor("0123456789abcdef")
	m := c.filter.game.Load()
	for _, port := range []uint16{53, 853, 443, 80} {
		m.observe(businessPacket(false, port, 0x18, "data"), false, true, false)
	}
	for i := 0; i < 40; i++ {
		m.observe(make([]byte, i), false, true, false)
	}
	m.observe(businessPacket(false, 9339, 0x10, ""), false, true, false)
	if len(m.flows) != 0 {
		t.Fatal("control packets counted")
	}
	for i := 0; i < 1000; i++ {
		m.observe(businessPacket(false, uint16(2000+i), 0x18, "xyz"), false, true, false)
	}
	if len(m.flows) > 0 || m.lost.Load() != 0 {
		t.Fatal("unrelated ports occupied the game window")
	}
	for i := 0; i < 1000; i++ {
		p := businessPacket(false, 9339, 0x18, "x")
		binary.BigEndian.PutUint16(p[20:], uint16(40000+i))
		m.observe(p, false, true, false)
	}
	if len(m.flows) > 48 || m.lost.Load() == 0 {
		t.Fatal("unbounded state or missing gap")
	}
	m.mu.Lock()
	done := make(chan struct{})
	go func() { m.observe(businessPacket(false, 9339, 0x18, "u"), false, true, false); close(done) }()
	select {
	case <-done:
	case <-time.After(time.Second):
		t.Fatal("monitor blocked packets")
	}
	m.mu.Unlock()
}
func BenchmarkGameObserver(b *testing.B) {
	p := businessPacket(false, 9339, 0x18, "test payload")
	for _, state := range []string{"off", "on"} {
		b.Run(state, func(b *testing.B) {
			c := &Client{filter: &filteredTUN{}}
			if state == "on" {
				c.EnableGameMonitor("0123456789abcdef")
			}
			b.ReportAllocs()
			b.ResetTimer()
			for j := 0; j < b.N; j++ {
				if m := c.filter.game.Load(); m != nil {
					m.observe(p, false, true, false)
				}
			}
		})
	}
}
