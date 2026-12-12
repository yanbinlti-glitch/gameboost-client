package mobilev2

import (
	"bytes"
	"encoding/binary"
	"net/netip"
	"os"
	"testing"
	"time"
)

func TestDownloadDomainsBlockedOnDNSHTTPSAndSegmentedHTTP(t *testing.T) {
	now := time.Now()
	for _, name := range []string{"xn--ngstr-lra8j.com", "a.xn--ngstr-lra8j.com", "x.gvt3.com", "googlezip.net", "cdn.googlezip.net", "a.dl.google.com"} {
		for _, protocol := range []string{"dns", "tls", "http"} {
			c := filteredTUN{gameGraceUntil: now.Add(gameInitialGrace)}
			packet := dnsPacket(name)
			if protocol == "tls" {
				packet = filterTCP(tlsHello(name), 100, 0x18)
			}
			if protocol == "http" {
				header := []byte("GET /app.apk HTTP/1.1\r\nhOsT: " + name + ":80\r\n\r\n")
				first := filterTCP(header[:12], 100, 0x18)
				binary.BigEndian.PutUint16(first[22:], 80)
				if ready, _ := c.filterGoogle(first, now); len(ready) != 0 {
					t.Fatal("partial HTTP header leaked")
				}
				packet = filterTCP(header[12:], 112, 0x18)
				binary.BigEndian.PutUint16(packet[22:], 80)
			}
			ready, reject := c.filterGoogle(packet, now)
			if len(ready) != 0 || len(reject) == 0 {
				t.Fatalf("%s %s leaked", protocol, name)
			}
		}
	}
	if googleDomainPolicy("xn--ngstr-lra8j.com.evil.test") != googleUnrestricted {
		t.Fatal("domain boundary broken")
	}
}

func TestEncryptedEscapePortsRejectedAndGameTLSReleasedImmediately(t *testing.T) {
	now := time.Now()
	c := filteredTUN{gameGraceUntil: now.Add(gameInitialGrace)}
	dot := filterTCP(nil, 100, 2)
	binary.BigEndian.PutUint16(dot[22:], 853)
	if ready, reject := c.filterGoogle(dot, now); len(ready) != 0 || len(reject) != 40 || reject[33]&4 == 0 {
		t.Fatal("DoT escaped")
	}
	if ready, reject := c.filterGoogle(gameUDP(443), now); len(ready) != 0 || len(reject) == 0 || reject[9] != 1 {
		t.Fatal("QUIC escaped")
	}
	for _, payload := range [][]byte{tlsHello("game.supercell.com"), []byte("ordinary game bytes"), {23, 3, 3, 0, 0}} {
		c := filteredTUN{gameGraceUntil: now.Add(gameInitialGrace)}
		packet := filterTCP(payload, 100, 0x18)
		ready, reject := c.filterGoogle(packet, now)
		if reject != nil || len(ready) != 1 || !bytes.Equal(packet, ready[0]) {
			t.Fatal("non-Google TLS stalled")
		}
	}
}

func TestGoogleDownloadPerFlowAndGlobalCircuitBreakers(t *testing.T) {
	for _, cached := range []bool{false, true} {
		now := time.Now()
		reader, writer, err := os.Pipe()
		if err != nil {
			t.Fatal(err)
		}
		c := filteredTUN{tun: writer, gameGraceUntil: now.Add(2 * time.Minute)}
		if cached {
			c.google.addresses = map[netip.Addr]googleAddress{netip.MustParseAddr("192.0.2.99"): {googleOther, now.Add(time.Minute)}}
		}
		for i := 0; i < 5; i++ {
			globalTripped := false
			local := uint16(42000 + i)
			name := "fonts.gstatic.com"
			if cached {
				name = ""
			}
			request := filterTCP(tlsHello(name), 100, 0x18)
			binary.BigEndian.PutUint16(request[20:], local)
			ready, _ := c.filterGoogle(request, now)
			if len(ready) != 1 {
				t.Fatalf("billing handshake blocked before quota: %d", i)
			}
			for size := 0; size < googleFlowLimit; size += 8192 {
				incoming := replyPacket(filterTCP(make([]byte, 8192), 1000+uint32(size), 0x18))
				binary.BigEndian.PutUint16(incoming[22:], local)
				exceedsWindow := c.google.bytes+8192 > googleWindowLimit
				allowed := c.inspectGoogleReply(incoming, now)
				if exceedsWindow && !allowed {
					globalTripped = true
					break
				}
				if !allowed || exceedsWindow {
					t.Fatalf("cut off before exact threshold flow=%d bytes=%d", i, size)
				}
			}
			if !globalTripped {
				incoming := replyPacket(filterTCP([]byte{1}, 1000+googleFlowLimit, 0x18))
				binary.BigEndian.PutUint16(incoming[22:], local)
				if c.inspectGoogleReply(incoming, now) {
					t.Fatal("over-quota payload leaked")
				}
			}
			reset := make([]byte, 40)
			reader.SetReadDeadline(time.Now().Add(time.Second))
			if n, err := reader.Read(reset); err != nil || n != 40 || reset[33]&4 == 0 || transportChecksum(reset) != 0 {
				t.Fatal("missing/invalid local RST", err)
			}
			// Four connections, including the crossing packet, exceed the shared window.
			if i == 3 {
				break
			}
		}
		newRequest := filterTCP(tlsHello("fonts.gstatic.com"), 100, 0x18)
		binary.BigEndian.PutUint16(newRequest[20:], 43000)
		if ready, reject := c.filterGoogle(newRequest, now.Add(time.Second)); len(ready) != 1 || reject != nil {
			t.Fatal("quota must not reject unrelated handshake")
		}
		if quotaReply(&c, 43000, 1, now.Add(time.Second)) {
			t.Fatal("new data escaped ordinary shared quota")
		}
		binary.BigEndian.PutUint16(newRequest[20:], 43001)
		if ready, _ := c.filterGoogle(newRequest, now.Add(61*time.Second)); len(ready) != 1 {
			t.Fatal("sliding window did not recover")
		}
		reader.Close()
		writer.Close()
	}
}

func TestIPv4FragmentsCannotBypassDownloadInspection(t *testing.T) {
	now := time.Now()
	for _, port := range []uint16{80, 443, 853} {
		payload := tlsHello("cdn.googlezip.net")
		if port == 80 {
			payload = []byte("GET / HTTP/1.1\r\nHost: cdn.googlezip.net\r\n\r\n")
		}
		p := filterTCP(payload, 100, 0x18)
		binary.BigEndian.PutUint16(p[22:], port)
		parts := filterPacketChunks(p, 52)
		c := filteredTUN{gameGraceUntil: now.Add(gameInitialGrace)}
		for i := len(parts) - 1; i >= 0; i-- {
			ready, reject := c.filterGoogle(parts[i], now)
			if len(ready) != 0 {
				t.Fatal("fragmented blocked download escaped")
			}
			if i == 0 && len(reject) != 40 {
				t.Fatal("reassembled download not reset")
			}
		}
	}
	p := gameUDP(443)
	p = append(p, make([]byte, 80)...)
	binary.BigEndian.PutUint16(p[2:], uint16(len(p)))
	binary.BigEndian.PutUint16(p[24:], uint16(len(p)-20))
	c := filteredTUN{}
	parts := filterPacketChunks(p, 52)
	for i, part := range parts {
		ready, reject := c.filterGoogle(part, now)
		if len(ready) != 0 {
			t.Fatal("fragmented QUIC escaped")
		}
		if i == len(parts)-1 && len(reject) == 0 {
			t.Fatal("fragmented QUIC not rejected")
		}
	}
}

func TestGoogleWindowAndFragmentMemoryAreBounded(t *testing.T) {
	now := time.Now()
	var f googleFilter
	for i := 0; i < 10000; i++ {
		f.addDownload(1, now.Add(time.Duration(i)*time.Microsecond))
	}
	if len(f.traffic) > 4096 || f.bytes != 10000 {
		t.Fatal("window grew or lost bytes")
	}
	f.addDownload(0, now.Add(time.Minute+time.Second))
	if f.bytes != 0 {
		t.Fatal("window retained expired bytes")
	}
	var fragments filterFragments
	p := filterPacketChunks(filterTCP(make([]byte, 100), 100, 0x18), 52)[0]
	for i := 0; i < 100; i++ {
		binary.BigEndian.PutUint16(p[4:], uint16(i))
		fragments.assemble(p, now)
	}
	if len(fragments) != 16 {
		t.Fatal("unbounded fragment memory")
	}
	fragments.assemble(p, now.Add(4*time.Second))
	if len(fragments) != 1 {
		t.Fatal("expired fragments retained")
	}
}

func TestFragmentedGoogleRepliesAreCountedBeforeDeliveryAndRespectMTU(t *testing.T) {
	now := time.Now()
	c := filteredTUN{gameGraceUntil: now.Add(gameInitialGrace), packetMTU: 1280}
	c.filterGoogle(filterTCP(tlsHello("accounts.google.com"), 100, 0x18), now)
	incoming := replyPacket(filterTCP(make([]byte, 8192), 1000, 0x18))
	parts := filterPacketChunks(incoming, 1280)
	for i, part := range parts {
		ready := c.filteredGoogleReplies(part, now)
		if i < len(parts)-1 && len(ready) != 0 {
			t.Fatal("uninspected fragment delivered")
		}
		if i == len(parts)-1 {
			if len(ready) != len(parts) {
				t.Fatal("allowed datagram not refragmented")
			}
			for _, p := range ready {
				if len(p) > 1280 || internetChecksum(p[:20]) != 0 {
					t.Fatal("invalid output fragment")
				}
			}
		}
	}
	if c.google.billing.bytes != 8192 || c.google.bytes != 0 {
		t.Fatal("fragmented response evaded download counter")
	}
	for _, flow := range c.google.flows {
		flow.billing.add(billingFlowLimit, now, billingFlowLimit)
	}
	for _, part := range filterPacketChunks(incoming, 1280) {
		if len(c.filteredGoogleReplies(part, now)) != 0 {
			t.Fatal("over-quota fragmented download delivered")
		}
	}
}
