package mobilev2

import (
	"encoding/binary"
	"encoding/json"
	"net/netip"
	"slices"
	"strings"
	"time"
)

const (
	googleUnrestricted = iota
	googleBilling
	googleOther
	googleMedia        // Highest priority when DNS aliases share an address.
	maxGoogleFlows     = 256
	maxClientHello     = 16384
	gameInitialGrace   = 90 * time.Second
	gameActivityWindow = 60 * time.Second
	googleFlowLimit    = 384 * 1024
	googleWindowLimit  = 1536 * 1024
	billingFlowLimit   = 2 * 1024 * 1024
	billingWindowLimit = 8 * 1024 * 1024
	clientHelloTimeout = 200 * time.Millisecond
)

type flowKey struct {
	remote                netip.Addr
	localPort, remotePort uint16
}

type googleFlow struct {
	policy     int
	blocked    bool
	seen       time.Time
	lastPacket []byte
	base       uint32
	hello      []byte
	present    []bool
	pending    [][]byte
	identified bool
	named      bool // Explicit SNI/Host is authoritative in both directions.
	billing    downloadWindow
	game       bool // A nonempty, non-Google SNI identified this TLS connection.
	downstream int
	heldAt     time.Time
}

type dnsKey struct {
	server   netip.Addr
	port, id uint16
}

type dnsQuestion struct {
	name    string
	expires time.Time
	packet  []byte
	blocked bool
}

type googleAddress struct {
	policy  int
	expires time.Time
}

// googleFilter is owned by filteredTUN.mu. Bounds include flows with incomplete TLS
// records, so unauthenticated input cannot grow its caches without limit.
type googleFilter struct {
	flows          map[flowKey]*googleFlow
	queries        map[dnsKey]dnsQuestion
	addresses      map[netip.Addr]googleAddress
	pruned         time.Time
	checked        time.Time
	downloadWindow // Ordinary Google traffic has its own quota.
	billing        downloadWindow
	denied         map[string]uint64
	outFragments   filterFragments
	inFragments    filterFragments
}

type googleBytes struct {
	at    time.Time
	bytes int
}

// Keep an exact sliding window at normal packet rates. Under pathological tiny
// packets coalesce the oldest samples at the later timestamp (conservative,
// bounded memory; never expires bytes early).
type downloadWindow struct {
	traffic []googleBytes
	bytes   int
}

func (f *googleFilter) addDownload(size int, now time.Time) bool {
	return f.downloadWindow.add(size, now, googleWindowLimit)
}

func (f *downloadWindow) add(size int, now time.Time, limit int) bool {
	cutoff := now.Add(-time.Minute)
	count := 0
	for count < len(f.traffic) && !f.traffic[count].at.After(cutoff) {
		f.bytes -= f.traffic[count].bytes
		count++
	}
	if count > 0 {
		copy(f.traffic, f.traffic[count:])
		f.traffic = f.traffic[:len(f.traffic)-count]
	}
	if size > 0 {
		if len(f.traffic) == 4096 {
			f.traffic[1].bytes += f.traffic[0].bytes
			copy(f.traffic, f.traffic[1:])
			f.traffic = f.traffic[:4095]
		}
		f.traffic = append(f.traffic, googleBytes{now, size})
		f.bytes += size
	}
	return f.bytes > limit
}

func (f *googleFilter) reject(reason string) {
	if f.denied == nil {
		f.denied = make(map[string]uint64)
	}
	f.denied[reason]++
}

// Only fixed reason names and counters are exposed, never domains or payloads.
func (c *filteredTUN) GoogleRejectionCounts() string {
	c.mu.Lock()
	defer c.mu.Unlock()
	data, _ := json.Marshal(c.google.denied)
	return string(data)
}

func googleDomainPolicy(name string) int {
	name = strings.TrimSuffix(strings.ToLower(name), ".")
	for _, suffix := range []string{"ggpht.com", "googleusercontent.com", "gvt1.com", "gvt2.com", "gvt3.com", "xn--ngstr-lra8j.com", "googlezip.net", "dl.google.com"} {
		if name == suffix || strings.HasSuffix(name, "."+suffix) {
			return googleMedia
		}
	}
	if name == "dl.google.com" {
		return googleMedia
	}
	switch name {
	case "play.googleapis.com", "play-fe.googleapis.com", "android.clients.google.com",
		"payments.google.com", "wallet.google.com", "accounts.google.com", "oauth2.googleapis.com", "www.googleapis.com":
		return googleBilling
	}
	for _, suffix := range []string{"google.com", "googleapis.com", "gstatic.com", "googlevideo.com", "youtube.com", "ytimg.com", "googleadservices.com", "googlesyndication.com", "doubleclick.net", "gvt3.com", "android.com"} {
		if name == suffix || strings.HasSuffix(name, "."+suffix) {
			return googleOther
		}
	}
	return googleUnrestricted
}

func (c *filteredTUN) googleDenied(policy int, now time.Time) bool {
	if policy == googleUnrestricted {
		return false
	}
	reason := ""
	active := now.Before(c.gameGraceUntil) || (!c.lastGameTrafficAt.IsZero() && now.Sub(c.lastGameTrafficAt) <= gameActivityWindow)
	switch {
	case policy == googleMedia:
		reason = "media"
	case c.googleBillingDisabled:
		reason = "disabled"
	case !active:
		reason = "inactive"
	}
	if reason != "" {
		c.google.reject(reason)
		return true
	}
	// Quotas are enforced on the offending data flow, never by sweeping all
	// connections during activity checks or unrelated DNS/handshake traffic.
	return false
}

// SetGoogleBillingEnabled controls already identified connections and future
// packets without replacing the TUN. Game activity is checked inside the core.
func (c *filteredTUN) SetGoogleBillingEnabled(enabled bool) {
	c.mu.Lock()
	defer c.mu.Unlock()
	c.googleBillingDisabled = !enabled
	c.resetDeniedGoogleFlows(time.Now())
}

// NotifyGameStarted grants a bounded launch grace period. Android calls this
// only after an explicit game launch; renewals and overlay refreshes do not.
func (c *filteredTUN) NotifyGameStarted() {
	c.mu.Lock()
	defer c.mu.Unlock()
	c.gameGraceUntil = time.Now().Add(gameInitialGrace)
}

func (c *filteredTUN) resetDeniedGoogleFlows(now time.Time) {
	for _, flow := range c.google.flows {
		if flow.identified && !flow.blocked && c.googleDenied(flow.policy, now) {
			flow.blocked = true
			flow.pending, flow.hello, flow.present = nil, nil, nil
			if !c.closing.Load() {
				c.writeTun(tcpReset(flow.lastPacket))
			}
		}
	}
	for key, query := range c.google.queries {
		if !query.blocked && c.googleDenied(googleDomainPolicy(query.name), now) {
			query.blocked = true
			c.google.queries[key] = query
			if offset, ok := packetTransport(query.packet); ok && len(query.packet) >= offset+8 && !c.closing.Load() {
				c.writeTun(dnsRejection(query.packet, offset, query.packet[offset+8:]))
			}
		}
	}
}

func (c *filteredTUN) checkGoogleActivity(now time.Time) {
	if now.Sub(c.google.checked) >= 250*time.Millisecond {
		c.google.checked = now
		c.google.prune(now)
		c.resetDeniedGoogleFlows(now)
	}
}

func packetTransport(packet []byte) (offset int, ok bool) {
	if len(packet) < 20 || packet[0]>>4 != 4 || int(binary.BigEndian.Uint16(packet[2:4])) != len(packet) {
		return 0, false
	}
	offset = int(packet[0]&15) * 4
	return offset, offset >= 20 && offset <= len(packet) && binary.BigEndian.Uint16(packet[6:8])&0x3fff == 0
}

func (f *googleFilter) prune(now time.Time) {
	if now.Sub(f.pruned) < time.Second {
		return
	}
	f.pruned = now
	for _, fragments := range []filterFragments{f.outFragments, f.inFragments} {
		for key, datagram := range fragments {
			if !now.Before(datagram.expires) {
				delete(fragments, key)
			}
		}
	}
	for key, flow := range f.flows {
		if now.Sub(flow.seen) > 2*time.Minute {
			delete(f.flows, key)
		}
	}
	for key, query := range f.queries {
		if !now.Before(query.expires) {
			delete(f.queries, key)
		}
	}
	for ip, address := range f.addresses {
		if !now.Before(address.expires) {
			delete(f.addresses, ip)
		}
	}
}

// filterGoogle returns packets ready for KCP and at most one local rejection.
// Only TCP 443 ClientHello data is held, until its SNI can be classified.
func (c *filteredTUN) filterGooglePacket(packet []byte, now time.Time) ([][]byte, []byte) {
	f := &c.google
	f.prune(now)
	offset, ok := packetTransport(packet)
	if !ok || len(packet) < offset+8 {
		if len(packet) >= 20 && packet[0]>>4 == 4 {
			remote := netip.AddrFrom4([4]byte(packet[16:20]))
			if address := f.addresses[remote]; now.Before(address.expires) && c.googleDenied(address.policy, now) {
				return nil, nil
			}
		}
		return [][]byte{packet}, nil
	}
	remote := netip.AddrFrom4([4]byte(packet[16:20]))
	ports := packet[offset:]
	localPort, remotePort := binary.BigEndian.Uint16(ports), binary.BigEndian.Uint16(ports[2:])
	if packet[9] == 17 {
		if int(binary.BigEndian.Uint16(ports[4:])) != len(ports) {
			return nil, nil
		}
		if remotePort == 443 && !slices.Contains(c.policy.CoreUDPPorts, localPort) {
			return nil, portUnreachable(packet, offset)
		}
		if remotePort == 53 && int(binary.BigEndian.Uint16(ports[4:])) == len(ports) {
			dns := ports[8:]
			name, _, valid := dnsQuery(dns)
			if valid {
				if c.googleDenied(googleDomainPolicy(name), now) {
					return nil, dnsRejection(packet, offset, dns)
				}
				if f.queries == nil {
					f.queries = make(map[dnsKey]dnsQuestion)
				}
				if len(f.queries) < 128 {
					f.queries[dnsKey{remote, localPort, binary.BigEndian.Uint16(dns)}] = dnsQuestion{
						name: name, expires: now.Add(10 * time.Second), packet: append([]byte(nil), packet...)}
				}
			}
		}
		if address := f.addresses[remote]; now.Before(address.expires) && c.googleDenied(address.policy, now) {
			return nil, portUnreachable(packet, offset)
		}
		c.observeGameTraffic(packet, offset, remote, localPort, remotePort, len(ports)-8, false, now)
		return [][]byte{packet}, nil
	}
	if packet[9] != 6 || len(ports) < 20 {
		return [][]byte{packet}, nil
	}
	header := int(ports[12]>>4) * 4
	if header < 20 || header > len(ports) {
		return nil, nil
	}
	if remotePort == 853 && !slices.Contains(c.policy.CoreTCPPorts, localPort) {
		return nil, tcpReset(packet)
	}
	if remotePort == 53 && len(ports) >= header+2 {
		size := int(binary.BigEndian.Uint16(ports[header:]))
		if size <= len(ports)-header-2 {
			name, _, valid := dnsQuery(ports[header+2 : header+2+size])
			if valid && c.googleDenied(googleDomainPolicy(name), now) {
				return nil, tcpReset(packet)
			}
		}
	}
	key := flowKey{remote, localPort, remotePort}
	if ports[13]&0x05 != 0 {
		defer func() { delete(f.flows, key) }()
	}
	flow := f.flows[key]
	address := f.addresses[remote]
	if remotePort != 443 && remotePort != 80 && flow == nil && (!now.Before(address.expires) || address.policy == googleUnrestricted) {
		c.observeGameTraffic(packet, offset, remote, localPort, remotePort, len(ports)-header, false, now)
		return [][]byte{packet}, nil
	}
	if ports[13]&0x02 != 0 && ports[13]&0x10 == 0 && flow != nil &&
		binary.BigEndian.Uint32(ports[4:])+1 != flow.base {
		delete(f.flows, key)
		flow = nil
	}
	if flow == nil {
		if f.flows == nil {
			f.flows = make(map[flowKey]*googleFlow)
		}
		if len(f.flows) >= maxGoogleFlows {
			// Preserve established filter decisions instead of evicting them.
			f.reject("flow_cache_full")
			if now.Before(address.expires) && address.policy != googleUnrestricted {
				return nil, tcpReset(packet)
			}
			return [][]byte{packet}, nil
		}
		flow = &googleFlow{seen: now, base: binary.BigEndian.Uint32(ports[4:]), identified: remotePort != 443 && remotePort != 80}
		if ports[13]&0x02 != 0 {
			flow.base++
		}
		if address := f.addresses[remote]; now.Before(address.expires) {
			flow.policy = address.policy
		}
		f.flows[key] = flow
	}
	flow.seen = now
	flow.lastPacket = append(flow.lastPacket[:0], packet...)
	if flow.blocked || (flow.identified && c.googleDenied(flow.policy, now)) {
		flow.blocked = true
		flow.pending, flow.hello, flow.present = nil, nil, nil
		return nil, tcpReset(packet)
	}
	payload := ports[header:]
	if (remotePort != 443 && remotePort != 80) || flow.identified || len(payload) == 0 {
		if flow.policy == googleUnrestricted {
			c.observeGameTraffic(packet, offset, remote, localPort, remotePort, len(payload), flow.game, now)
		}
		return [][]byte{packet}, nil
	}
	if flow.hello == nil {
		flow.heldAt = now
		flow.hello = make([]byte, maxClientHello)
		flow.present = make([]bool, maxClientHello)
	}
	start := int(int32(binary.BigEndian.Uint32(ports[4:]) - flow.base))
	if start < 0 || start+len(payload) > maxClientHello || len(flow.pending) >= 16 {
		if flow.policy == googleUnrestricted {
			forward := append(flow.pending, append([]byte(nil), packet...))
			flow.identified = true
			flow.pending, flow.hello, flow.present = nil, nil, nil
			return forward, nil
		}
		flow.blocked = true
		flow.pending, flow.hello, flow.present = nil, nil, nil
		return nil, tcpReset(packet)
	}
	for index := start; index < start+len(payload); index++ {
		if flow.present[index] && flow.hello[index] != payload[index-start] {
			flow.blocked = true
			flow.pending, flow.hello, flow.present = nil, nil, nil
			return nil, tcpReset(packet)
		}
		flow.hello[index] = payload[index-start]
		flow.present[index] = true
	}
	flow.pending = append(flow.pending, append([]byte(nil), packet...))
	contiguous := 0
	for contiguous < len(flow.present) && flow.present[contiguous] {
		contiguous++
	}
	name, complete := clientHelloServerName(flow.hello[:contiguous])
	if remotePort == 80 {
		name, complete = httpHost(flow.hello[:contiguous])
	}
	if !complete && now.Sub(flow.heldAt) < clientHelloTimeout {
		return nil, nil
	}
	flow.identified = true
	flow.hello, flow.present = nil, nil
	if name != "" {
		// Explicit SNI/Host owns this flow; a shared DNS address cannot apply
		// Google's quota to Supercell resources, login, or other named games.
		flow.policy = googleDomainPolicy(name)
		flow.named = true
		flow.game = flow.policy == googleUnrestricted
	}
	if c.googleDenied(flow.policy, now) {
		flow.blocked = true
		flow.pending = nil
		return nil, tcpReset(packet)
	}
	forward := flow.pending
	flow.pending = nil
	c.observeGameTraffic(packet, offset, remote, localPort, remotePort, len(payload), flow.game, now)
	return forward, nil
}

// TUN has no package identity. Count ordinary payload, never DNS, Google IPs,
// bare TCP handshakes, tunnel probes, or unclassified encrypted port 443 traffic.
// The latter could be Play/GMS QUIC or TLS without a visible SNI.
func (c *filteredTUN) observeGameTraffic(packet []byte, offset int, remote netip.Addr, localPort, remotePort uint16, payload int, identifiedGame bool, now time.Time) {
	if payload <= 0 || localPort == 53 || remotePort == 53 || localPort == 853 || remotePort == 853 || remote.IsPrivate() || remote.IsLoopback() {
		return
	}
	if address := c.google.addresses[remote]; !identifiedGame && now.Before(address.expires) && address.policy != googleUnrestricted {
		return
	}
	if (localPort == 443 || remotePort == 443) && !identifiedGame {
		return
	}
	if packet[9] == 6 && packet[offset+13]&0x07 != 0 {
		return // SYN, FIN and RST do not establish game activity.
	}
	c.lastGameTrafficAt = now
}

// inspectGoogleReply only trusts DNS answers matching a recent tunneled query.
func (c *filteredTUN) inspectGoogleReply(packet []byte, now time.Time) bool {
	offset, ok := packetTransport(packet)
	if !ok || len(packet) < offset+8 {
		return true
	}
	remote := netip.AddrFrom4([4]byte(packet[12:16]))
	ports := packet[offset:]
	remotePort, localPort := binary.BigEndian.Uint16(ports), binary.BigEndian.Uint16(ports[2:])
	if packet[9] == 17 && binary.BigEndian.Uint16(ports) == 53 && int(binary.BigEndian.Uint16(ports[4:])) == len(ports) && len(ports) >= 20 {
		dns := ports[8:]
		key := dnsKey{remote, binary.BigEndian.Uint16(ports[2:]), binary.BigEndian.Uint16(dns)}
		query, exists := c.google.queries[key]
		if exists && now.Before(query.expires) {
			if query.blocked || c.googleDenied(googleDomainPolicy(query.name), now) {
				return false
			}
			if name, _, valid := dnsQuestionName(dns); valid && name == query.name && dns[2]&0x80 != 0 {
				c.google.cacheAnswers(dns, googleDomainPolicy(name), now)
				delete(c.google.queries, key)
			}
		}
	}
	knownName := false
	classifyingHandshake := false
	if packet[9] == 6 && len(ports) >= 20 {
		key := flowKey{remote, localPort, remotePort}
		if ports[13]&0x05 != 0 {
			defer func() { delete(c.google.flows, key) }()
		}
		if flow := c.google.flows[key]; flow != nil {
			knownName = flow.named
			header := int(ports[12]>>4) * 4
			classifyingHandshake = !flow.identified && !flow.blocked && header >= 20 && header == len(ports)
		}
	}
	if address := c.google.addresses[remote]; !knownName && !classifyingHandshake && now.Before(address.expires) && c.googleDenied(address.policy, now) {
		return false
	}
	if packet[9] == 17 && int(binary.BigEndian.Uint16(ports[4:])) == len(ports) {
		c.observeGameTraffic(packet, offset, remote, localPort, remotePort, len(ports)-8, false, now)
	}
	if packet[9] == 6 && len(ports) >= 20 {
		key := flowKey{remote, binary.BigEndian.Uint16(ports[2:]), binary.BigEndian.Uint16(ports)}
		header := int(ports[12]>>4) * 4
		game, google := false, false
		if flow := c.google.flows[key]; flow != nil {
			if flow.blocked || (!classifyingHandshake && c.googleDenied(flow.policy, now)) {
				return false
			}
			game = flow.game
			google = flow.policy != googleUnrestricted
			if address := c.google.addresses[remote]; !flow.named && now.Before(address.expires) && address.policy != googleUnrestricted {
				flow.policy = max(flow.policy, address.policy)
				google = true
			}
			if google && !classifyingHandshake && header >= 20 && header < len(ports) {
				size := len(ports) - header
				flowExceeded, globalExceeded := false, false
				if flow.policy == googleBilling {
					flowExceeded = flow.billing.add(size, now, billingFlowLimit)
					globalExceeded = c.google.billing.add(size, now, billingWindowLimit)
				} else {
					flow.downstream += size
					flowExceeded = flow.downstream > googleFlowLimit
					globalExceeded = c.google.addDownload(size, now)
				}
				if flowExceeded || globalExceeded {
					reason := "other_flow_quota"
					if flow.policy == googleBilling {
						reason = "billing_flow_quota"
					}
					if globalExceeded {
						reason = "other_total_quota"
						if flow.policy == googleBilling {
							reason = "billing_total_quota"
						}
					}
					c.google.reject(reason)
					c.resetGoogleDownload(flow)
					return false
				}
			}
			if header >= 20 && header <= len(ports) && len(flow.lastPacket) >= 40 {
				localHeader := int(flow.lastPacket[0]&15) * 4
				next := binary.BigEndian.Uint32(ports[4:]) + uint32(len(ports)-header)
				if ports[13]&0x03 != 0 {
					next++
				}
				ack := flow.lastPacket[localHeader+8 : localHeader+12]
				if int32(next-binary.BigEndian.Uint32(ack)) > 0 {
					binary.BigEndian.PutUint32(ack, next)
				}
			}
		}
		if !google && header >= 20 && header <= len(ports) {
			c.observeGameTraffic(packet, offset, remote, localPort, remotePort, len(ports)-header, game, now)
		}
	}
	return true
}

func (c *filteredTUN) resetGoogleDownload(flow *googleFlow) {
	flow.blocked = true
	flow.pending, flow.hello, flow.present = nil, nil, nil
	c.writeTun(tcpReset(flow.lastPacket))
	// Also notify the remote sender, rather than waiting for its receive
	// window/retransmission timeout after closing only the local socket.
	if c.generated != nil {
		offset, ok := packetTransport(flow.lastPacket)
		if !ok || len(flow.lastPacket) < offset+20 {
			return
		}
		last := flow.lastPacket[offset:]
		header := int(last[12]>>4) * 4
		if header < 20 || header > len(last) {
			return
		}
		reset := append([]byte(nil), flow.lastPacket[:offset+20]...)
		binary.BigEndian.PutUint16(reset[2:], uint16(len(reset)))
		out := reset[offset:]
		next := binary.BigEndian.Uint32(last[4:]) + uint32(len(last)-header)
		if last[13]&3 != 0 {
			next++
		}
		binary.BigEndian.PutUint32(out[4:], next)
		out[12], out[13] = 5<<4, 4
		out[16], out[17] = 0, 0
		// transportChecksum expects a 20-byte IPv4 header. Keep options out
		// of this synthetic reset, preserving addresses and transport tuple.
		if offset != 20 {
			reset = append(append([]byte(nil), reset[:20]...), out...)
			reset[0] = 0x45
			binary.BigEndian.PutUint16(reset[2:], 40)
			out = reset[20:]
		}
		reset[10], reset[11] = 0, 0
		binary.BigEndian.PutUint16(reset[10:], internetChecksum(reset[:20]))
		binary.BigEndian.PutUint16(out[16:], transportChecksum(reset))
		select {
		case c.generated <- reset:
		default: // Bound synthetic packets independently of real TUN traffic.
		}
	}
}

// HTTP headers can span TCP segments, just like a TLS ClientHello. Keep the
// same bounded reassembly and release non-HTTP data immediately.
func httpHost(data []byte) (string, bool) {
	methods := []string{"GET ", "POST ", "HEAD ", "PUT ", "DELETE ", "OPTIONS ", "PATCH ", "CONNECT "}
	text := string(data)
	possible := false
	for _, method := range methods {
		if strings.HasPrefix(text, method) || strings.HasPrefix(method, text) {
			possible = true
		}
	}
	if !possible {
		return "", true
	}
	end := strings.Index(text, "\r\n\r\n")
	if end < 0 {
		return "", false
	}
	for _, line := range strings.Split(text[:end], "\r\n")[1:] {
		key, value, ok := strings.Cut(line, ":")
		if ok && strings.EqualFold(strings.TrimSpace(key), "Host") {
			host := strings.TrimSpace(value)
			if name, _, found := strings.Cut(host, ":"); found {
				host = name
			}
			return strings.ToLower(host), true
		}
	}
	return "", true
}

func dnsName(message []byte, offset int) (string, int, bool) {
	var labels []string
	next, total := -1, 0
	for steps := 0; steps < 128 && offset < len(message); steps++ {
		length := int(message[offset])
		offset++
		if length == 0 {
			if next < 0 {
				next = offset
			}
			return strings.ToLower(strings.Join(labels, ".")), next, true
		}
		if length&0xc0 == 0xc0 {
			if offset >= len(message) {
				break
			}
			if next < 0 {
				next = offset + 1
			}
			offset = (length&0x3f)<<8 | int(message[offset])
			continue
		}
		if length > 63 || offset+length > len(message) || total+length+1 > 254 {
			break
		}
		labels = append(labels, string(message[offset:offset+length]))
		total += length + 1
		offset += length
	}
	return "", 0, false
}

func dnsQuestionName(message []byte) (string, int, bool) {
	if len(message) < 12 || binary.BigEndian.Uint16(message[4:]) != 1 {
		return "", 0, false
	}
	name, end, ok := dnsName(message, 12)
	return name, end + 4, ok && end+4 <= len(message)
}

func dnsQuery(message []byte) (string, int, bool) {
	name, end, ok := dnsQuestionName(message)
	return name, end, ok && message[2]&0xf8 == 0 && message[3]&0x0f == 0
}

func (f *googleFilter) cacheAnswers(message []byte, policy int, now time.Time) {
	_, offset, ok := dnsQuestionName(message)
	if !ok || message[3]&0x0f != 0 {
		return
	}
	count := int(binary.BigEndian.Uint16(message[6:]))
	if count > 64 {
		return
	}
	if f.addresses == nil {
		f.addresses = make(map[netip.Addr]googleAddress)
	}
	type record struct {
		ip  netip.Addr
		ttl uint32
	}
	var records []record
	for index := 0; index < count; index++ {
		_, end, valid := dnsName(message, offset)
		if !valid || end+10 > len(message) {
			return
		}
		kind, class := binary.BigEndian.Uint16(message[end:]), binary.BigEndian.Uint16(message[end+2:])
		ttl := binary.BigEndian.Uint32(message[end+4:])
		size := int(binary.BigEndian.Uint16(message[end+8:]))
		offset = end + 10
		if offset+size > len(message) {
			return
		}
		if kind == 5 && class == 1 {
			if target, _, valid := dnsName(message, offset); valid {
				policy = max(policy, googleDomainPolicy(target))
			}
		}
		if kind == 1 && class == 1 && size == 4 && ttl > 0 {
			ip := netip.AddrFrom4([4]byte(message[offset : offset+4]))
			records = append(records, record{ip, ttl})
		}
		offset += size
	}
	if policy == googleUnrestricted {
		return
	}
	for _, answer := range records {
		if len(f.addresses) < 256 || f.addresses[answer.ip].policy != 0 {
			f.addresses[answer.ip] = googleAddress{max(policy, f.addresses[answer.ip].policy), now.Add(time.Duration(min(answer.ttl, 300)) * time.Second)}
		}
	}
}

// clientHelloServerName supports TCP segmentation and multiple TLS records.
// A complete non-ClientHello payload returns an empty name.
func clientHelloServerName(data []byte) (string, bool) {
	var hello []byte
	for len(data) > 0 {
		if data[0] != 22 {
			return "", true
		}
		if len(data) >= 2 && data[1] != 3 {
			return "", true
		}
		if len(data) < 5 {
			return "", false
		}
		if len(hello) == 0 && len(data) > 5 && data[5] != 1 {
			return "", true
		}
		size := int(binary.BigEndian.Uint16(data[3:5]))
		if size > maxClientHello {
			return "", true
		}
		if len(data) < 5+size {
			return "", false
		}
		hello = append(hello, data[5:5+size]...)
		data = data[5+size:]
		if len(hello) < 4 {
			continue
		}
		if hello[0] != 1 {
			return "", true
		}
		needed := int(hello[1])<<16 | int(hello[2])<<8 | int(hello[3])
		if needed > maxClientHello {
			return "", true
		}
		if len(hello) >= needed+4 {
			return parseServerName(hello[4 : 4+needed]), true
		}
	}
	return "", false
}

func parseServerName(hello []byte) string {
	if len(hello) < 35 {
		return ""
	}
	offset := 35 + int(hello[34])
	if offset+2 > len(hello) {
		return ""
	}
	offset += 2 + int(binary.BigEndian.Uint16(hello[offset:]))
	if offset >= len(hello) {
		return ""
	}
	offset += 1 + int(hello[offset])
	if offset+2 > len(hello) {
		return ""
	}
	end := offset + 2 + int(binary.BigEndian.Uint16(hello[offset:]))
	offset += 2
	if end > len(hello) {
		return ""
	}
	for offset+4 <= end {
		kind, size := binary.BigEndian.Uint16(hello[offset:]), int(binary.BigEndian.Uint16(hello[offset+2:]))
		offset += 4
		if offset+size > end {
			return ""
		}
		if kind == 0 && size >= 5 {
			names := hello[offset : offset+size]
			if int(binary.BigEndian.Uint16(names))+2 != len(names) {
				return ""
			}
			for cursor := 2; cursor+3 <= len(names); {
				length := int(binary.BigEndian.Uint16(names[cursor+1:]))
				if cursor+3+length > len(names) {
					return ""
				}
				if names[cursor] == 0 {
					return strings.ToLower(string(names[cursor+3 : cursor+3+length]))
				}
				cursor += 3 + length
			}
		}
		offset += size
	}
	return ""
}

func replyIPv4(packet []byte, protocol byte, payloadSize int) []byte {
	reply := make([]byte, 20+payloadSize)
	reply[0], reply[8], reply[9] = 0x45, 64, protocol
	binary.BigEndian.PutUint16(reply[2:4], uint16(len(reply)))
	copy(reply[12:16], packet[16:20])
	copy(reply[16:20], packet[12:16])
	binary.BigEndian.PutUint16(reply[10:12], internetChecksum(reply[:20]))
	return reply
}

func transportChecksum(packet []byte) uint16 {
	pseudo := make([]byte, 12+len(packet)-20)
	copy(pseudo[:8], packet[12:20])
	pseudo[9] = packet[9]
	binary.BigEndian.PutUint16(pseudo[10:12], uint16(len(packet)-20))
	copy(pseudo[12:], packet[20:])
	return internetChecksum(pseudo)
}

func tcpReset(packet []byte) []byte {
	offset, ok := packetTransport(packet)
	if !ok || packet[9] != 6 || len(packet) < offset+20 {
		return nil
	}
	tcp := packet[offset:]
	header := int(tcp[12]>>4) * 4
	if header < 20 || header > len(tcp) || tcp[13]&0x04 != 0 {
		return nil
	}
	reply := replyIPv4(packet, 6, 20)
	out := reply[20:]
	copy(out[:2], tcp[2:4])
	copy(out[2:4], tcp[:2])
	out[12] = 5 << 4
	if tcp[13]&0x10 != 0 {
		copy(out[4:8], tcp[8:12])
		out[13] = 0x04
	} else {
		next := binary.BigEndian.Uint32(tcp[4:8]) + uint32(len(tcp)-header)
		if tcp[13]&0x02 != 0 {
			next++
		}
		if tcp[13]&0x01 != 0 {
			next++
		}
		binary.BigEndian.PutUint32(out[8:12], next)
		out[13] = 0x14
	}
	binary.BigEndian.PutUint16(out[16:18], transportChecksum(reply))
	return reply
}

func portUnreachable(packet []byte, offset int) []byte {
	reply := replyIPv4(packet, 1, 8+min(len(packet), offset+8))
	icmp := reply[20:]
	icmp[0], icmp[1] = 3, 3
	copy(icmp[8:], packet)
	binary.BigEndian.PutUint16(icmp[2:4], internetChecksum(icmp))
	return reply
}

func dnsRejection(packet []byte, offset int, dns []byte) []byte {
	_, end, ok := dnsQuery(dns)
	if !ok {
		return portUnreachable(packet, offset)
	}
	reply := replyIPv4(packet, 17, 8+end)
	udp := reply[20:]
	copy(udp[:2], packet[offset+2:offset+4])
	copy(udp[2:4], packet[offset:offset+2])
	binary.BigEndian.PutUint16(udp[4:6], uint16(len(udp)))
	copy(udp[8:], dns[:end])
	answer := udp[8:]
	answer[2], answer[3] = 0x80|(dns[2]&1), 0x83
	clear(answer[6:12])
	checksum := transportChecksum(reply)
	if checksum == 0 {
		checksum = 0xffff
	}
	binary.BigEndian.PutUint16(udp[6:8], checksum)
	return reply
}
