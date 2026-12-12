package mobilev2

import (
	"encoding/binary"
	"time"
)

// Reassemble before inspecting ports, SNI, HTTP or download sizes. Otherwise an
// IPv4 fragment could bypass all of those checks. State is bounded per client
// and direction, and expires independently of the DNS/TCP caches.
type filterDatagram struct {
	header        []byte
	data, present []byte
	end, received int
	expires       time.Time
}
type filterFragments map[[11]byte]*filterDatagram

func (f *filterFragments) assemble(packet []byte, now time.Time) []byte {
	if len(packet) < 20 || packet[0]>>4 != 4 {
		return nil
	}
	header := int(packet[0]&15) * 4
	if header < 20 || header > len(packet) || int(binary.BigEndian.Uint16(packet[2:])) != len(packet) {
		return nil
	}
	flags := binary.BigEndian.Uint16(packet[6:])
	if flags&0x3fff == 0 {
		return packet
	}
	start := int(flags&0x1fff) * 8
	size := len(packet) - header
	if size == 0 || start+size > 65515 || flags&0x2000 != 0 && size%8 != 0 {
		return nil
	}
	var key [11]byte
	copy(key[:8], packet[12:20])
	copy(key[8:10], packet[4:6])
	key[10] = packet[9]
	if *f == nil {
		*f = make(filterFragments)
	}
	for k, v := range *f {
		if !now.Before(v.expires) {
			delete(*f, k)
		}
	}
	d := (*f)[key]
	if d == nil {
		if len(*f) >= 16 {
			return nil
		}
		d = &filterDatagram{data: make([]byte, 65515), present: make([]byte, 65515), end: -1, expires: now.Add(3 * time.Second)}
		(*f)[key] = d
	}
	if start == 0 {
		if len(d.header) > 0 && len(d.header) != header {
			delete(*f, key)
			return nil
		}
		d.header = append(d.header[:0], packet[:header]...)
	}
	if flags&0x2000 == 0 {
		if d.end >= 0 && d.end != start+size {
			delete(*f, key)
			return nil
		}
		d.end = start + size
	}
	for i, b := range packet[header:] {
		at := start + i
		if d.present[at] != 0 && d.data[at] != b {
			delete(*f, key)
			return nil
		}
		if d.present[at] == 0 {
			d.present[at] = 1
			d.received++
		}
		d.data[at] = b
	}
	if d.end < 0 || len(d.header) == 0 || d.received != d.end {
		return nil
	}
	if len(d.header)+d.end > 65535 {
		delete(*f, key)
		return nil
	}
	for _, b := range d.present[:d.end] {
		if b == 0 {
			return nil
		}
	}
	result := append(d.header, d.data[:d.end]...)
	binary.BigEndian.PutUint16(result[2:], uint16(len(result)))
	binary.BigEndian.PutUint16(result[6:], 0)
	result[10], result[11] = 0, 0
	binary.BigEndian.PutUint16(result[10:], internetChecksum(result[:len(d.header)]))
	delete(*f, key)
	return result
}

// The tunnel and TUN keep their negotiated MTU after inspection of a larger IP
// datagram. The original ID and complete transport checksum are preserved.
func filterPacketChunks(packet []byte, mtu int) [][]byte {
	if mtu == 0 {
		mtu = 1280
	}
	if len(packet) <= mtu {
		return [][]byte{packet}
	}
	header := int(packet[0]&15) * 4
	chunk := (mtu - header) / 8 * 8
	var result [][]byte
	for start := header; start < len(packet); start += chunk {
		end := min(len(packet), start+chunk)
		part := append([]byte(nil), packet[:header]...)
		part = append(part, packet[start:end]...)
		flags := uint16((start - header) / 8)
		if end < len(packet) {
			flags |= 0x2000
		}
		binary.BigEndian.PutUint16(part[2:], uint16(len(part)))
		binary.BigEndian.PutUint16(part[6:], flags)
		part[10], part[11] = 0, 0
		binary.BigEndian.PutUint16(part[10:], internetChecksum(part[:header]))
		result = append(result, part)
	}
	return result
}

func (c *filteredTUN) filterGoogle(packet []byte, now time.Time) ([][]byte, []byte) {
	packet = c.google.outFragments.assemble(packet, now)
	if packet == nil {
		return nil, nil
	}
	ready, reply := c.filterGooglePacket(packet, now)
	var result [][]byte
	for _, p := range ready {
		result = append(result, filterPacketChunks(p, c.packetMTU)...)
	}
	return result, reply
}

func (c *filteredTUN) filteredGoogleReplies(packet []byte, now time.Time) [][]byte {
	packet = c.google.inFragments.assemble(packet, now)
	if packet == nil || !c.inspectGoogleReply(packet, now) {
		return nil
	}
	return filterPacketChunks(packet, c.packetMTU)
}
