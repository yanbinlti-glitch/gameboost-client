package cn.xiaoduola.gameboost;

import android.net.Network;
import android.os.SystemClock;
import android.system.ErrnoException;
import android.system.Os;
import android.system.OsConstants;
import android.system.StructPollfd;
import java.io.FileDescriptor;
import java.io.IOException;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.security.SecureRandom;

/** Measures the phone's ICMP round trip to a public IPv4 route entry. */
final class RouteLatencyProbe {
    private static final int PACKET_SIZE = 32;
    private static final int ECHO_REQUEST = 8;
    private static final int ECHO_REPLY = 0;
    // Android's native socket flag is stable but not exposed by the public Java OsConstants.
    private static final int MSG_DONTWAIT = 0x40;
    private static final long TIMEOUT_NANOS = 1_200_000_000L;
    private static final SecureRandom RANDOM = new SecureRandom();

    private RouteLatencyProbe() {}

    /** Call off the main thread with the current underlying non-VPN network. */
    static int measure(Network network, String host) {
        if (network == null || host == null || host.isEmpty() || Thread.currentThread().isInterrupted()) return -1;
        FileDescriptor socket = null;
        try {
            InetAddress destination = null;
            for (InetAddress candidate : network.getAllByName(host)) {
                if (isGlobalIpv4(candidate)) {
                    destination = candidate;
                    break;
                }
            }
            if (destination == null || Thread.currentThread().isInterrupted()) return -1;

            socket = Os.socket(OsConstants.AF_INET, OsConstants.SOCK_DGRAM, OsConstants.IPPROTO_ICMP);
            network.bindSocket(socket);

            byte[] request = newEchoRequest();
            long started = SystemClock.elapsedRealtimeNanos();
            if (Os.sendto(socket, request, 0, request.length, MSG_DONTWAIT, destination, 0) != request.length) return -1;
            return receive(socket, destination, request, started);
        } catch (ErrnoException | IOException | SecurityException | IllegalArgumentException unavailable) {
            return -1;
        } finally {
            if (socket != null) {
                try { Os.close(socket); }
                catch (ErrnoException ignored) { }
            }
        }
    }

    private static int receive(FileDescriptor socket, InetAddress destination, byte[] request, long started)
            throws ErrnoException, IOException {
        StructPollfd watch = new StructPollfd();
        watch.fd = socket;
        watch.events = (short) OsConstants.POLLIN;
        StructPollfd[] watches = {watch};
        byte[] reply = new byte[PACKET_SIZE + 1];
        while (!Thread.currentThread().isInterrupted()) {
            long remaining = TIMEOUT_NANOS - (SystemClock.elapsedRealtimeNanos() - started);
            if (remaining <= 0) break;
            int timeoutMillis = (int) ((remaining + 999_999L) / 1_000_000L);
            try {
                if (Os.poll(watches, timeoutMillis) == 0 || (watch.revents & OsConstants.POLLIN) == 0) break;
                InetSocketAddress source = new InetSocketAddress(0);
                int count = Os.recvfrom(socket, reply, 0, reply.length, MSG_DONTWAIT, source);
                long elapsed = SystemClock.elapsedRealtimeNanos() - started;
                if (elapsed < 0 || elapsed > TIMEOUT_NANOS || Thread.currentThread().isInterrupted()) break;
                if (validEchoReply(destination, source.getAddress(), request, reply, count)) {
                    return Math.max(1, (int) Math.round(elapsed / 1_000_000.0));
                }
            } catch (ErrnoException failure) {
                if (failure.errno != OsConstants.EINTR && failure.errno != OsConstants.EAGAIN) throw failure;
            }
        }
        return -1;
    }

    static byte[] newEchoRequest() {
        byte[] request = new byte[PACKET_SIZE];
        RANDOM.nextBytes(request);
        request[0] = ECHO_REQUEST;
        // The Linux ping socket supplies the checksum and identifier. Keep a random sequence and payload.
        for (int i = 1; i < 6; i++) request[i] = 0;
        return request;
    }

    static boolean validEchoReply(InetAddress destination, InetAddress source, byte[] request, byte[] reply, int count) {
        if (!destination.equals(source) || request.length != PACKET_SIZE || count != PACKET_SIZE
                || reply.length < PACKET_SIZE || reply[0] != ECHO_REPLY || reply[1] != 0) return false;
        // Check the complete echoed sequence and nonce. The kernel checks the checksum and socket identifier.
        for (int i = 6; i < PACKET_SIZE; i++) if (request[i] != reply[i]) return false;
        return true;
    }

    static boolean isGlobalIpv4(InetAddress address) {
        if (!(address instanceof Inet4Address)) return false;
        byte[] bytes = address.getAddress();
        int first = bytes[0] & 255;
        int second = bytes[1] & 255;
        int third = bytes[2] & 255;
        if (first == 0 || first == 10 || first == 127 || first >= 224) return false;
        if (first == 100 && second >= 64 && second <= 127) return false;
        if (first == 169 && second == 254) return false;
        if (first == 172 && second >= 16 && second <= 31) return false;
        // Special-purpose, private and documentation blocks. Exclude the whole protocol-assignment block.
        if (first == 192 && (second == 168 || second == 0 && (third == 0 || third == 2)
                || second == 88 && third == 99)) return false;
        if (first == 198 && (second == 18 || second == 19 || second == 51 && third == 100)) return false;
        return first != 203 || second != 0 || third != 113;
    }
}
