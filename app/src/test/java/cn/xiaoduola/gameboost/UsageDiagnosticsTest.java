package cn.xiaoduola.gameboost;

import android.os.SystemClock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;
import org.robolectric.shadows.ShadowSystemClock;
import org.robolectric.util.ReflectionHelpers;
import static org.junit.Assert.*;

/** Real per-attempt recorder and bounded offline outbox. Only time, counters and probe results are synthetic. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=35, instrumentedPackages={"cn.xiaoduola.gameboost"},shadows=ConnectionDiagnosticsTest.Http.class)
public class UsageDiagnosticsTest {
    private static final UsageDiagnostics.Link DIRECT=new UsageDiagnostics.Link(0,1,5,"direct","1".repeat(32),"wifi","unknown");
    private static final UsageDiagnostics.Link RELAY=new UsageDiagnostics.Link(0,2,9,"relay","4".repeat(32),"wifi","path_timeout");
    private static final UsageDiagnostics.Link CELL=new UsageDiagnostics.Link(1,1,12,"direct","1".repeat(32),"cellular","unready");
    private final ConnectionDiagnosticsTest fixture=new ConnectionDiagnosticsTest();
    private ConnectionDiagnostics.Trace trace;
    private UsageDiagnostics observer;
    private long origin;

    // Shadow only JNI. Exercise the actual host telemetry reader and installed-path metadata.
    @Implements(value=cn.duola.kernel.mobilev2.Client.class,isInAndroidSdk=false)
    public static class Counters {
        static String json;
        static Runnable duringRead;
        @Implementation protected static void __staticInitializer__() { }
        @Implementation protected String telemetryJSON() {
            if (json==null) throw new UnsatisfiedLinkError("optional telemetry missing");
            if (duringRead!=null) duringRead.run();
            return json;
        }
        @Implementation protected long activeSlot() { return 1; }
        @Implementation protected boolean pathReady(long slot) { return slot==1; }
        @Implementation protected long pathIdleMillis(long slot) { return 75; }
        @Implementation protected long uploadBytes() { return 34; }
        @Implementation protected long downloadBytes() { return 56; }
    }
    @Before public void prepare() throws Exception {
        fixture.prepare();
        trace=ConnectionDiagnostics.begin(RuntimeEnvironment.getApplication());
        trace.bindLease("1".repeat(32));
        trace.record("connected",ConnectionDiagnostics.fields());
        observer=new UsageDiagnostics(trace);
        origin=SystemClock.elapsedRealtime();
    }
    @After public void reset() throws Exception { fixture.reset(); }

    private UsageDiagnostics.Probe reply(String result,long start,long end) {
        return new UsageDiagnostics.Probe(origin+start,origin+end,result,"valid".equals(result)?end-start:-1,"f".repeat(16));
    }
    private void tick(long ms,UsageDiagnostics.Link link,long up,long down,boolean healthy,UsageDiagnostics.Probe probe) {
        ShadowSystemClock.advanceBy(Duration.ofMillis(origin+ms-SystemClock.elapsedRealtime()));
        observer.observe(new UsageDiagnostics.Frame(origin+ms,healthy,link==null?"offline":link.network(),link,
                up,down,ms/1000,0,0,healthy?50:6000,!healthy),probe);
    }
    private JSONArray queue() throws Exception {
        ReflectionHelpers.<ExecutorService>getStaticField(ConnectionDiagnostics.class,"STORAGE")
                .submit(()->{}).get(8,TimeUnit.SECONDS);
        return new JSONArray(RuntimeEnvironment.getApplication().getSharedPreferences("connection_diagnostics",0)
                .getString("outbox","[]"));
    }
    private List<JSONObject> events(String code) throws Exception {
        List<JSONObject> result=new ArrayList<>();
        JSONArray data=queue();
        for (int i=0;i<data.length();i++) {
            var event=data.getJSONObject(i).getJSONObject("event");
            if (code.equals(event.getString("code"))) {
                assertEquals(trace.id,event.getString("attempt"));
                assertTrue(event.getJSONObject("details").has("lease_ref"));
                result.add(event.getJSONObject("details"));
            }
        }
        return result;
    }

    @Test @Config(instrumentedPackages={"cn.duola.kernel.mobilev2"},
            shadows={Counters.class,ConnectionDiagnosticsTest.Http.class})
    public void hostReadsOnlyUsableCountersAndInstalledPathWithOptionalTelemetry() throws Exception {
        var tunnel=org.robolectric.shadow.api.Shadow.newInstanceOf(KcpTunnel.class);
        var client=org.robolectric.shadow.api.Shadow.newInstanceOf(cn.duola.kernel.mobilev2.Client.class);
        var endpoint=new DeviceClient.Endpoint("192.0.2.2",32000,"relay","test","4".repeat(32),"");
        Class<?> pathType=Class.forName(KcpTunnel.class.getName()+"$Path");
        Object slot=ReflectionHelpers.callConstructor(pathType);
        Object paths=java.lang.reflect.Array.newInstance(pathType,2);
        java.lang.reflect.Array.set(paths,0,ReflectionHelpers.callConstructor(pathType));
        java.lang.reflect.Array.set(paths,1,slot);
        ReflectionHelpers.setField(slot,"installed",org.robolectric.shadows.ShadowNetwork.newInstance(222));
        ReflectionHelpers.setField(slot,"generation",2);
        ReflectionHelpers.setField(slot,"startSequence",9);
        ReflectionHelpers.setField(slot,"endpoint",endpoint);
        ReflectionHelpers.setField(slot,"switchReason","failback");
        ReflectionHelpers.setField(tunnel,"path",paths);
        ReflectionHelpers.setField(tunnel,"phoenix",new KcpTunnel.Phoenix(List.of(endpoint)));
        ReflectionHelpers.setField(tunnel,"client",client);
        ReflectionHelpers.setField(tunnel,"diagnostics",trace);
        ReflectionHelpers.setField(tunnel,"diagnosticPhysical",NetworkRecovery.BOTH);
        assertTrue(tunnel.recordActivePath());
        assertFalse(tunnel.recordActivePath());
        Counters.json=new JSONObject().put("active_slot",1).put("ready",true)
                .put("upload_bytes",210).put("download_bytes",360).put("retrans_sent",7)
                .put("tun_write_failures",3).put("local_drops",4)
                .put("extra","never-export-this").toString();
        var frame=tunnel.usageFrame(origin,false);
        assertTrue(frame.ready());
        assertEquals("dual",frame.physical());
        assertEquals(1,frame.link().slot());
        assertEquals("relay",frame.link().kind());
        assertEquals("failback",frame.link().reason());
        assertEquals(2,frame.link().generation());
        assertEquals(9,frame.link().pathSeq());
        assertEquals(75,frame.idle());
        assertEquals(210,frame.up());
        assertEquals(360,frame.down());
        assertEquals(7,frame.retrans());
        assertEquals(3,frame.tunFailures());
        assertEquals(4,frame.localDrops());
        observer.observe(frame,null);
        assertFalse(queue().toString().contains("never-export-this"));
        assertFalse(queue().toString().contains(endpoint.host));
        Counters.duringRead=()->ReflectionHelpers.setField(slot,"generation",3);
        try { assertNull(tunnel.usageFrame(origin+500,true)); }
        finally { Counters.duringRead=null; }
        Counters.json=new JSONObject().put("active_slot",0).toString();
        assertNull(tunnel.usageFrame(origin+1000,true));
        Counters.json=null;
        var fallback=tunnel.usageFrame(origin+2000,true);
        assertEquals(34,fallback.up());
        assertEquals(56,fallback.down());
        assertEquals(-1,fallback.retrans());
        assertEquals(-1,fallback.localDrops());
    }

    @Test public void multipleFaultsAndSwitchesRequireNewLayerSpecificEvidence() throws Exception {
        tick(0,DIRECT,10,20,true,null);
        tick(1000,DIRECT,200,240,true,reply("valid",500,900));
        tick(2000,DIRECT,300,240,true,null);
        tick(3000,DIRECT,400,240,true,null);
        tick(4000,DIRECT,500,240,true,reply("none",1800,3900));
        tick(5000,RELAY,750,350,true,null);  // Handshake bytes straddle the switch.
        tick(6000,RELAY,750,350,true,reply("valid",4700,5800)); // Old path, late reply.
        assertTrue(events("usage_recovered").isEmpty());
        tick(7000,RELAY,750,350,true,reply("valid",6300,6700));
        tick(8000,RELAY,900,500,true,null);
        tick(9000,null,900,500,false,null);
        tick(10000,CELL,1700,1000,true,null);
        tick(11000,CELL,1800,1150,true,null);
        tick(12000,CELL,2100,1500,true,null);
        var faults=events("usage_fault");
        var switches=events("usage_switch");
        var recoveries=events("usage_recovered");
        assertEquals(2,faults.size());
        assertEquals(2,recoveries.size());
        assertEquals(2,switches.size());
        assertEquals("flow_stall",faults.get(0).getString("issue"));
        assertEquals(4,faults.get(0).getJSONArray("before").length());
        assertEquals("network_unavailable",faults.get(1).getString("issue"));
        assertEquals("direct",switches.get(0).getString("from_path"));
        assertEquals("relay",switches.get(0).getString("path"));
        assertEquals("path_timeout",switches.get(0).getString("switch_reason"));
        assertEquals("network_changed",switches.get(1).getString("switch_reason"));
        assertEquals("cellular",switches.get(1).getString("network"));
        assertEquals("probe",recoveries.get(0).getString("proof"));
        assertEquals(7000,recoveries.get(0).getLong("since_ms"));
        assertEquals("traffic",recoveries.get(1).getString("proof"));
        assertEquals(100,recoveries.get(1).getInt("tx_bytes"));
        assertEquals(150,recoveries.get(1).getInt("rx_bytes"));
        assertEquals(1,recoveries.get(1).getInt("retrans"));
        for (int i=0;i<2;i++) {
            int seq=faults.get(i).getInt("event_seq");
            assertEquals(seq,switches.get(i).getInt("fault_seq"));
            assertEquals(seq,recoveries.get(i).getInt("fault_seq"));
            assertEquals(switches.get(i).getInt("event_seq"),recoveries.get(i).getInt("switch_seq"));
        }
        assertNotEquals(faults.get(0).getInt("fault_seq"),faults.get(1).getInt("fault_seq"));
        var tail=events("usage_sample");
        assertEquals(12000,tail.get(tail.size()-1).getInt("since_ms"));
        observer.finish(origin+12300,false);
        trace.record("disconnected",ConnectionDiagnostics.fields("reason","manual_stop"));
        var rows=LocalOperationLog.snapshotFor(trace.device);
        assertEquals(1,rows.size());
        assertEquals("使用中曾出现异常",rows.get(0).title);
        assertEquals(trace.diagnosticId(),rows.get(0).diagnostic);
        assertTrue(LocalOperationLog.snapshotFor("9".repeat(32)).isEmpty());
        assertTrue(LocalOperationLog.snapshot().isEmpty());
    }

    @Test public void switchWithoutProofThenFailureAndDropNeverBecomeRecovery() throws Exception {
        tick(0,DIRECT,500,600,true,null);
        tick(1000,DIRECT,600,600,false,null);
        tick(2000,RELAY,800,800,true,null);
        tick(3000,RELAY,810,800,true,null);
        assertTrue(events("usage_unrecovered").isEmpty());
        tick(5000,RELAY,920,800,true,reply("none",2800,4800));
        tick(6000,RELAY,950,800,false,null);
        observer.finish(origin+6100,true);
        trace.record("dropped",ConnectionDiagnostics.fields("reason","tunnel_closed"));
        tick(7000,DIRECT,1500,1500,true,reply("valid",6500,6900));
        assertEquals(1,events("usage_fault").size());
        assertEquals(1,events("usage_unrecovered").size());
        assertEquals(1,events("dropped").size());
        assertTrue(events("usage_recovered").isEmpty());
        var rows=LocalOperationLog.snapshotFor(trace.device);
        assertEquals(1,rows.size());
        assertEquals("连接异常断开",rows.get(0).title);
        assertEquals(trace.diagnosticId(),rows.get(0).diagnostic);
    }

    @Test public void idleEvenWithStaleCountersAndNoProbeIsNotAStreamInterruption() throws Exception {
        tick(0,DIRECT,10,20,true,null);
        tick(1000,DIRECT,20,30,true,null);
        for (int n=2;n<=1200;n++) {
            long at=origin+1000L*n;
            ShadowSystemClock.advanceBy(Duration.ofMillis(1000));
            observer.observe(new UsageDiagnostics.Frame(at,true,"wifi",DIRECT,20,30,0,0,0,n*1000,true),null);
        }
        var summaries=events("usage_summary");
        assertEquals(30,summaries.size());
        assertEquals(1200000,summaries.get(29).getLong("since_ms"));
        assertEquals(30000,summaries.get(29).getLong("span_ms"));
        assertEquals(0,summaries.get(29).getLong("rx_bytes"));
        assertTrue(summaries.get(29).getBoolean("history_limited"));
        assertTrue(events("usage_fault").isEmpty());
        assertTrue(events("usage_sample").isEmpty());
        assertTrue(LocalOperationLog.snapshotFor(trace.device).isEmpty());
    }

    @Test public void failedProbeIsCountedOnceAndOnlyVerifiedByANewValidProbe() throws Exception {
        var missed=reply("none",100,2000);
        tick(0,DIRECT,0,0,true,null);
        tick(2100,DIRECT,30,45,true,missed);
        tick(3100,DIRECT,60,85,true,missed);
        tick(4100,DIRECT,75,90,true,missed);
        assertTrue(events("usage_fault").isEmpty());
        // ProbeRunner completes every ~5 s while transport sampling continues each second.
        tick(5100,DIRECT,85,100,true,missed);
        tick(6100,DIRECT,95,110,true,missed);
        tick(7200,DIRECT,110,120,true,reply("invalid",5100,7100));
        tick(8200,DIRECT,140,160,true,null);
        tick(9200,DIRECT,150,170,true,null);
        assertEquals("probe_failures",events("usage_fault").get(0).getString("issue"));
        assertTrue(events("usage_recovered").isEmpty());
        tick(11000,DIRECT,175,195,true,reply("valid",10500,10800));
        assertEquals("probe",events("usage_recovered").get(0).getString("proof"));
    }

    @Test public void interruptedSamplingDoesNotCombineTwoProbeFailuresAcrossAGap() throws Exception {
        var missed=reply("none",100,2000);
        tick(0,DIRECT,0,0,true,null);
        tick(2100,DIRECT,30,45,true,missed);
        tick(3100,DIRECT,60,85,true,missed);
        tick(4100,DIRECT,75,90,true,missed);
        tick(7200,DIRECT,110,120,true,reply("invalid",5100,7100));
        observer.finish(origin+7300,false);
        assertTrue(events("usage_fault").isEmpty());
        assertTrue(events("usage_summary").get(1).getBoolean("gap"));
        assertEquals(2,events("usage_summary").get(1).getInt("probe_bad"));
    }

    @Test public void plannedFailbackAndCleanStopDoNotInventAnOutage() throws Exception {
        tick(0,DIRECT,1,2,true,null);
        var planned=new UsageDiagnostics.Link(0,2,0,"relay","4".repeat(32),"wifi","failback");
        tick(12000,planned,300,340,true,null);
        observer.finish(origin+12500,false);
        assertEquals("failback",events("usage_switch").get(0).getString("switch_reason"));
        assertTrue(events("usage_summary").get(1).getBoolean("mixed_path"));
        assertTrue(events("usage_fault").isEmpty());
        assertTrue(events("usage_recovered").isEmpty());
    }

    @Test public void afterOfflineSameSlotRestorationNeedsAFreshBaselineAndNoFakeSwitch() throws Exception {
        tick(0,DIRECT,10,20,true,null);
        tick(1000,DIRECT,30,50,true,null);
        for(int n=2;n<=11;n++) tick(n*1000L,null,30,50,false,null);
        tick(12000,DIRECT,130,170,true,null);
        assertTrue(events("usage_recovered").isEmpty());
        tick(13000,DIRECT,230,250,true,null);
        assertTrue(events("usage_switch").isEmpty());
        var restored=events("usage_recovered");
        assertEquals(1,restored.size());
        assertEquals("traffic",restored.get(0).getString("proof"));
        assertEquals(100,restored.get(0).getInt("tx_bytes"));
        assertEquals(80,restored.get(0).getInt("rx_bytes"));
        JSONArray window=restored.get(0).getJSONArray("before");
        assertEquals(5,window.length());
        assertEquals(12000,window.getJSONObject(4).getLong("since_ms"));
        assertEquals(1,window.getJSONObject(4).getInt("path_generation"));
        assertTrue(window.getJSONObject(4).getBoolean("ready"));
    }

    @Test public void sparseSendsSeparatedByIdleTimeAreNotAContinuousStall() throws Exception {
        tick(0,DIRECT,10,20,true,null);
        tick(1000,DIRECT,200,300,true,null);
        tick(2000,DIRECT,250,300,true,null);
        for(int n=3;n<=8;n++) tick(n*1000L,DIRECT,250,300,true,null);
        tick(9000,DIRECT,300,300,true,reply("none",6800,8800));
        assertTrue(events("usage_fault").isEmpty());
    }

    @Test public void returningToAnInstalledSlotDoesNotReplayItsOldTimeout() throws Exception {
        tick(0,RELAY,100,150,true,null);
        tick(1000,CELL,150,180,true,null);
        tick(2000,RELAY,170,205,true,null);
        var switches=events("usage_switch");
        assertEquals(2,switches.size());
        assertEquals("network_changed",switches.get(1).getString("switch_reason"));
        assertTrue(events("usage_fault").isEmpty());
    }

    @Test public void preSwitchFailureCannotBecomeTheFirstFailureOfTheNewPath() throws Exception {
        tick(0,DIRECT,10,20,true,null);
        tick(1000,DIRECT,110,220,true,null);
        var planned=new UsageDiagnostics.Link(0,2,0,"relay","4".repeat(32),"wifi","failback");
        tick(2000,planned,130,230,true,null);
        tick(3000,planned,250,280,true,reply("none",900,2900));
        for (int n=4;n<=7;n++) tick(n*1000,planned,250+10*n,280+12*n,true,null);
        tick(8000,planned,420,490,true,reply("none",5900,7900));
        assertTrue(events("usage_fault").isEmpty());
        tick(9000,planned,460,550,true,reply("invalid",8300,8800));
        assertEquals("probe_failures",events("usage_fault").get(0).getString("issue"));
    }

    @Test public void cappedBacklogRetainsIncidentEdgesAndSignalsMissingSamples() throws Exception {
        var entries=new JSONArray();
        long now=System.currentTimeMillis();
        for(int i=0;i<=512;i++) {
            String code=switch(i) {
                case 0 -> "usage_fault";
                case 1 -> "usage_recovered";
                case 512 -> "disconnected";
                default -> "usage_switch";
            };
            JSONObject event=ConnectionDiagnostics.fields("attempt",trace.id,"code",code,
                    "details",ConnectionDiagnostics.fields("event_seq",i+1));
            entries.put(ConnectionDiagnostics.fields("at",now,"device",trace.device,"event",event));
        }
        ReflectionHelpers.callStaticMethod(ConnectionDiagnostics.class,"trim",
                ReflectionHelpers.ClassParameter.from(JSONArray.class,entries));
        assertEquals(512,entries.length());
        assertEquals("usage_fault",entries.getJSONObject(0).getJSONObject("event").getString("code"));
        assertEquals("usage_recovered",entries.getJSONObject(1).getJSONObject("event").getString("code"));
        var end=entries.getJSONObject(511).getJSONObject("event");
        assertEquals("disconnected",end.getString("code"));
        assertTrue(end.getJSONObject("details").getBoolean("history_limited"));
    }

    @Test public void counterResetGapAndOldReplyAreNotPositiveTraffic() throws Exception {
        tick(0,DIRECT,1000,2000,true,null);
        tick(1000,DIRECT,1100,2000,false,null);
        tick(2000,DIRECT,10,10,true,null);
        tick(8000,DIRECT,999,999,true,reply("valid",400,700));
        assertTrue(events("usage_recovered").isEmpty());
        JSONObject reset=events("usage_sample").get(0);
        assertTrue(reset.getBoolean("gap"));
        assertFalse(reset.has("tx_bytes"));
        tick(9000,DIRECT,1050,1100,true,null);
        assertEquals("traffic",events("usage_recovered").get(0).getString("proof"));
    }

    @Test public void disconnectedBacklogIsChunkedBelowTheExistingBodyLimitAndReplayed() throws Exception {
        for (int n=0;n<52;n++) {
            var page=n%2==0?DIRECT:CELL;
            tick(n*1000L,page,1000L*n,2000L*n,true,reply("valid",n*1000L-80,n*1000L-20));
        }
        var before=queue();
        var retry=ReflectionHelpers.<JSONArray>callInstanceMethod(fixture,"upload",
                ReflectionHelpers.ClassParameter.from(String.class,null));
        assertEquals(before.length(),queue().length());
        assertTrue(retry.length()<24);
        int count=0;
        while (queue().length()>0) {
            var batch=ReflectionHelpers.<JSONArray>callInstanceMethod(fixture,"upload",
                    ReflectionHelpers.ClassParameter.from(String.class,"{\"ok\":true}"));
            assertTrue(batch.length()>0);
            assertTrue(new JSONObject().put("events",batch).toString().getBytes(java.nio.charset.StandardCharsets.UTF_8).length<16384);
            for (int i=0;i<batch.length();i++)
                assertEquals(before.getJSONObject(count++).getJSONObject("event").getString("event_id"),
                             batch.getJSONObject(i).getString("event_id"));
        }
        assertEquals(before.length(),count);
    }
}
