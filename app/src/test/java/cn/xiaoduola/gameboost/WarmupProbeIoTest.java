package cn.xiaoduola.gameboost;

import android.net.*;
import android.os.SystemClock;
import java.net.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.*;
import org.json.JSONObject;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.shadows.*;
import org.robolectric.util.ReflectionHelpers;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

/** Real UDP echo plus a controllable HTTP peer; Android Network binding is a fixture. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=35,shadows=WarmupProbeIoTest.VpnNetwork.class)
public final class WarmupProbeIoTest {
    static Network vpn;
    static volatile Reply http;
    static int bound, opened;
    @Implements(Network.class)
    public static class VpnNetwork extends ShadowNetwork {
        @RealObject Network network;
        @Implementation protected void bindSocket(DatagramSocket socket) {
            assertEquals(vpn,network); bound++;
        }
        @Implementation protected URLConnection openConnection(URL url,java.net.Proxy proxy) {
            assertEquals(vpn,network); assertEquals(java.net.Proxy.NO_PROXY,proxy); opened++;
            http.url=url; return http;
        }
    }
    static class Reply extends HttpURLConnection {
        final CountDownLatch started=new CountDownLatch(1), release=new CountDownLatch(1);
        volatile boolean disconnected;
        volatile URL url;
        Reply() throws Exception { super(new URL("https://fixture.example")); }
        @Override public int getResponseCode() throws IOException {
            started.countDown();
            try { if (!release.await(5,TimeUnit.SECONDS)) throw new IOException("fixture timeout"); }
            catch (InterruptedException cancelled) { throw new IOException(cancelled); }
            return 200;
        }
        @Override public InputStream getInputStream() {
            String challenge=url.getQuery().substring("challenge=".length());
            return new ByteArrayInputStream(("{\"challenge\":\""+challenge+"\",\"ip\":\"203.0.113.24\"}")
                    .getBytes(StandardCharsets.UTF_8));
        }
        @Override public void disconnect() { disconnected=true; release.countDown(); }
        @Override public void connect() { }
        @Override public boolean usingProxy() { return false; }
    }
    private DatagramSocket echo;
    private ExecutorService echoWorker;
    private Future<?> echoTask;
    private long lastEcho=-100000;
    private ProbeRunner probes;
    private long start;

    @Before public void setup() throws Exception {
        bound=opened=0; http=new Reply();
        var app=RuntimeEnvironment.getApplication();
        ConnectivityManager cm=app.getSystemService(ConnectivityManager.class);
        shadowOf(cm).clearAllNetworks(); vpn=ShadowNetwork.newInstance(222);
        shadowOf(cm).addNetwork(vpn,null);
        NetworkCapabilities caps=ShadowNetworkCapabilities.newInstance();
        shadowOf(caps).addTransportType(NetworkCapabilities.TRANSPORT_VPN);
        shadowOf(cm).setNetworkCapabilities(vpn,caps);
        LinkProperties link=new LinkProperties();
        LinkAddress address=ReflectionHelpers.callConstructor(LinkAddress.class,
                ReflectionHelpers.ClassParameter.from(String.class,"10.78.0.2/32"));
        ReflectionHelpers.callInstanceMethod(link,"addLinkAddress",ReflectionHelpers.ClassParameter.from(LinkAddress.class,address));
        shadowOf(cm).setLinkProperties(vpn,link);
        echo=new DatagramSocket(0,InetAddress.getByName("127.0.0.1"));
        echoWorker=Executors.newSingleThreadExecutor();
        echoTask=echoWorker.submit(() -> {
            try {
                while (!echo.isClosed()) {
                    DatagramPacket packet=new DatagramPacket(new byte[129],129); echo.receive(packet);
                    assertEquals(128,packet.getLength()); assertEquals('Q',packet.getData()[2]);
                    // Match the deployed Python TunnelProbe's per-source-IP limiter.
                    long now=SystemClock.elapsedRealtime();
                    if (now-lastEcho<1000) continue;
                    lastEcho=now;
                    packet.getData()[2]='R'; echo.send(packet);
                }
            } catch (IOException stopped) { if (!echo.isClosed()) throw new RuntimeException(stopped); }
        });
        DeviceClient.Route route=WarmupLifecycleTest.route();
        // Production Route strictly validates 10.78.0.1:51821; only this fixture redirects its peer.
        JSONObject node=new JSONObject().put("protocol",2).put("address","127.0.0.1").put("port",echo.getLocalPort()).put("ready",true);
        ReflectionHelpers.setField(route,"nodeProbe",node);
        ReflectionHelpers.setField(route,"exitProbe",new JSONObject().put("url","https://fixture.example").put("token","fixture"));
        probes=new ProbeRunner(app); start=SystemClock.elapsedRealtime(); probes.startWarmup(route,start);
        assertTrue(http.started.await(2,TimeUnit.SECONDS));
        waitFor(() -> !ProbeRunner.status().metrics.latency.equals("—"));
        // Deterministic clock and scheduling for the remaining real UDP round trips.
        ReflectionHelpers.<ScheduledExecutorService>getField(probes,"executor").submit(() -> {}).get(2,TimeUnit.SECONDS);
        ReflectionHelpers.<ScheduledFuture<?>>getField(probes,"nextTask").cancel(false);
    }
    private void sampleAfter(long ms) {
        ShadowSystemClock.advanceBy(Duration.ofMillis(ms));
        long epoch=ReflectionHelpers.getField(probes,"generation");
        ReflectionHelpers.callInstanceMethod(probes,"tick",ReflectionHelpers.ClassParameter.from(long.class,epoch));
    }
    private static void waitFor(java.util.function.BooleanSupplier condition) throws Exception {
        long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(2);
        while (!condition.getAsBoolean() && System.nanoTime()<deadline) Thread.sleep(5);
        assertTrue(condition.getAsBoolean());
    }
    @After public void cleanup() throws Exception {
        if (probes!=null) probes.close();
        if (echo!=null) echo.close();
        if (echoWorker!=null) echoWorker.shutdownNow();
        if (echoTask!=null) echoTask.get(2,TimeUnit.SECONDS);
    }
    @Test public void realThreeRoundTripsContinueWhileHttpIsBlockedAndPublishExitAfterRelease() throws Exception {
        sampleAfter(TunnelWarmup.INTERVAL_MS); sampleAfter(TunnelWarmup.INTERVAL_MS);
        assertEquals(3,bound); assertEquals(1,opened);
        assertFalse(ProbeRunner.status().metrics.jitter.equals("—"));
        assertEquals("0.0",ProbeRunner.status().metrics.loss);
        assertEquals(TunnelWarmup.Result.WAIT,probes.readiness(SystemClock.elapsedRealtime(),true));
        http.release.countDown(); waitFor(() -> ProbeRunner.status().exit.equals("203.0.113.24"));
        assertEquals(TunnelWarmup.Result.READY,probes.readiness(SystemClock.elapsedRealtime(),true));
        assertTrue(SystemClock.elapsedRealtime()-start<4000);
    }
    @Test public void fourSecondFallbackKeepsExitRequestAliveThenFillsSameSnapshot() throws Exception {
        sampleAfter(TunnelWarmup.INTERVAL_MS); sampleAfter(TunnelWarmup.INTERVAL_MS);
        sampleAfter(3999-2*TunnelWarmup.INTERVAL_MS);
        assertEquals(TunnelWarmup.Result.WAIT,probes.readiness(start+3999,true));
        sampleAfter(1);
        assertEquals(TunnelWarmup.Result.READY,probes.readiness(SystemClock.elapsedRealtime(),true));
        probes.finishWarmup();
        assertFalse(http.disconnected); assertEquals(1,opened);
        http.release.countDown(); waitFor(() -> ProbeRunner.status().exit.equals("203.0.113.24"));
        assertEquals("0.0",ProbeRunner.status().metrics.loss);
    }
    @Test public void earlySchedulerWakeUsesRemainingDeadlineInsteadOfSkippingAnotherInterval() {
        ShadowSystemClock.advanceBy(Duration.ofMillis(500));
        long epoch=ReflectionHelpers.getField(probes,"generation");
        ReflectionHelpers.callInstanceMethod(probes,"cycle",ReflectionHelpers.ClassParameter.from(long.class,epoch));
        ScheduledFuture<?> next=ReflectionHelpers.getField(probes,"nextTask");
        long delay=next.getDelay(TimeUnit.MILLISECONDS); next.cancel(false);
        assertTrue("remaining delay="+delay,delay>400 && delay<=550);
        assertEquals(1,bound);
        sampleAfter(TunnelWarmup.INTERVAL_MS-500);
        assertEquals(2,bound);
        assertEquals("0.0",ProbeRunner.status().metrics.loss);
    }
    @Test public void cancellingBlockingHttpPreventsLateResultAndShutsDownWorkers() throws Exception {
        probes.close();
        assertTrue(http.disconnected);
        assertEquals("未连接",ProbeRunner.status().metrics.state);
        http.release.countDown();
        assertTrue(ReflectionHelpers.<ExecutorService>getField(probes,"exitExecutor").awaitTermination(2,TimeUnit.SECONDS));
        assertEquals("未检测",ProbeRunner.status().exit);
        assertEquals(TunnelWarmup.Result.FAILED,probes.readiness(start+4000,true));
    }
}
