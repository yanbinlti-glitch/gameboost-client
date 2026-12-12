package mobilev2

import (
	"bytes"
	"encoding/binary"
	"os"
	"strings"
	"sync"
	"testing"
	"time"
)

func tlsHello(name string) []byte {
	serverName := []byte{0, 0, 0, 0, 0}
	binary.BigEndian.PutUint16(serverName, uint16(len(name)+3))
	binary.BigEndian.PutUint16(serverName[3:], uint16(len(name)))
	serverName = append(serverName, name...)
	extension := []byte{0, 0, 0, 0}
	binary.BigEndian.PutUint16(extension[2:], uint16(len(serverName)))
	extension = append(extension, serverName...)
	body := make([]byte, 35)
	body[0], body[1] = 3, 3
	body = append(body, 0, 2, 0x13, 1, 1, 0, byte(len(extension)>>8), byte(len(extension)))
	body = append(body, extension...)
	hello := []byte{1, byte(len(body) >> 16), byte(len(body) >> 8), byte(len(body))}
	hello = append(hello, body...)
	record := []byte{22, 3, 1, byte(len(hello) >> 8), byte(len(hello))}
	return append(record, hello...)
}

func filterTCP(payload []byte, seq uint32, flags byte) []byte {
	packet := make([]byte, 40+len(payload))
	packet[0], packet[8], packet[9] = 0x45, 64, 6
	binary.BigEndian.PutUint16(packet[2:], uint16(len(packet)))
	copy(packet[12:16], []byte{10, 78, 0, 2})
	copy(packet[16:20], []byte{192, 0, 2, 99})
	binary.BigEndian.PutUint16(packet[20:], 42000)
	binary.BigEndian.PutUint16(packet[22:], 443)
	binary.BigEndian.PutUint32(packet[24:], seq)
	binary.BigEndian.PutUint32(packet[28:], 1000)
	packet[32], packet[33] = 5<<4, flags
	copy(packet[40:], payload)
	binary.BigEndian.PutUint16(packet[36:], transportChecksum(packet))
	binary.BigEndian.PutUint16(packet[10:], internetChecksum(packet[:20]))
	return packet
}

func dnsPacket(name string) []byte {
	dns := make([]byte, 12)
	dns[0], dns[2], dns[5] = 7, 1, 1
	for _, label := range strings.Split(name, ".") {
		dns = append(dns, byte(len(label)))
		dns = append(dns, label...)
	}
	dns = append(dns, 0, 0, 1, 0, 1)
	packet := make([]byte, 28+len(dns))
	packet[0], packet[8], packet[9] = 0x45, 64, 17
	binary.BigEndian.PutUint16(packet[2:], uint16(len(packet)))
	copy(packet[12:16], []byte{10, 78, 0, 2})
	copy(packet[16:20], []byte{8, 8, 8, 8})
	binary.BigEndian.PutUint16(packet[20:], 42000)
	binary.BigEndian.PutUint16(packet[22:], 53)
	binary.BigEndian.PutUint16(packet[24:], uint16(8+len(dns)))
	copy(packet[28:], dns)
	return packet
}

func TestGoogleDomainPoliciesAndChecksums(t *testing.T) {
	for _, name := range []string{"play-lh.googleusercontent.com", "x.ggpht.com", "x.gvt1.com", "x.gvt2.com", "dl.google.com"} {
		c := filteredTUN{gameGraceUntil: time.Now().Add(gameInitialGrace)}
		packets, reply := c.filterGoogle(filterTCP(tlsHello(name), 100, 0x18), time.Now())
		if len(packets) != 0 || len(reply) != 40 || reply[33]&4 == 0 {
			t.Fatal("media not rejected", name)
		}
		if internetChecksum(reply[:20]) != 0 || transportChecksum(reply) != 0 {
			t.Fatal("invalid reset checksum")
		}
		packets, reply = c.filterGoogle(dnsPacket(name), time.Now())
		if len(packets) != 0 || len(reply) < 40 || reply[31]&0x0f != 3 {
			t.Fatal("DNS not rejected", name)
		}
		if transportChecksum(reply) != 0 {
			t.Fatal("invalid DNS response checksum")
		}
	}
	for _, name := range []string{"store.supercell.com", "play.googleapis.com.evil.test", "x.android.pool.ntp.org"} {
		c := filteredTUN{gameGraceUntil: time.Now().Add(gameInitialGrace)}
		packets, reply := c.filterGoogle(filterTCP(tlsHello(name), 100, 0x18), time.Now())
		if len(packets) != 1 || reply != nil {
			t.Fatal("unrelated domain rejected", name)
		}
	}
}

func TestBillingGatesAndFragmentedClientHello(t *testing.T) {
	for _, name := range []string{"play.googleapis.com", "play-fe.googleapis.com", "android.clients.google.com", "payments.google.com", "wallet.google.com", "accounts.google.com", "oauth2.googleapis.com", "www.googleapis.com"} {
		for _, disabled := range []bool{false, true} {
			c := filteredTUN{gameGraceUntil: time.Now().Add(gameInitialGrace)}
			c.SetGoogleBillingEnabled(!disabled)
			hello := tlsHello(name)
			first, second := filterTCP(hello[:17], 100, 0x18), filterTCP(hello[17:], 117, 0x18)
			packets, reply := c.filterGoogle(first, time.Now())
			if len(packets) != 0 || reply != nil {
				t.Fatal("incomplete SNI was forwarded")
			}
			packets, reply = c.filterGoogle(second, time.Now())
			if disabled {
				if len(packets) != 0 || len(reply) != 40 {
					t.Fatal("disabled billing escaped", name)
				}
			} else if len(packets) != 2 || reply != nil || !bytes.Equal(packets[0], first) || !bytes.Equal(packets[1], second) {
				t.Fatal("allowed fragmented hello was not released", name)
			}
		}
	}
	c := filteredTUN{gameGraceUntil: time.Now().Add(gameInitialGrace)}
	c.SetGoogleBillingEnabled(false)
	packets, reply := c.filterGoogle(filterTCP(tlsHello("play.googleapis.com"), 100, 0x18), time.Now())
	if len(packets) != 0 || len(reply) != 40 {
		t.Fatal("billing switch was ignored")
	}
}

func TestSetterImmediatelyResetsIdentifiedConnection(t *testing.T) {
	reader, writer, err := os.Pipe()
	if err != nil {
		t.Fatal(err)
	}
	defer reader.Close()
	defer writer.Close()
	c := &filteredTUN{tun: writer, gameGraceUntil: time.Now().Add(gameInitialGrace)}
	packets, reply := c.filterGoogle(filterTCP(tlsHello("play.googleapis.com"), 100, 0x18), time.Now())
	if len(packets) != 1 || reply != nil {
		t.Fatal("default gate must permit billing")
	}
	c.SetGoogleBillingEnabled(false)
	reset := make([]byte, 40)
	reader.SetReadDeadline(time.Now().Add(time.Second))
	if n, err := reader.Read(reset); err != nil || n != 40 || reset[33]&4 == 0 {
		t.Fatal("setter did not inject immediate reset", err)
	}
	packets, _ = c.filterGoogle(filterTCP([]byte{23, 3, 3, 0, 0}, 300, 0x18), time.Now())
	if len(packets) != 0 {
		t.Fatal("existing blocked TLS connection leaked")
	}
}

func TestSetterRejectsOutstandingBillingDNS(t *testing.T) {
	reader, writer, err := os.Pipe()
	if err != nil {
		t.Fatal(err)
	}
	defer reader.Close()
	defer writer.Close()
	c := &filteredTUN{tun: writer, gameGraceUntil: time.Now().Add(gameInitialGrace)}
	query := dnsPacket("accounts.google.com")
	c.filterGoogle(query, time.Now())
	c.SetGoogleBillingEnabled(false)
	reader.SetReadDeadline(time.Now().Add(time.Second))
	reply := make([]byte, 1400)
	n, err := reader.Read(reply)
	if err != nil || n < 40 || reply[31]&0x0f != 3 {
		t.Fatal("pending DNS not rejected by setter", err)
	}
}

func TestClientHelloAcrossRecordsAndOutOfOrderSegments(t *testing.T) {
	hello := tlsHello("play-lh.googleusercontent.com")
	part := hello[5:20]
	records := append([]byte{22, 3, 1, 0, byte(len(part))}, part...)
	part = hello[20:]
	records = append(records, 22, 3, 1, byte(len(part)>>8), byte(len(part)))
	records = append(records, part...)
	if name, complete := clientHelloServerName(records); !complete || name != "play-lh.googleusercontent.com" {
		t.Fatal("TLS record assembly failed")
	}
	c := filteredTUN{gameGraceUntil: time.Now().Add(gameInitialGrace)}
	c.filterGoogle(filterTCP(nil, 99, 2), time.Now())
	packets, reply := c.filterGoogle(filterTCP(hello[17:], 117, 0x18), time.Now())
	if len(packets) > 0 || reply != nil {
		t.Fatal("out-of-order tail escaped")
	}
	packets, reply = c.filterGoogle(filterTCP(hello[:17], 100, 0x18), time.Now())
	if len(packets) > 0 || len(reply) != 40 {
		t.Fatal("assembled out-of-order SNI not rejected")
	}
}

func TestDNSCacheOnlyAcceptsMatchingQueries(t *testing.T) {
	c := filteredTUN{gameGraceUntil: time.Now().Add(gameInitialGrace)}
	query := dnsPacket("play.googleapis.com")
	answer := replyIPv4(query, 17, len(query)-20+16)
	copy(answer[20:22], query[22:24])
	copy(answer[22:24], query[20:22])
	binary.BigEndian.PutUint16(answer[24:26], uint16(len(answer)-20))
	copy(answer[28:], query[28:])
	answer[30], answer[31], answer[35] = 0x81, 0x80, 1
	copy(answer[len(query):], []byte{0xc0, 12, 0, 1, 0, 1, 0, 0, 0, 60, 0, 4, 192, 0, 2, 99})
	c.inspectGoogleReply(answer, time.Now())
	if len(c.google.addresses) != 0 {
		t.Fatal("unsolicited DNS answer trusted")
	}
	c.filterGoogle(query, time.Now())
	c.inspectGoogleReply(answer, time.Now())
	if len(c.google.addresses) != 1 {
		t.Fatal("matching DNS answer not cached")
	}
	c.SetGoogleBillingEnabled(false)
	packets, reply := c.filterGoogle(filterTCP(nil, 100, 2), time.Now())
	if len(packets) != 1 || len(reply) != 0 {
		t.Fatal("shared-address SYN must reach SNI classification")
	}
}

func TestGoogleControlsAreConcurrentSafe(t *testing.T) {
	c := filteredTUN{gameGraceUntil: time.Now().Add(gameInitialGrace)}
	var workers sync.WaitGroup
	for worker := range 4 {
		workers.Add(1)
		go func() {
			defer workers.Done()
			for step := range 100 {
				c.SetGoogleBillingEnabled((step+worker)%2 == 0)
				c.NotifyGameStarted()
				c.mu.Lock()
				c.filterGoogle(dnsPacket("play.googleapis.com"), time.Now())
				c.mu.Unlock()
			}
		}()
	}
	workers.Wait()
}

func FuzzGoogleParsers(f *testing.F) {
	f.Add(tlsHello("play.googleapis.com"))
	f.Add(dnsPacket("play.googleapis.com"))
	f.Fuzz(func(t *testing.T, data []byte) {
		if len(data) > maxClientHello {
			return
		}
		clientHelloServerName(data)
		dnsName(data, 0)
		c := filteredTUN{gameGraceUntil: time.Now().Add(gameInitialGrace)}
		c.filterGoogle(data, time.Now())
		c.inspectGoogleReply(data, time.Now())
	})
}
