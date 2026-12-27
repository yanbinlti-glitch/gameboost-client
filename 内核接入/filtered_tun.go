package mobilev2

import (
	"duola/kernel/internal/v2/pool"
	"duola/kernel/internal/v2/server"
	"duola/kernel/internal/v2/transport"
	"io"
	"net/netip"
	"sync"
	"sync/atomic"
	"time"
)

type tunRead struct {
	packet []byte
	err    error
}

// GameBoost owns filtering and device identity. Duola handles the encrypted
// transport. Keep fragment and hostname state local to one active TUN.
type filteredTUN struct {
	tun                               io.ReadWriteCloser
	address                           netip.Addr
	policy                            transport.Policy
	packetMTU                         int
	mu                                sync.Mutex
	writeMu                           sync.Mutex
	closing                           atomic.Bool
	done                              chan struct{}
	readerDone                        chan struct{}
	received                          chan tunRead
	generated                         chan []byte
	check                             *time.Ticker
	pending                           [][]byte // Owned by the TUN consumer.
	game                              atomic.Pointer[gameMonitor]
	google                            googleFilter
	googleBillingDisabled             bool
	gameGraceUntil, lastGameTrafficAt time.Time
	closeOnce                         sync.Once
	closeErr                          error
}

func newFilteredTUN(tun io.ReadWriteCloser, address netip.Addr, mtu int, policy transport.Policy) *filteredTUN {
	f := &filteredTUN{
		tun: tun, address: address, policy: policy, packetMTU: mtu,
		done: make(chan struct{}), readerDone: make(chan struct{}),
		received: make(chan tunRead), check: time.NewTicker(25 * time.Millisecond), generated: make(chan []byte, 16),
		gameGraceUntil: time.Now().Add(gameInitialGrace),
	}
	go f.readDevice()
	return f
}

func (f *filteredTUN) readDevice() {
	defer close(f.readerDone)
	for {
		raw := pool.GetWireBuf()
		n, err := f.tun.Read(raw)
		if server.Temporary(err) {
			pool.PutWireBuf(raw)
			select {
			case <-f.done:
				return
			case <-time.After(time.Millisecond):
				continue
			}
		}
		select {
		case <-f.done:
			pool.PutWireBuf(raw)
			return
		case f.received <- tunRead{raw[:n], err}:
			if err != nil {
				return
			}
		}
	}
}

func (f *filteredTUN) Read(dst []byte) (int, error) {
	for {
		if f.closing.Load() {
			return 0, io.EOF
		}
		if len(f.pending) != 0 {
			packet := f.pending[0]
			f.pending[0] = nil
			f.pending = f.pending[1:]
			return copy(dst, packet), nil
		}
		select {
		case <-f.done:
			return 0, io.EOF
		case packet := <-f.generated:
			return copy(dst, packet), nil
		case read := <-f.received:
			if read.err != nil {
				pool.PutWireBuf(read.packet)
				return 0, read.err
			}
			n := f.filterRead(dst, read.packet)
			pool.PutWireBuf(read.packet)
			if n > 0 {
				return n, nil
			}
		case now := <-f.check.C:
			f.mu.Lock()
			for _, packet := range f.expiredGooglePending(now) {
				f.pending = append(f.pending, filterPacketChunks(packet, f.packetMTU)...)
			}
			f.checkGoogleActivity(now)
			f.mu.Unlock()
		}
	}
}

func (f *filteredTUN) filterRead(dst, raw []byte) int {
	if len(raw) < 20 || (f.address.IsValid() && netip.AddrFrom4([4]byte(raw[12:16])) != f.address) {
		return 0
	}
	f.mu.Lock()
	packets, reply := f.filterGoogle(raw, time.Now())
	f.mu.Unlock()
	if observer := f.game.Load(); observer != nil {
		// An empty result alone may be deferred filtering. Only a locally
		// generated rejection is explicit evidence of a filtered upload.
		observer.observe(raw, false, len(packets) > 0, len(packets) == 0 && len(reply) != 0)
	}
	f.writeTun(reply)
	if len(packets) == 0 {
		return 0
	}
	for _, packet := range packets[1:] {
		f.pending = append(f.pending, append([]byte(nil), packet...))
	}
	return copy(dst, packets[0])
}

func (f *filteredTUN) writeTun(packet []byte) {
	if len(packet) == 0 || f.tun == nil || f.closing.Load() {
		return
	}
	f.writeMu.Lock()
	defer f.writeMu.Unlock()
	_, _ = f.writePacket(packet)
}

func (f *filteredTUN) writePacket(packet []byte) (int, error) {
	if deadline, ok := f.tun.(interface{ SetWriteDeadline(time.Time) error }); ok {
		_ = deadline.SetWriteDeadline(time.Now().Add(25 * time.Millisecond))
	}
	return f.tun.Write(packet)
}

func (f *filteredTUN) Write(packet []byte) (int, error) {
	f.mu.Lock()
	ready := f.filteredGoogleReplies(packet, time.Now())
	f.mu.Unlock()
	f.writeMu.Lock()
	defer f.writeMu.Unlock()
	for _, part := range ready {
		n, err := f.writePacket(part)
		if err != nil || n != len(part) {
			// Only an untouched whole packet can be safely retried. Do not
			// replay a fragment that the device already accepted.
			if len(ready) == 1 && n == 0 && server.Temporary(err) {
				return 0, err
			}
			if observer := f.game.Load(); observer != nil {
				observer.observe(packet, true, false, true)
			}
			return n, io.ErrShortWrite
		}
	}
	if observer := f.game.Load(); observer != nil && len(ready) > 0 {
		observer.observe(packet, true, true, false)
	}
	return len(packet), nil
}

func (f *filteredTUN) Close() error {
	f.closeOnce.Do(func() {
		f.closing.Store(true)
		close(f.done)
		f.check.Stop()
		f.closeErr = f.tun.Close()
		<-f.readerDone
	})
	return f.closeErr
}

func (c *Client) SetGoogleBillingEnabled(enabled bool) {
	if c.filter != nil {
		c.filter.SetGoogleBillingEnabled(enabled)
	}
}

func (c *Client) NotifyGameStarted() {
	if c.filter != nil {
		c.filter.NotifyGameStarted()
	}
}
