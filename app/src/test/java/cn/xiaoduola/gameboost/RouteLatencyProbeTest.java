package cn.xiaoduola.gameboost;

import java.net.InetAddress;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public final class RouteLatencyProbeTest {
    @Test public void matchesEchoReplyOnlyForExpectedSourceSequenceAndPayload() throws Exception {
        InetAddress destination = InetAddress.getByName("8.8.8.8");
        byte[] request = RouteLatencyProbe.newEchoRequest();
        assertEquals(8, request[0]);
        assertEquals(0, request[1]);
        byte[] reply = request.clone();
        reply[0] = 0;
        assertTrue(RouteLatencyProbe.validEchoReply(destination, destination, request, reply, reply.length));
        assertFalse(RouteLatencyProbe.validEchoReply(destination, InetAddress.getByName("8.8.4.4"), request, reply, reply.length));
        assertFalse(RouteLatencyProbe.validEchoReply(destination, destination, request, reply, reply.length - 1));
        assertFalse(RouteLatencyProbe.validEchoReply(destination, destination, request, reply, reply.length + 1));
        assertFalse(RouteLatencyProbe.validEchoReply(destination, destination, request, new byte[0], reply.length));
        assertFalse(RouteLatencyProbe.validEchoReply(destination, destination, request, request, request.length));

        for (int changed : new int[] {1, 6, 7, 8, reply.length - 1}) {
            byte[] invalid = reply.clone();
            invalid[changed] ^= 1;
            assertFalse("changed offset " + changed,
                    RouteLatencyProbe.validEchoReply(destination, destination, request, invalid, invalid.length));
        }
    }

    @Test public void filtersPrivateSharedDocumentationAndReservedTargets() throws Exception {
        for (String address : new String[] {
                "0.0.0.0", "0.8.8.8", "10.0.0.1", "100.64.0.0", "100.127.255.255", "127.0.0.1",
                "169.254.169.254", "172.16.0.0", "172.31.255.255", "192.0.0.1", "192.0.2.4", "192.88.99.1",
                "192.168.0.1", "198.18.0.0", "198.19.255.255", "198.51.100.7", "203.0.113.8", "224.0.0.1",
                "239.255.255.255", "240.0.0.1", "255.255.255.255", "::1", "2001:4860:4860::8888"
        }) assertFalse(address, RouteLatencyProbe.isGlobalIpv4(InetAddress.getByName(address)));

        for (String address : new String[] {"1.1.1.1", "8.8.8.8", "100.63.255.255", "100.128.0.0", "172.32.0.1"}) {
            assertTrue(address, RouteLatencyProbe.isGlobalIpv4(InetAddress.getByName(address)));
        }
        assertFalse(RouteLatencyProbe.isGlobalIpv4(null));
    }

    @Test public void neverFallsBackWhenNoUnderlyingNetworkIsAvailable() {
        assertEquals(-1, RouteLatencyProbe.measure(null, "8.8.8.8"));
    }
}
