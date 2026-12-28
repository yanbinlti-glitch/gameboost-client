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
    private static volatile boolean refuseBinding;
    @Implements(Network.class)
    public static class VpnNetwork extends ShadowNetwork {
        @RealObject Network network;
        @Implementation protected void bindSocket(DatagramSocket socket) {
            assertEquals(vpn,network); bound++;
            if (refuseBinding) socket.close();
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
    private final ConcurrentMap<Long,String> observedTags=new ConcurrentHashMap<>();
    private long lastEcho=-100000;
    private ProbeRunner probes;
    private DeviceClient.Route fixtureRoute;
    private volatile String replyMode="valid";
    private Object originalAccount;
    private ExecutorService diagnosticStorage;
    private long start;

    @Before public void setup() throws Exception {
        bound=opened=0; refuseBinding=false; http=new Reply();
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
                    byte[] packetData=packet.getData();
                    long sequence=java.nio.ByteBuffer.wrap(packetData).getLong(4);
                    // The scratch buffer has a spare byte to detect oversized datagrams.
                    observedTags.put(sequence,ConnectionDiagnostics.probeTag(
                            java.util.Arrays.copyOf(packetData,packet.getLength())));
                    String mode=replyMode;
                    if ("cross_deadline".equals(mode)) ShadowSystemClock.advanceBy(Duration.ofMillis(100));
                    if ("silent".equals(mode)) continue;
                    packetData[2]='R';
                    if ("length".equals(mode)) packet.setLength(127);
                    if ("header".equals(mode)) packetData[2]='Q';
                    if ("payload".equals(mode)||"bad_then_valid".equals(mode)) packetData[12]^=1;
                    echo.send(packet);
                    if ("bad_then_valid".equals(mode)) {
                        packetData[12]^=1;
                        echo.send(packet);
                    }
                }
            } catch (IOException stopped) { if (!echo.isClosed()) throw new RuntimeException(stopped); }
        });
        DeviceClient.Route route=WarmupLifecycleTest.route();
        fixtureRoute=route;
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
        refuseBinding=false;
        if (probes!=null) probes.close();
        if (echo!=null) echo.close();
        if (echoWorker!=null) echoWorker.shutdownNow();
        if (echoTask!=null) echoTask.get(2,TimeUnit.SECONDS);
        if (diagnosticStorage!=null) {
            diagnosticStorage.submit(()->{}).get(3,TimeUnit.SECONDS);
            ReflectionHelpers.setStaticField(AccountClient.class,"cached",originalAccount);
            ReflectionHelpers.setStaticField(ConnectionDiagnostics.class,"inFlight",false);
            RuntimeEnvironment.getApplication().getSharedPreferences("connection_diagnostics",0).edit().clear().commit();
        }
    }
    private void observeWarmups() throws Exception {
        var app=RuntimeEnvironment.getApplication();
        originalAccount=ReflectionHelpers.getStaticField(AccountClient.class,"cached");
        diagnosticStorage=ReflectionHelpers.getStaticField(ConnectionDiagnostics.class,"STORAGE");
        ReflectionHelpers.setStaticField(ConnectionDiagnostics.class,"inFlight",true);
        app.getSharedPreferences("connection_diagnostics",0).edit().clear().commit();
        ReflectionHelpers.setStaticField(AccountClient.class,"cached",new JSONObject()
                .put("account",new JSONObject()).put("account_device_id","3".repeat(32)));
        ConnectionDiagnostics.Trace trace=ConnectionDiagnostics.begin(app);
        trace.bindLease(fixtureRoute.kcpLease);
        probes.setDiagnostics(trace);
    }
    private void round(int number,String mode) throws Exception {
        probes.reset();
        replyMode=mode;
        refuseBinding="bind_failure".equals(mode);
        ShadowSystemClock.advanceBy(Duration.ofMillis(TunnelWarmup.INTERVAL_MS));
        http=new Reply(); http.release.countDown();
        start=SystemClock.elapsedRealtime();
        probes.startWarmup(fixtureRoute,start,number);
        ReflectionHelpers.<ScheduledExecutorService>getField(probes,"executor").submit(()->{}).get(5,TimeUnit.SECONDS);
        ReflectionHelpers.<ScheduledFuture<?>>getField(probes,"nextTask").cancel(false);
    }
    private java.util.List<JSONObject> observed(String code,int number) throws Exception {
        diagnosticStorage.submit(()->{}).get(3,TimeUnit.SECONDS);
        var data=RuntimeEnvironment.getApplication().getSharedPreferences("connection_diagnostics",0);
        var queue=new org.json.JSONArray(data.getString("outbox","[]"));
        var events=new java.util.ArrayList<JSONObject>();
        for (int i=0;i<queue.length();i++) {
            var event=queue.getJSONObject(i).getJSONObject("event");
            var details=event.getJSONObject("details");
            if (code.equals(event.getString("code")) && details.getInt("round")==number) events.add(details);
        }
        return events;
    }
    private void finishFailedRound(String outcome) {
        assertEquals(TunnelWarmup.Result.WAIT,probes.readiness(start+9999,true));
        ShadowSystemClock.advanceBy(Duration.ofMillis(start+10000-SystemClock.elapsedRealtime()));
        assertEquals(TunnelWarmup.Result.FAILED,probes.readiness(SystemClock.elapsedRealtime(),true));
        probes.reportWarmup(outcome,true);
    }
    @Test public void failedBindingIsAProbeSubmissionFailureAndNeverCountsAsSent() throws Exception {
        observeWarmups();
        round(1,"bind_failure");
        finishFailedRound("failed");
        var failure=observed("probe_submit_failed",1).get(0);
        assertEquals("bind",failure.getString("stage"));
        assertTrue(failure.getString("probe_tag").matches("[a-f0-9]{16}"));
        assertTrue(observed("probe_sent",1).isEmpty());
        assertTrue(observed("probe_sample",1).isEmpty());
        var result=observed("warmup_result",1).get(0);
        assertEquals("probe_submit_failed",result.getString("reason"));
        assertEquals(1,result.getInt("send_errors"));
        assertEquals(0,result.getInt("sent"));
        assertEquals(0,result.getInt("timeouts"));
    }
    @Test public void malformedDatagramsAreReceivedAndRejectedInsteadOfCountingAsNoReply() throws Exception {
        observeWarmups();
        int number=0;
        for (String issue:new String[]{"length","header","payload"}) {
            round(++number,issue);
            finishFailedRound("failed");
            var sent=observed("probe_sent",number).get(0);
            var rejected=observed("probe_invalid",number).get(0);
            var sample=observed("probe_sample",number).get(0);
            var result=observed("warmup_result",number).get(0);
            assertEquals(sent.getString("probe_tag"),rejected.getString("probe_tag"));
            assertEquals(sent.getString("probe_tag"),sample.getString("probe_tag"));
            assertEquals(issue,sample.getString("invalid_reason"));
            assertEquals("invalid",sample.getString("validation"));
            assertEquals("probe_invalid",result.getString("reason"));
            assertEquals(1,result.getInt("rejected"));
            assertEquals(0,result.getInt("received"));
            assertEquals(0,result.getInt("timeouts"));
        }
    }
    @Test public void badReplyDoesNotEndTheWaitOrCountAsASecondSuccess() throws Exception {
        observeWarmups();
        round(1,"bad_then_valid");
        var result=observed("probe_sample",1).get(0);
        assertEquals("valid",result.getString("validation"));
        assertEquals(1,result.getInt("rejected"));
        assertEquals("payload",result.getString("invalid_reason"));
        replyMode="valid";
        sampleAfter(TunnelWarmup.INTERVAL_MS);
        waitFor(()->ProbeRunner.status().exit.equals("203.0.113.24"));
        assertEquals(TunnelWarmup.Result.WAIT,probes.readiness(SystemClock.elapsedRealtime(),true));
        sampleAfter(TunnelWarmup.INTERVAL_MS);
        assertEquals(TunnelWarmup.Result.READY,probes.readiness(SystemClock.elapsedRealtime(),true));
        probes.reportWarmup("ready",true);
        var summary=observed("warmup_result",1).get(0);
        assertEquals(3,summary.getInt("consecutive"));
        assertEquals(3,summary.getInt("received"));
        assertEquals(1,summary.getInt("rejected"));
        assertTrue(summary.getBoolean("fresh"));
    }
    @Test public void firstRoundValidSampleSurvivesTimeoutInSameRoundAndNextRound() throws Exception {
        observeWarmups();
        round(1,"valid");
        replyMode="silent";
        sampleAfter(TunnelWarmup.INTERVAL_MS);
        finishFailedRound("retry");
        round(2,"silent");
        finishFailedRound("failed");
        var first=observed("warmup_result",1).get(0);
        var second=observed("warmup_result",2).get(0);
        assertEquals("probe_unstable",first.getString("reason"));
        assertEquals(1,first.getInt("received"));
        assertEquals(1,first.getInt("timeouts"));
        assertEquals(0,first.getInt("consecutive"));
        assertEquals("probe_no_reply",second.getString("reason"));
        assertEquals(1,second.getInt("timeouts"));
        assertEquals(0,second.getInt("received"));
        assertEquals(10000,second.getLong("round_ms"));
        var old=observed("probe_sample",1).get(0);
        var recent=observed("probe_sample",2).get(0);
        assertEquals(1,old.getInt("sequence"));
        assertEquals(1,recent.getInt("sequence"));
        assertEquals("valid",old.getString("validation"));
        assertEquals("none",recent.getString("validation"));
        assertNotEquals(old.getString("probe_tag"),recent.getString("probe_tag"));
        assertEquals(old.getString("lease_ref"),recent.getString("lease_ref"));
    }
    @Test public void udpObservationsPairByAttemptLeaseRoundSequenceAndTag() throws Exception {
        var app=RuntimeEnvironment.getApplication();
        var prefs=app.getSharedPreferences("connection_diagnostics",0);
        var storage=ReflectionHelpers.<ExecutorService>getStaticField(ConnectionDiagnostics.class,"STORAGE");
        Object previous=ReflectionHelpers.getStaticField(AccountClient.class,"cached");
        ReflectionHelpers.setStaticField(ConnectionDiagnostics.class,"inFlight",true);
        prefs.edit().clear().commit();
        try {
            // The Python node fixture uses the same 124-byte all-zero probe body.
            assertEquals("7b8ec8dd836b564f",ConnectionDiagnostics.probeTag(new byte[128]));
            ReflectionHelpers.setStaticField(AccountClient.class,"cached",new JSONObject()
                    .put("account",new JSONObject()).put("account_device_id","3".repeat(32)));
            ConnectionDiagnostics.Trace trace=ConnectionDiagnostics.begin(app);
            trace.bindLease("2".repeat(32));
            probes.setDiagnostics(trace);
            sampleAfter(TunnelWarmup.INTERVAL_MS);
            sampleAfter(TunnelWarmup.INTERVAL_MS);
            storage.submit(()->{}).get(3,TimeUnit.SECONDS);
            org.json.JSONArray events=new org.json.JSONArray(prefs.getString("outbox","[]"));
            assertEquals(5,events.length());
            for(int i=1;i<events.length();i++){
                JSONObject event=events.getJSONObject(i).getJSONObject("event");
                assertEquals(trace.id,event.getString("attempt"));
                assertEquals(i%2==1?"probe_sent":"probe_sample",event.getString("code"));
                JSONObject details=event.getJSONObject("details");
                assertEquals("0d6ba19b62531ccb",details.getString("lease_ref"));
                assertEquals(i+1,details.getInt("event_seq"));
                assertEquals(1,details.getInt("round"));
                long sequence=details.getLong("sequence");
                assertEquals(2+(i-1)/2,sequence);
                assertEquals(observedTags.get(sequence),details.getString("probe_tag"));
                if(i%2==0)assertEquals("ready",details.getString("outcome"));
                // The VPN is a fixture, so do not invent a direct or relay slot.
                assertFalse(details.has("slot"));
                assertFalse(details.has("path"));
            }
            assertNotEquals(observedTags.get(2L),observedTags.get(3L));
        } finally {
            probes.setDiagnostics(null);
            storage.submit(()->{}).get(3,TimeUnit.SECONDS);
            ReflectionHelpers.setStaticField(AccountClient.class,"cached",previous);
            ReflectionHelpers.setStaticField(ConnectionDiagnostics.class,"inFlight",false);
            prefs.edit().clear().commit();
        }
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
    @Test public void usageOnlyConsumesCompletedPostWarmupProbesAndClearsThemOnReset() throws Exception {
        observeWarmups();
        round(1,"valid");
        sampleAfter(TunnelWarmup.INTERVAL_MS);
        sampleAfter(TunnelWarmup.INTERVAL_MS);
        waitFor(()->ProbeRunner.status().exit.equals("203.0.113.24"));
        assertEquals(TunnelWarmup.Result.READY,probes.readiness(SystemClock.elapsedRealtime(),true));
        probes.finishWarmup();
        assertNull(probes.usageProbe());
        for (String mode:new String[]{"silent","payload","bad_then_valid"}) {
            replyMode=mode;
            sampleAfter(ProbeStats.INTERVAL_MS);
            var result=probes.usageProbe();
            assertNotNull(result);
            assertEquals(mode.equals("silent")?"none":mode.equals("payload")?"invalid":"valid",result.result());
            assertTrue(result.sent()<=result.at());
            assertEquals(observedTags.get(ReflectionHelpers.<Long>getField(probes,"sequence")),result.tag());
            assertEquals(mode.equals("bad_then_valid"),result.rtt()>=0);
        }
        refuseBinding=true;
        sampleAfter(ProbeStats.INTERVAL_MS);
        assertEquals("send_failed",probes.usageProbe().result());
        assertEquals(3,observed("probe_sent",1).size());
        probes.reset();
        assertNull(probes.usageProbe());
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
    @Test public void deadlineStopsNewProbesBeforeBinding() {
        sampleAfter(7750); sampleAfter(1100);
        assertEquals(3,bound);
        sampleAfter(1150);
        assertEquals(3,bound);
        assertEquals(TunnelWarmup.Result.FAILED,probes.readiness(SystemClock.elapsedRealtime(),true));
    }
    @Test public void replyCrossingDeadlineCannotCount() {
        sampleAfter(7750); sampleAfter(1100);
        replyMode="cross_deadline";
        sampleAfter(1100);
        assertEquals(4,bound);
        assertEquals(2,ReflectionHelpers.<TunnelWarmup>getField(probes,"warmup").consecutiveSamples());
        assertEquals(TunnelWarmup.Result.FAILED,probes.readiness(SystemClock.elapsedRealtime(),true));
    }
    @Test public void staleTickCannotEnterReplacementRound() throws Exception {
        long old=ReflectionHelpers.getField(probes,"generation");
        round(2,"valid");
        int before=bound;
        ShadowSystemClock.advanceBy(Duration.ofMillis(1100));
        ReflectionHelpers.callInstanceMethod(probes,"tick",ReflectionHelpers.ClassParameter.from(long.class,old));
        assertEquals(before,bound);
        assertEquals(1,ReflectionHelpers.<TunnelWarmup>getField(probes,"warmup").consecutiveSamples());
    }
}
