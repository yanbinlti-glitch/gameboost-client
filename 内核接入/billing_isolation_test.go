package mobilev2

import (
	"encoding/binary"
	"net/netip"
	"os"
	"testing"
	"time"
)

func quotaRequest(t *testing.T, c *filteredTUN, name string, port uint16, now time.Time) flowKey {
	t.Helper()
	p := filterTCP(tlsHello(name), 100, 0x18)
	binary.BigEndian.PutUint16(p[20:], port)
	if ready, reject := c.filterGoogle(p, now); len(ready) != 1 || reject != nil {
		t.Fatalf("classification rejected %s", name)
	}
	return flowKey{netip.MustParseAddr("192.0.2.99"), port, 443}
}

func quotaReply(c *filteredTUN, port uint16, size int, now time.Time) bool {
	p := replyPacket(filterTCP(make([]byte, size), 1000, 0x18))
	binary.BigEndian.PutUint16(p[22:], port)
	return c.inspectGoogleReply(p, now)
}

func TestBillingSNIAndHTTPHostOverrideSharedMediaAddressInBothDirections(t *testing.T) {
	for _, name := range []string{"play.googleapis.com", "play-fe.googleapis.com", "android.clients.google.com", "payments.google.com", "wallet.google.com", "accounts.google.com", "oauth2.googleapis.com", "www.googleapis.com"} {
		for _, http := range []bool{false, true} {
			now := time.Now()
			c := filteredTUN{gameGraceUntil: now.Add(gameInitialGrace)}
			remote := netip.MustParseAddr("192.0.2.99")
			c.google.addresses = map[netip.Addr]googleAddress{remote: {googleMedia, now.Add(time.Minute)}}
			request := filterTCP(tlsHello(name), 100, 0x18)
			port := uint16(443)
			if http {
				port = 80
				request = filterTCP([]byte("GET / HTTP/1.1\r\nHost: "+name+"\r\n\r\n"), 100, 0x18)
				binary.BigEndian.PutUint16(request[22:], 80)
			}
			if ready, reject := c.filterGoogle(request, now); len(ready) != 1 || reject != nil {
				t.Fatal("explicit billing name inherited media denial", name, http)
			}
			key := flowKey{remote, binary.BigEndian.Uint16(request[20:]), port}
			// A later DNS answer must not poison an already classified flow either.
			c.google.addresses[remote] = googleAddress{googleMedia, now.Add(time.Minute)}
			if ready, reject := c.filterGoogle(request, now); len(ready) != 1 || reject != nil {
				t.Fatal("outbound billing policy overwritten")
			}
			response := replyPacket(request)
			if !c.inspectGoogleReply(response, now) || c.google.flows[key].policy != googleBilling {
				t.Fatal("downstream billing policy overwritten")
			}
			unknown := replyPacket(filterTCP([]byte("opaque"), 100, 0x18))
			binary.BigEndian.PutUint16(unknown[22:], 50000)
			if c.inspectGoogleReply(unknown, now) {
				t.Fatal("unclassified flow escaped shared IP denial")
			}
			c.SetGoogleBillingEnabled(false)
			if c.inspectGoogleReply(response, now) {
				t.Fatal("explicit billing name bypassed disabled setting")
			}
		}
	}
}

func TestBillingPerFlowQuotaSlidesWithoutLifetimeCutoff(t *testing.T) {
	now := time.Now()
	c := filteredTUN{gameGraceUntil: now.Add(10 * time.Minute)}
	key := quotaRequest(t, &c, "accounts.google.com", 42000, now)
	for _, at := range []time.Time{now, now.Add(time.Minute), now.Add(2 * time.Minute)} {
		for sent := 0; sent < billingFlowLimit; sent += 8192 {
			if !quotaReply(&c, 42000, 8192, at) {
				t.Fatal("billing disconnected before sliding threshold")
			}
		}
	}
	if c.google.bytes != 0 || c.google.flows[key].blocked {
		t.Fatal("billing charged to ordinary quota")
	}
	if quotaReply(&c, 42000, 1, now.Add(2*time.Minute)) || !c.google.flows[key].blocked || c.google.denied["billing_flow_quota"] != 1 {
		t.Fatal("billing flow crossing was not rejected/counted")
	}
}

func TestQuotaClassesAreIsolatedAndOnlyCrossingFlowReceivesRST(t *testing.T) {
	now := time.Now()
	writer, err := os.CreateTemp(t.TempDir(), "tun-output")
	if err != nil {
		t.Fatal(err)
	}
	defer writer.Close()
	c := filteredTUN{tun: writer, gameGraceUntil: now.Add(10 * time.Minute)}
	billing := quotaRequest(t, &c, "payments.google.com", 42000, now)
	other := quotaRequest(t, &c, "fonts.gstatic.com", 42001, now)
	innocent := quotaRequest(t, &c, "clients4.google.com", 42002, now)
	// Reach the ordinary aggregate boundary without consuming billing bytes.
	c.google.addDownload(googleWindowLimit, now)
	if quotaReply(&c, 42001, 1, now) {
		t.Fatal("ordinary crossing accepted")
	}
	if !c.google.flows[other].blocked || c.google.flows[billing].blocked || c.google.flows[innocent].blocked {
		t.Fatal("ordinary quota caused collateral reset")
	}
	c.checkGoogleActivity(now.Add(time.Second))
	if !quotaReply(&c, 42000, 8192, now.Add(time.Second)) {
		t.Fatal("ordinary quota blocked billing")
	}
	reset := make([]byte, 40)
	n, err := writer.ReadAt(reset, 0)
	if err != nil || n != 40 || binary.BigEndian.Uint16(reset[22:]) != 42001 || reset[33]&4 == 0 {
		t.Fatalf("expected one RST for offending stream; n=%d err=%v", n, err)
	}
	info, err := writer.Stat()
	if err != nil || info.Size() != 40 {
		t.Fatal("extra unrelated RST")
	}
	if c.google.billing.bytes != 8192 || c.google.denied["other_total_quota"] != 1 {
		t.Fatal("quota accounting mixed")
	}
}

func TestBillingAggregateLimitIsEightMiBAndCannotBlockOrdinaryGoogle(t *testing.T) {
	now := time.Now()
	c := filteredTUN{gameGraceUntil: now.Add(10 * time.Minute)}
	for i := 0; i < 4; i++ {
		port := uint16(42000 + i)
		quotaRequest(t, &c, "play.googleapis.com", port, now)
		for sent := 0; sent < billingFlowLimit; sent += 8192 {
			if !quotaReply(&c, port, 8192, now) {
				t.Fatal("billing aggregate tripped before 8 MiB")
			}
		}
	}
	key := quotaRequest(t, &c, "oauth2.googleapis.com", 42004, now)
	if quotaReply(&c, 42004, 1, now) || !c.google.flows[key].blocked || c.google.denied["billing_total_quota"] != 1 {
		t.Fatal("8 MiB boundary not enforced")
	}
	for i := 0; i < 4; i++ {
		if c.google.flows[flowKey{key.remote, uint16(42000 + i), 443}].blocked {
			t.Fatal("aggregate reset unrelated billing flow")
		}
	}
	quotaRequest(t, &c, "fonts.gstatic.com", 43000, now)
	if !quotaReply(&c, 43000, 1024, now) {
		t.Fatal("billing aggregate charged to ordinary quota")
	}
	quotaRequest(t, &c, "accounts.google.com", 43001, now.Add(time.Minute))
	if !quotaReply(&c, 43001, 8192, now.Add(time.Minute)) {
		t.Fatal("billing aggregate window did not expire")
	}
}

func TestTCPFINAndRSTRecycleFlowSlotsInBothDirections(t *testing.T) {
	for _, incoming := range []bool{false, true} {
		for _, flag := range []byte{1, 4} {
			now := time.Now()
			c := filteredTUN{gameGraceUntil: now.Add(10 * time.Minute)}
			for i := 0; i < maxGoogleFlows+30; i++ {
				port := uint16(42000 + i)
				key := quotaRequest(t, &c, "accounts.google.com", port, now)
				end := filterTCP(nil, 200, 0x10|flag)
				binary.BigEndian.PutUint16(end[20:], port)
				if incoming {
					c.inspectGoogleReply(replyPacket(end), now)
				} else {
					c.filterGoogle(end, now)
				}
				if c.google.flows[key] != nil || len(c.google.flows) != 0 {
					t.Fatal("closed TCP flow retained cache slot")
				}
			}
		}
	}
}
