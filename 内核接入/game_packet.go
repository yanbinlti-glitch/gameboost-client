package mobilev2

import (
	"crypto/sha256"
	"encoding/binary"
	"encoding/hex"
	"net/netip"
)

// Both hosts normalize the transport header in the direction of the phone.
// The 16-character lease reference changes on reconnect. Nothing here reads
// application payload, retains a packet or changes the transport policy.
type gameTuple [13]byte
type gameHeader struct {
	tuple gameTuple
	size  int
	flags byte
	syn   uint32
}

// Only the current game transport profile is eligible. Unrelated sockets
// must not consume the bounded observation budget or trigger UID lookups.
func (h gameHeader) core() bool { return binary.BigEndian.Uint16(h.tuple[11:]) == 9339 }

func parseGameHeader(packet []byte, down bool) (h gameHeader, ok bool) {
	if len(packet) < 28 || packet[0]>>4 != 4 || (packet[9] != 6 && packet[9] != 17) ||
		int(binary.BigEndian.Uint16(packet[2:])) != len(packet) || binary.BigEndian.Uint16(packet[6:])&0x3fff != 0 {
		return
	}
	offset := int(packet[0]&15) * 4
	if offset < 20 || offset > len(packet)-8 {
		return
	}
	b := packet[offset:]
	from, to := 12, 16
	src, dst := 0, 2
	if down {
		from, to = 16, 12
		src, dst = 2, 0
	}
	port := binary.BigEndian.Uint16(b[dst:])
	if port < 1024 || binary.BigEndian.Uint16(b[src:]) < 1024 {
		return
	}
	addr := netip.AddrFrom4([4]byte(packet[to : to+4]))
	if !addr.IsGlobalUnicast() || addr.IsPrivate() || addr.IsLoopback() {
		return
	}
	h.tuple[0] = packet[9]
	copy(h.tuple[1:5], packet[from:from+4])
	copy(h.tuple[5:9], packet[to:to+4])
	copy(h.tuple[9:11], b[src:src+2])
	copy(h.tuple[11:13], b[dst:dst+2])
	if packet[9] == 17 {
		if int(binary.BigEndian.Uint16(b[4:])) != len(b) {
			return
		}
		h.size = len(b) - 8
	} else {
		if len(b) < 20 {
			return
		}
		header := int(b[12]>>4) * 4
		if header < 20 || header > len(b) {
			return
		}
		h.flags = b[13] & 7
		if h.flags&2 != 0 {
			h.syn = binary.BigEndian.Uint32(b[4:])
		}
		h.size = len(b) - header
	}
	return h, h.size > 0 || h.flags != 0
}

func gameRef(leaseRef string, key gameTuple) string {
	var normalized [29]byte
	copy(normalized[:16], leaseRef)
	copy(normalized[16:], key[:])
	sum := sha256.Sum256(normalized[:])
	return hex.EncodeToString(sum[:8])
}
