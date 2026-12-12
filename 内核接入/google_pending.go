package mobilev2

import "time"

// The host adapter drives this even when no next TUN packet arrives. A partial TLS
// record cannot wait indefinitely for a segment that the local stack never sent.
func (c *filteredTUN) expiredGooglePending(now time.Time) [][]byte {
	var packets [][]byte
	for _, flow := range c.google.flows {
		if len(flow.pending) == 0 || flow.heldAt.IsZero() || now.Sub(flow.heldAt) < clientHelloTimeout {
			continue
		}
		flow.identified = true
		if c.googleDenied(flow.policy, now) {
			flow.blocked = true
			if c.tun != nil {
				c.writeTun(tcpReset(flow.lastPacket))
			}
		} else {
			packets = append(packets, flow.pending...)
		}
		flow.pending, flow.hello, flow.present = nil, nil, nil
	}
	return packets
}
