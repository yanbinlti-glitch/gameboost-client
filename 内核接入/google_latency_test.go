package mobilev2

import (
	"bytes"
	"net/netip"
	"testing"
	"time"
)

func TestUnknownClientHelloReleasesAt200msWithoutAnotherTUNPacket(t *testing.T) {
	now := time.Now()
	c := filteredTUN{}
	packet := filterTCP(tlsHello("game.supercell.com")[:17], 100, 0x18)
	ready, reject := c.filterGoogle(packet, now)
	if len(ready) != 0 || reject != nil {
		t.Fatal("fragment was not held")
	}
	if len(c.expiredGooglePending(now.Add(199*time.Millisecond))) != 0 {
		t.Fatal("deadline fired early")
	}
	ready = c.expiredGooglePending(now.Add(200 * time.Millisecond))
	if len(ready) != 1 || !bytes.Equal(ready[0], packet) {
		t.Fatal("partial hello stuck after 200ms")
	}
	if len(c.expiredGooglePending(now.Add(time.Second))) != 0 {
		t.Fatal("pending released twice")
	}
	for _, flow := range c.google.flows {
		if flow.hello != nil || flow.pending != nil {
			t.Fatal("buffers retained")
		}
	}
}

func TestGameDomainsBypassGoogleQuotasEvenOnSharedDNSAddress(t *testing.T) {
	for _, domain := range []string{"supercell.com", "cdn.supercell.com", "clashofclans.com", "login.clashofclans.com", "clashroyale.com", "brawlstars.com"} {
		now := time.Now()
		c := filteredTUN{googleBillingDisabled: true}
		c.google.bytes = googleWindowLimit + 1
		c.google.addresses = map[netip.Addr]googleAddress{netip.MustParseAddr("192.0.2.99"): {googleMedia, now.Add(time.Minute)}}
		// TCP must reach SNI classification even if a DNS alias shares a blocked IP.
		syn := filterTCP(nil, 99, 2)
		if ready, reject := c.filterGoogle(syn, now); len(ready) != 1 || reject != nil {
			t.Fatal("shared-IP SYN blocked")
		}
		if !c.inspectGoogleReply(replyPacket(filterTCP(nil, 1000, 0x12)), now) {
			t.Fatal("shared-IP SYN-ACK blocked")
		}
		request := filterTCP(tlsHello(domain), 100, 0x18)
		ready, reject := c.filterGoogle(request, now)
		if len(ready) != 1 || reject != nil {
			t.Fatal("game SNI inherited Google block", domain)
		}
		for i := range 80 {
			reply := replyPacket(filterTCP(bytes.Repeat([]byte{1}, 8192), uint32(1000+i*8192), 0x18))
			if !c.inspectGoogleReply(reply, now) {
				t.Fatal("game download hit Google fuse", domain)
			}
		}
		if c.google.bytes != googleWindowLimit+1 {
			t.Fatal("game bytes charged to Google quota")
		}
	}
}

func TestNonHelloAndSaturatedUnknownFlowsDoNotStallGames(t *testing.T) {
	now := time.Now()
	c := filteredTUN{}
	for _, payload := range [][]byte{[]byte("ordinary game bytes"), {23, 3, 3, 0, 0}, {22, 3, 3, 0, 8, 2}} {
		c.google.flows = nil
		ready, reject := c.filterGoogle(filterTCP(payload, 100, 0x18), now)
		if len(ready) != 1 || reject != nil {
			t.Fatal("non-ClientHello data held")
		}
	}
	c.google.flows = make(map[flowKey]*googleFlow)
	for i := range maxGoogleFlows {
		c.google.flows[flowKey{localPort: uint16(i)}] = &googleFlow{identified: true}
	}
	if ready, reject := c.filterGoogle(filterTCP(tlsHello("cdn.supercell.com"), 100, 0x18), now); len(ready) != 1 || reject != nil {
		t.Fatal("flow cache exhaustion reset game")
	}
}
