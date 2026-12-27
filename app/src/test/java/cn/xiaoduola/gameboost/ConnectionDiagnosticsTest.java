package cn.xiaoduola.gameboost;

import android.content.Context;
import android.os.Bundle;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.net.HttpURLConnection;
import java.net.SocketTimeoutException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;
import org.robolectric.util.ReflectionHelpers;
import static org.junit.Assert.*;

/** The real outbox, serialization and account selection with controlled HTTP responses. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=35, instrumentedPackages={"cn.xiaoduola.gameboost"}, shadows=ConnectionDiagnosticsTest.Http.class)
public class ConnectionDiagnosticsTest {
    private static final String DEVICE="3".repeat(32), ATTEMPT="a".repeat(32);
    private static volatile JSONArray sent;
    private static volatile String reply;
    private static volatile boolean business;
    private Context app;
    private ExecutorService storage, network;

    @Implements(value=NetworkPaths.class,isInAndroidSdk=false)
    public static class Http {
        @Implementation protected static HttpURLConnection direct(Context context, URL url) {
            return new HttpURLConnection(url) {
                final ByteArrayOutputStream request=new ByteArrayOutputStream();
                String response;
                @Override public java.io.OutputStream getOutputStream() { return request; }
                @Override public int getResponseCode() throws java.io.IOException {
                    if (url.getPath().endsWith("/capabilities")) response=business?"{\"connection_monitor\":1,\"business_monitor\":1}":"{\"connection_monitor\":1}";
                    else {
                        try { sent=new JSONObject(request.toString(StandardCharsets.UTF_8)).getJSONArray("events"); }
                        catch (org.json.JSONException ex) { throw new java.io.IOException(ex); }
                        if (reply==null) throw new SocketTimeoutException("offline");
                        response=reply;
                    }
                    return 200;
                }
                @Override public java.io.InputStream getInputStream() {
                    return new ByteArrayInputStream(response.getBytes(StandardCharsets.UTF_8));
                }
                @Override public void connect() { }
                @Override public void disconnect() { }
                @Override public boolean usingProxy() { return false; }
            };
        }
    }

    @Implements(android.net.VpnService.Builder.class)
    public static class RefusedVpn {
        static boolean attempted;
        @Implementation protected void verifyApp(String packageName) { }
        @Implementation protected android.os.ParcelFileDescriptor establish() {
            attempted=true;
            return null;
        }
    }

    private void account(String device) throws Exception {
        ReflectionHelpers.setStaticField(AccountClient.class,"cached",new JSONObject()
                .put("account_device_id",device).put("account",new JSONObject().put("access_token","fixture")));
    }

    @Before public void prepare() throws Exception {
        app=RuntimeEnvironment.getApplication();
        business=false;ReflectionHelpers.setStaticField(ConnectionDiagnostics.class,"capabilityUntil",0L);
        LocalOperationLog.clear();
        storage=ReflectionHelpers.getStaticField(ConnectionDiagnostics.class,"STORAGE");
        network=ReflectionHelpers.getStaticField(ConnectionDiagnostics.class,"NETWORK");
        app.getSharedPreferences("connection_diagnostics",0).edit().clear().commit();
        account(DEVICE);
        // Drive retries explicitly on the production executors, independent of the test clock.
        ReflectionHelpers.setStaticField(ConnectionDiagnostics.class,"inFlight",true);
    }

    private void pauseRetries() throws Exception {
        storage.submit(() -> {
            ScheduledFuture<?> task=ReflectionHelpers.getStaticField(ConnectionDiagnostics.class,"flushTask");
            if (task!=null) task.cancel(false);
            ReflectionHelpers.setStaticField(ConnectionDiagnostics.class,"inFlight",true);
        }).get(3,TimeUnit.SECONDS);
    }
    @After public void reset() throws Exception {
        pauseRetries();
        LocalOperationLog.clear();
        ReflectionHelpers.setStaticField(ConnectionDiagnostics.class,"inFlight",false);
        ReflectionHelpers.setStaticField(AccountClient.class,"cached",null);
    }
    private JSONArray outbox() throws Exception {
        storage.submit(() -> {}).get(3,TimeUnit.SECONDS);
        return new JSONArray(app.getSharedPreferences("connection_diagnostics",0).getString("outbox","[]"));
    }
    private JSONArray upload(String result) throws Exception {
        sent=null; reply=result;
        storage.submit(() -> {
            ReflectionHelpers.setStaticField(ConnectionDiagnostics.class,"inFlight",false);
            ReflectionHelpers.callStaticMethod(ConnectionDiagnostics.class,"flush",
                    ReflectionHelpers.ClassParameter.from(Context.class,app));
        }).get(3,TimeUnit.SECONDS);
        network.submit(() -> {}).get(3,TimeUnit.SECONDS);
        pauseRetries();
        return sent;
    }

    @Test public void businessOutboxRequiresExplicitAckAndOldServersStillGetLifecycle() throws Exception {
        var trace=ConnectionDiagnostics.begin(app,ATTEMPT);
        trace.bindLease("1".repeat(32));
        int first=trace.record("game_fault",ConnectionDiagnostics.fields("issue","reset_out"));
        trace.record("game_recovered",ConnectionDiagnostics.fields("fault_seq",first));
        int last=trace.record("game_report",ConnectionDiagnostics.fields());
        trace.record("disconnected",ConnectionDiagnostics.fields("reason","manual_stop"));
        assertEquals(5,outbox().length());
        var errors=LocalOperationLog.errorsFor(DEVICE);
        assertEquals(2,errors.size());
        assertEquals(last,errors.get(0).eventSeq);assertEquals(first,errors.get(1).eventSeq);
        assertEquals(1,LocalOperationLog.snapshotFor(DEVICE).size());
        var old=upload("{\"ok\":true}");
        assertEquals(2,old.length());assertEquals("disconnected",old.getJSONObject(1).getString("code"));
        assertEquals(3,outbox().length());
        business=true;ReflectionHelpers.setStaticField(ConnectionDiagnostics.class,"capabilityUntil",0L);
        var missing=upload("{\"ok\":true}");
        assertEquals(3,missing.length());assertEquals(3,outbox().length());
        ReflectionHelpers.setStaticField(ConnectionDiagnostics.class,"capabilityUntil",0L);
        String accepted=missing.getJSONObject(0).getString("event_id");
        String rejected=missing.getJSONObject(1).getString("event_id");
        String retry=missing.getJSONObject(2).getString("event_id");
        upload(new JSONObject().put("ok",true).put("business_ack",new JSONArray().put(accepted).put(retry))
                .put("business_rejected",new JSONArray().put(rejected)).put("retry_ids",new JSONArray().put(retry)).toString());
        assertEquals(1,outbox().length());assertEquals(retry,outbox().getJSONObject(0).getJSONObject("event").getString("event_id"));
        upload(new JSONObject().put("ok",true).put("business_ack",new JSONArray().put(retry)).toString());
        assertEquals(0,outbox().length());
    }

    @Test public void longFailbackHistoryDoesNotStarveCriticalEvents() throws Exception {
        var trace=ConnectionDiagnostics.begin(app,ATTEMPT);
        trace.bindLease("1".repeat(32));
        for(int i=0;i<176;i++) assertTrue(trace.record("candidate_started",ConnectionDiagnostics.fields("slot",0))>0);
        assertTrue(trace.record("game_fault",ConnectionDiagnostics.fields("issue","no_downlink"))>0);
        assertTrue(trace.record("failback_alert",ConnectionDiagnostics.fields("issue","misses"))>0);
        assertTrue(trace.record("path_active",ConnectionDiagnostics.fields("slot",0))>0);
        assertEquals(2,LocalOperationLog.errorsFor(DEVICE).size());
        assertEquals(180,outbox().length());
    }

    @Test public void blockedLocalLogWriteCannotHoldTheVpnJournalLock() throws Exception {
        LocalOperationLog.initialize(app);
        ExecutorService writer=ReflectionHelpers.getStaticField(LocalOperationLog.class,"disk");
        var worker=writer.submit(Thread::currentThread).get(3,TimeUnit.SECONDS);
        var caller=java.util.concurrent.Executors.newSingleThreadExecutor();
        try {
            synchronized(AccountCache.class) {
                LocalOperationLog.record("原有记录");
                long timeout=System.nanoTime()+TimeUnit.SECONDS.toNanos(3);
                while(worker.getState()!=Thread.State.BLOCKED && System.nanoTime()<timeout)Thread.sleep(2);
                assertEquals(Thread.State.BLOCKED,worker.getState());
                caller.submit(()->LocalOperationLog.incident(System.currentTimeMillis(),DEVICE,
                        "GB-"+"a".repeat(24),99,"game_fault","no_downlink")).get(1,TimeUnit.SECONDS);
                assertEquals(1,LocalOperationLog.errorsFor(DEVICE).size());
                LocalOperationLog.clearFor(DEVICE);
            }
            writer.submit(()->{}).get(3,TimeUnit.SECONDS);
            assertFalse(AccountCache.read(app,"device","logs").has("items"));
        } finally {caller.shutdownNow();}
    }

    @Test public void stalledDiskBoundsPendingWorkAndPreservesIncidentsAndEnd() throws Exception {
        var trace=ConnectionDiagnostics.begin(app,ATTEMPT);
        trace.bindLease("1".repeat(32));
        assertEquals(1,outbox().length());
        CountDownLatch blocked=new CountDownLatch(1), release=new CountDownLatch(1);
        storage.execute(() -> {
            blocked.countDown();
            try { release.await(12,TimeUnit.SECONDS); }
            catch (InterruptedException e) { Thread.currentThread().interrupt(); }
        });
        try {
            assertTrue(blocked.await(3,TimeUnit.SECONDS));
            int fault=trace.record("usage_fault",ConnectionDiagnostics.fields("issue","flow_stall","since_ms",500));
            for (int i=1;i<=620;i++) {
                trace.record("usage_sample",ConnectionDiagnostics.fields("since_ms",i*1000));
                ConnectionDiagnostics.resume(app);
            }
            trace.record("usage_recovered",ConnectionDiagnostics.fields("since_ms",621000,"fault_seq",fault));
            trace.record("dropped",ConnectionDiagnostics.fields("reason","lease_expired"));
            java.util.Collection<?> pending=ReflectionHelpers.getStaticField(ConnectionDiagnostics.class,"PENDING");
            assertEquals(512,pending.size());
            assertEquals(1,new JSONArray(app.getSharedPreferences("connection_diagnostics",0)
                    .getString("outbox","[]")).length());
        } finally { release.countDown(); }
        JSONArray rows=outbox();
        assertEquals(512,rows.length());
        assertEquals("started",rows.getJSONObject(0).getJSONObject("event").getString("code"));
        assertEquals("usage_fault",rows.getJSONObject(1).getJSONObject("event").getString("code"));
        assertEquals("usage_recovered",rows.getJSONObject(510).getJSONObject("event").getString("code"));
        JSONObject last=rows.getJSONObject(511).getJSONObject("event");
        assertEquals("dropped",last.getString("code"));
        assertTrue(last.getJSONObject("details").getBoolean("history_limited"));
        assertEquals(624,last.getJSONObject("details").getInt("event_seq"));
        assertEquals(2,rows.getJSONObject(510).getJSONObject("event").getJSONObject("details").getInt("fault_seq"));
    }

    @Test public void summaryPressureIsScopedToOneAccountAndAttemptBeforeAndAfterUpload() throws Exception {
        var first=ConnectionDiagnostics.begin(app,ATTEMPT);
        String other="4".repeat(32);
        assertEquals(1,outbox().length());
        CountDownLatch entered=new CountDownLatch(1), release=new CountDownLatch(1);
        storage.execute(() -> {
            entered.countDown();
            try { release.await(8,TimeUnit.SECONDS); }
            catch (InterruptedException ex) { Thread.currentThread().interrupt(); }
        });
        try {
            assertTrue(entered.await(2,TimeUnit.SECONDS));
            for (int i=0;i<70;i++)
                first.record("usage_summary",ConnectionDiagnostics.fields("since_ms",i*30000L));
            account(other);
            var second=ConnectionDiagnostics.begin(app,ATTEMPT);
            second.record("usage_summary",ConnectionDiagnostics.fields("since_ms",30000));
            second.record("disconnected",ConnectionDiagnostics.fields("reason","manual_stop"));
            java.util.Collection<?> pending=ReflectionHelpers.getStaticField(ConnectionDiagnostics.class,"PENDING");
            assertEquals(33,pending.size());
        } finally { release.countDown(); }
        assertEquals(34,outbox().length());
        JSONArray sentOther=upload("{\"ok\":true}");
        assertEquals(3,sentOther.length());
        for (int i=0;i<sentOther.length();i++)
            assertFalse(sentOther.getJSONObject(i).getJSONObject("details").has("history_limited"));
        JSONArray remaining=outbox();
        assertEquals(31,remaining.length());
        assertEquals(42,remaining.getJSONObject(1).getJSONObject("event").getJSONObject("details").getInt("event_seq"));
        assertTrue(remaining.getJSONObject(30).getJSONObject("event").getJSONObject("details").getBoolean("history_limited"));
        account(DEVICE);
        assertEquals(24,upload("{\"ok\":true}").length());
        assertEquals(7,upload("{\"ok\":true}").length());
        assertEquals(0,outbox().length());
    }

    @Test public void persistedOverflowMarksOnlyTheOwnerWhoLostEvidence() throws Exception {
        var first=ConnectionDiagnostics.begin(app,ATTEMPT);
        for(int i=1;i<=510;i++)
            first.record("usage_sample",ConnectionDiagnostics.fields("since_ms",i*1000));
        first.record("disconnected",ConnectionDiagnostics.fields("reason","manual_stop"));
        JSONArray full=outbox();
        assertEquals(512,full.length());
        JSONObject stopped=full.getJSONObject(511).getJSONObject("event");
        assertFalse(stopped.getJSONObject("details").has("history_limited"));
        account("4".repeat(32));
        ConnectionDiagnostics.begin(app,ATTEMPT);
        JSONArray after=outbox();
        assertEquals(512,after.length());
        assertEquals(3,after.getJSONObject(1).getJSONObject("event").getJSONObject("details").getInt("event_seq"));
        JSONObject retained=after.getJSONObject(510).getJSONObject("event");
        assertEquals(stopped.getString("event_id"),retained.getString("event_id"));
        assertTrue(retained.getJSONObject("details").optBoolean("history_limited"));
        JSONArray other=upload("{\"ok\":true}");
        assertEquals(1,other.length());
        assertFalse(other.getJSONObject(0).getJSONObject("details").has("history_limited"));
        assertEquals(511,outbox().length());
    }

    @Test public void specificLocalFailuresKeepDistinctSafeMessages() throws Exception {
        for (String[] pair : new String[][]{{"lease_expired","到期"},{"lease_revoked","撤销"},
                {"tunnel_closed","通道关闭"},{"lease_error","响应"},{"lease_unavailable","租约"}}) {
            var trace=ConnectionDiagnostics.begin(app);
            trace.record("dropped",ConnectionDiagnostics.fields("reason",pair[0]));
            var entry=LocalOperationLog.snapshotFor(DEVICE).get(0);
            assertEquals(trace.diagnosticId(),entry.diagnostic);
            assertTrue(pair[0],entry.message.contains(pair[1]));
        }
    }

    @Test public void publicNumberIsDeviceScopedAndChangesOnNewAttempt() throws Exception {
        ConnectionDiagnostics.Trace trace=ConnectionDiagnostics.begin(app,ATTEMPT);
        assertEquals("GB-4031b6457f3af447cf0e2405",trace.diagnosticId());
        String code=trace.diagnosticId();
        assertFalse(code.contains(DEVICE));
        assertFalse(code.contains(ATTEMPT));
        account("4".repeat(32));
        assertEquals("",trace.diagnosticId());
        assertNotEquals(code,ConnectionDiagnostics.begin(app,ATTEMPT).diagnosticId());
        account(DEVICE);
        ConnectionDiagnostics.Trace fresh=ConnectionDiagnostics.begin(app);
        assertNotEquals(ATTEMPT,fresh.id);
        assertNotEquals(code,fresh.diagnosticId());
        assertEquals("",ConnectionDiagnostics.diagnosticId("",ATTEMPT));
    }

    @Test public void foregroundDispatchRefusalEndsBeforeAnyLeaseRequest() throws Exception {
        var original=TunnelService.status();
        Context refusing=new android.content.ContextWrapper(app) {
            @Override public android.content.ComponentName startForegroundService(android.content.Intent intent) {
                throw new IllegalStateException("fixture refusal");
            }
        };
        try {
            ReflectionHelpers.setStaticField(TunnelService.class,"snapshot",
                    new TunnelService.Snapshot(TunnelService.Phase.IDLE,"",null,0));
            TunnelService.connect(refusing,new GameSelection(GameCatalog.ALL[0],java.util.List.of()),
                    ConnectionDiagnostics.begin(app,ATTEMPT));
            assertEquals(TunnelService.Phase.FAILED,TunnelService.status().phase);
            var rows=outbox();
            assertEquals(3,rows.length());
            assertEquals("vpn_requested",rows.getJSONObject(1).getJSONObject("event").getString("code"));
            var failure=rows.getJSONObject(2).getJSONObject("event");
            assertEquals("failed",failure.getString("code"));
            assertEquals("vpn_start_failed",failure.getJSONObject("details").getString("reason"));
            assertEquals("dispatch",failure.getJSONObject("details").getString("stage"));
            assertFalse(rows.toString().contains("fixture refusal"));
        } finally {
            ReflectionHelpers.setStaticField(TunnelService.class,"snapshot",original);
        }
    }

    @Test @Config(shadows={Http.class,RefusedVpn.class})
    public void serviceRecordsLeaseBeforeRejectedTunAndNeverClaimsHandshake() throws Exception {
        var original=TunnelService.status();
        var game=GameCatalog.ALL[0];
        var info=new android.content.pm.PackageInfo();
        info.packageName=game.packageName;
        info.applicationInfo=new android.content.pm.ApplicationInfo();
        info.applicationInfo.enabled=true;
        info.applicationInfo.packageName=game.packageName;
        org.robolectric.Shadows.shadowOf(app.getPackageManager()).installPackage(info);
        ReflectionHelpers.setStaticField(TunnelService.class,"snapshot",
                new TunnelService.Snapshot(TunnelService.Phase.CONNECTING,"",game.id,51));
        RefusedVpn.attempted=false;
        var controller=org.robolectric.Robolectric.buildService(TunnelService.class).create();
        var service=controller.get();
        try {
            var trace=ConnectionDiagnostics.begin(app,ATTEMPT);
            ReflectionHelpers.setField(service,"diagnostics",trace);
            ReflectionHelpers.setField(service,"attempt",trace.id);
            ReflectionHelpers.setField(service,"game",game);
            ReflectionHelpers.setField(service,"games",new GameSelection(game,java.util.List.of()));
            ReflectionHelpers.setField(service,"nextLeaseAt",Long.MAX_VALUE);
            ReflectionHelpers.setField(service,"nextNoticeAt",Long.MAX_VALUE);
            Class<?> result=Class.forName(TunnelService.class.getName()+"$LeaseResult");
            ReflectionHelpers.setField(service,"leaseResult",ReflectionHelpers.callConstructor(result,
                    ReflectionHelpers.ClassParameter.from(DeviceClient.Route.class,WarmupLifecycleTest.route()),
                    ReflectionHelpers.ClassParameter.from(Exception.class,null)));
            ReflectionHelpers.callInstanceMethod(service,"tick");
            assertTrue(RefusedVpn.attempted);
            var rows=outbox();
            assertEquals(3,rows.length());
            var lease=rows.getJSONObject(1).getJSONObject("event");
            assertEquals("lease_acquired",lease.getString("code"));
            var failed=rows.getJSONObject(2).getJSONObject("event");
            assertEquals("failed",failed.getString("code"));
            var details=failed.getJSONObject("details");
            assertEquals(lease.getJSONObject("details").getString("lease_ref"),details.getString("lease_ref"));
            assertEquals("vpn_start_failed",details.getString("reason"));
            assertEquals("tun",details.getString("stage"));
            assertFalse(rows.toString().contains("handshake"));
            assertFalse(rows.toString().contains("vpn_established"));
            var separate=ConnectionDiagnostics.begin(app);
            assertEquals("lease_unavailable",separate.startupFailure());
            separate.bindLease("2".repeat(32));
            separate.interfaceEstablished();
            assertEquals("tunnel_start_failed",separate.startupFailure());
        } finally {
            long until=System.nanoTime()+TimeUnit.SECONDS.toNanos(3);
            while (ReflectionHelpers.<Boolean>getField(service,"stopping")
                    && !ReflectionHelpers.<Boolean>getField(service,"localClosed") && System.nanoTime()<until) {
                org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
                Thread.sleep(5);
            }
            controller.destroy();
            ReflectionHelpers.setStaticField(TunnelService.class,"snapshot",original);
        }
    }

    @Test public void leaseAndSequenceSurviveTransferAndSwitchWithoutLeakingLease() throws Exception {
        ConnectionDiagnostics.Trace first=ConnectionDiagnostics.begin(app,ATTEMPT);
        first.record("vpn_allowed",ConnectionDiagnostics.fields());
        ConnectionDiagnostics.Trace service=ConnectionDiagnostics.restore(app,first.save());
        assertEquals(first.diagnosticId(),service.diagnosticId());
        service.bindLease("2".repeat(32));
        service.record("path_active",ConnectionDiagnostics.fields("slot",1,"path_generation",1,"path","direct"));
        service.bindLease("2".repeat(32));
        service.record("path_active",ConnectionDiagnostics.fields("slot",1,"path_generation",2,"path","relay"));
        service.record("dropped",ConnectionDiagnostics.fields("reason","tunnel_closed"));
        JSONArray events=upload("{\"ok\":true}");
        assertEquals(5,events.length());
        assertFalse(events.toString().contains("2".repeat(32)));
        for (int i=0;i<events.length();i++) {
            JSONObject event=events.getJSONObject(i), details=event.getJSONObject("details");
            assertEquals(ATTEMPT,event.getString("attempt"));
            assertEquals(i+1,details.getInt("event_seq"));
            if (i>=2) assertEquals("0d6ba19b62531ccb",details.getString("lease_ref"));
            else assertFalse(details.has("lease_ref"));
        }
        assertEquals(0,outbox().length());
        Bundle legacy=first.save(); legacy.remove("event_seq");
        assertEquals(first.id,ConnectionDiagnostics.restore(app,legacy).id);
    }

    @Test public void observationUsesInstalledSlotEvenWhenNextCandidateIsAlreadyDirect() throws Exception {
        var direct=new DeviceClient.Endpoint("192.0.2.1",31000,"direct","fixture");
        var relay=new DeviceClient.Endpoint("192.0.2.2",32000,"relay","fixture","5".repeat(32),"");
        var policy=new KcpTunnel.Phoenix(java.util.List.of(direct,relay));
        policy.directEndpoint=direct.address();
        assertEquals(direct,policy.begin(1,0));
        // No native client or traffic: feed the metadata observer an installed path.
        var tunnel=org.robolectric.shadow.api.Shadow.newInstanceOf(KcpTunnel.class);
        Class<?> pathType=Class.forName(KcpTunnel.class.getName()+"$Path");
        Object slot=ReflectionHelpers.callConstructor(pathType);
        Object paths=java.lang.reflect.Array.newInstance(pathType,2);
        java.lang.reflect.Array.set(paths,1,slot);
        ReflectionHelpers.setField(tunnel,"phoenix",policy);
        ReflectionHelpers.setField(tunnel,"path",paths);
        ReflectionHelpers.setField(slot,"installed",org.robolectric.shadows.ShadowNetwork.newInstance(222));
        ReflectionHelpers.setField(slot,"endpoint",relay);
        ReflectionHelpers.setField(slot,"address",relay.address());
        ReflectionHelpers.setField(slot,"generation",2);
        JSONObject data=new JSONObject();
        ReflectionHelpers.callInstanceMethod(tunnel,"describeInstalled",
                ReflectionHelpers.ClassParameter.from(int.class,1),ReflectionHelpers.ClassParameter.from(JSONObject.class,data));
        assertEquals("relay",data.getString("path"));
        assertEquals(relay.nodeId,data.getString("endpoint_id"));
        assertEquals(1,data.getInt("slot"));
        assertEquals(2,data.getInt("path_generation"));
        assertFalse(data.toString().contains(relay.host));
        ReflectionHelpers.setField(slot,"installed",null);
        JSONObject gone=new JSONObject();
        ReflectionHelpers.callInstanceMethod(tunnel,"describeInstalled",
                ReflectionHelpers.ClassParameter.from(int.class,1),ReflectionHelpers.ClassParameter.from(JSONObject.class,gone));
        assertEquals(0,gone.length());
    }

    @Test public void handshakeDeadlineAndEstablishedPathTimeoutKeepDifferentIdentities() throws Exception {
        Exception deadline=new Exception("context deadline exceeded");
        assertEquals("handshake_timeout",KcpTunnel.pathFailure("install",deadline));
        assertEquals("handshake_failed",KcpTunnel.pathFailure("resolve",deadline));
        assertEquals("handshake_failed",KcpTunnel.pathFailure("install",new Exception("context canceled")));
        var endpoint=new DeviceClient.Endpoint("192.0.2.1",31000,"direct","fixture");
        var network=org.robolectric.shadows.ShadowNetwork.newInstance(222);
        var trace=ConnectionDiagnostics.begin(app,ATTEMPT);
        trace.bindLease("1".repeat(32));
        var tunnel=org.robolectric.shadow.api.Shadow.newInstanceOf(KcpTunnel.class);
        ReflectionHelpers.setField(tunnel,"diagnostics",trace);
        ReflectionHelpers.setField(tunnel,"phoenix",new KcpTunnel.Phoenix(java.util.List.of(endpoint)));
        Class<?> pathType=Class.forName(KcpTunnel.class.getName()+"$Path");
        Object slot=ReflectionHelpers.callConstructor(pathType);
        Object paths=java.lang.reflect.Array.newInstance(pathType,2);
        java.lang.reflect.Array.set(paths,1,slot);
        ReflectionHelpers.setField(tunnel,"path",paths);
        ReflectionHelpers.setField(tunnel,"diagnosticRound",1);
        int first=observe(tunnel,endpoint,network,"handshake_started",0,null);
        observe(tunnel,endpoint,network,KcpTunnel.pathFailure("install",deadline),first,"install");
        int second=observe(tunnel,endpoint,network,"handshake_started",0,null);
        assertNotEquals(first,second);
        ReflectionHelpers.setField(slot,"installed",network);
        ReflectionHelpers.setField(slot,"endpoint",endpoint);
        ReflectionHelpers.setField(slot,"startSequence",second);
        ReflectionHelpers.setField(slot,"startRound",1);
        ReflectionHelpers.setField(slot,"generation",1);
        ReflectionHelpers.callInstanceMethod(tunnel,"diagnosticInstalled",
                ReflectionHelpers.ClassParameter.from(String.class,"path_installed"),
                ReflectionHelpers.ClassParameter.from(int.class,1),ReflectionHelpers.ClassParameter.from(long.class,45L));
        // The first readiness poll can miss a slot that has already completed SetPath.
        for (int i=0;i<2;i++) ReflectionHelpers.callInstanceMethod(tunnel,"observePathTimeout",
                ReflectionHelpers.ClassParameter.from(int.class,1));
        ReflectionHelpers.setField(tunnel,"diagnosticRound",0);
        ReflectionHelpers.setField(slot,"timeoutObserved",false);
        ReflectionHelpers.callInstanceMethod(tunnel,"observePathTimeout",ReflectionHelpers.ClassParameter.from(int.class,1));
        var rows=outbox();
        assertEquals(7,rows.length());
        for (int i=1;i<rows.length();i++) {
            var event=rows.getJSONObject(i).getJSONObject("event");
            var data=event.getJSONObject("details");
            assertEquals(i<3?first:second,data.getInt("path_seq"));
            assertEquals(1,data.getInt("slot"));
            assertEquals(i<6,data.has("round"));
            if (i==2) assertEquals("handshake_timeout",event.getString("code"));
            if (i>=5) assertEquals("path_timeout",event.getString("code"));
        }
        assertFalse(rows.toString().contains("deadline exceeded"));
        assertFalse(rows.toString().contains(endpoint.host));
    }

    private int observe(KcpTunnel tunnel, DeviceClient.Endpoint endpoint, android.net.Network network,
                        String code,int sequence,String stage) {
        return ReflectionHelpers.callInstanceMethod(tunnel,"diagnosticPath",
                ReflectionHelpers.ClassParameter.from(String.class,code),ReflectionHelpers.ClassParameter.from(int.class,1),
                ReflectionHelpers.ClassParameter.from(DeviceClient.Endpoint.class,endpoint),
                ReflectionHelpers.ClassParameter.from(android.net.Network.class,network),
                ReflectionHelpers.ClassParameter.from(int.class,1),ReflectionHelpers.ClassParameter.from(int.class,sequence),
                ReflectionHelpers.ClassParameter.from(String.class,stage));
    }

    @Test public void lateFailureUsesOriginalOwnerAndClearingHistoryPreservesPendingUpload() throws Exception {
        ConnectionDiagnostics.Trace trace=ConnectionDiagnostics.begin(app,ATTEMPT);
        String code=trace.diagnosticId();
        String other="4".repeat(32);
        account(other);
        trace.record("failed",ConnectionDiagnostics.fields("reason","probe_timeout"));
        assertTrue(LocalOperationLog.snapshotFor(other).isEmpty());
        account(DEVICE);
        var row=LocalOperationLog.snapshotFor(DEVICE).get(0);
        assertEquals(code,row.diagnostic);
        assertEquals("通道探测超时",row.message);
        assertEquals(row.at,Math.round(outbox().getJSONObject(1).getJSONObject("event").getDouble("at")*1000));
        LocalOperationLog.clearFor(DEVICE);
        assertEquals(2,outbox().length());
        assertEquals(ATTEMPT,upload("{\"ok\":true}").getJSONObject(1).getString("attempt"));
        assertEquals(0,outbox().length());
        ConnectionDiagnostics.Trace normal=ConnectionDiagnostics.begin(app);
        normal.record("connected",ConnectionDiagnostics.fields());
        normal.record("disconnected",ConnectionDiagnostics.fields());
        ConnectionDiagnostics.begin(app).record("cancelled",ConnectionDiagnostics.fields());
        assertTrue(LocalOperationLog.snapshotFor(DEVICE).isEmpty());
    }

    @Test public void rapidDualSlotFailuresLeaveRoomForBothRoundsAndOfflineProbeEvidence() throws Exception {
        var trace=ConnectionDiagnostics.begin(app,ATTEMPT);
        trace.bindLease("1".repeat(32));
        for (int round=1;round<=2;round++) {
            for (int i=0;i<50;i++) {
                int seq=trace.record("handshake_started",ConnectionDiagnostics.fields(
                        "round",round,"slot",i%2,"path","direct"));
                assertTrue(seq>0);
                trace.record("handshake_failed",ConnectionDiagnostics.fields(
                        "round",round,"slot",i%2,"path_seq",seq,"stage","resolve"));
            }
            if (round==1) trace.record("entry_result",ConnectionDiagnostics.fields(
                    "round",1,"outcome","retry","reason","entry_timeout"));
        }
        trace.record("probe_sent",ConnectionDiagnostics.fields("round",2,"sequence",1,"probe_tag","f".repeat(16)));
        trace.record("probe_sample",ConnectionDiagnostics.fields("round",2,"sequence",1,"probe_tag","f".repeat(16),"validation","valid"));
        trace.record("warmup_result",ConnectionDiagnostics.fields("round",2,"outcome","failed","received",1));
        var rows=outbox();
        assertEquals(205,rows.length());
        assertEquals("started",rows.getJSONObject(0).getJSONObject("event").getString("code"));
        assertEquals("entry_result",rows.getJSONObject(101).getJSONObject("event").getString("code"));
        assertEquals("probe_sample",rows.getJSONObject(203).getJSONObject("event").getString("code"));
        assertFalse(rows.toString().contains("evidence_limited"));
        int limit=ReflectionHelpers.getStaticField(ConnectionDiagnostics.class,"STARTUP_EVENTS");
        ReflectionHelpers.setField(trace,"startupEvents",limit);
        assertEquals(0,trace.record("handshake_started",ConnectionDiagnostics.fields("round",2)));
        trace.record("failed",ConnectionDiagnostics.fields("reason","probe_unstable"));
        var last=outbox().getJSONObject(205).getJSONObject("event");
        assertEquals("failed",last.getString("code"));
        assertTrue(last.getJSONObject("details").getBoolean("evidence_limited"));
    }

    @Test public void offlineRetriesPreserveOldIdsAcrossReconnectAndOnlyForOriginalDevice() throws Exception {
        ConnectionDiagnostics.Trace first=ConnectionDiagnostics.begin(app,ATTEMPT);
        first.record("failed",ConnectionDiagnostics.fields("reason","entry_timeout"));
        JSONArray initial=upload(null);
        assertEquals(2,outbox().length());
        String pending=initial.getJSONObject(1).getString("event_id");
        account("4".repeat(32));
        assertNull(upload("{\"ok\":true}"));
        assertEquals(2,outbox().length());
        account(DEVICE);
        ConnectionDiagnostics.Trace next=ConnectionDiagnostics.begin(app);
        JSONArray retried=upload(new JSONObject().put("ok",true)
                .put("retry_ids",new JSONArray().put(pending)).toString());
        assertEquals(initial.getJSONObject(1).toString(),retried.getJSONObject(1).toString());
        assertEquals(next.id,retried.getJSONObject(2).getString("attempt"));
        assertEquals(1,outbox().length());
        JSONArray last=upload("{\"ok\":true}");
        assertEquals(1,last.length());
        assertEquals(ATTEMPT,last.getJSONObject(0).getString("attempt"));
        assertEquals(pending,last.getJSONObject(0).getString("event_id"));
        assertEquals(0,outbox().length());
    }
}
