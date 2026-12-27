package cn.xiaoduola.gameboost;

import android.content.Context;
import android.os.SystemClock;
import android.view.View;
import android.widget.TextView;
import org.json.JSONObject;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ServiceController;
import org.robolectric.annotation.*;
import org.robolectric.util.ReflectionHelpers;
import org.robolectric.shadow.api.Shadow;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

/** Exercises the real Service tick, UI and teardown; native transport and replies are fixtures. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=35,shadows=WarmupLifecycleTest.NativeTunnel.class)
public final class WarmupLifecycleTest {
    @Implements(value=KcpTunnel.class,isInAndroidSdk=false)
    public static class NativeTunnel {
        static boolean ready, closed, retryAvailable;
        static int retries;
        static int recoveries, renewals;
        static UsageDiagnostics.Link observedLink;
        private UsageDiagnostics.Link active;
        @Implementation protected boolean recordActivePath() {
            if (active==observedLink) return false;
            active=observedLink;
            return true;
        }
        static long up,down;
        @Implementation protected UsageDiagnostics.Frame usageFrame(long now,boolean healthy) {
            if (observedLink==null) return null;
            return new UsageDiagnostics.Frame(now,healthy,observedLink.network(),observedLink,
                    up,down,0,0,0,healthy?20:6000,!healthy);
        }
        static DeviceClient.Route openedRoute;
        @Implementation protected void __constructor__(android.net.VpnService service,DeviceClient.Route route,
                GameSelection games,android.net.ConnectivityManager.NetworkCallback cellular,
                TunnelTasks tasks,KcpTunnel.IngressObserver observer) { openedRoute=route; closed=false; }
        @Implementation protected boolean ready() { return ready; }
        @Implementation protected boolean initialPathReady() { return ready; }
        @Implementation protected boolean retryInitialPath() { retries++; return retryAvailable; }
        @Implementation protected NetworkRecovery.Status networkStatus(long now) {
            return ready ? new NetworkRecovery.Status(NetworkRecovery.Stage.NORMAL, NetworkRecovery.WIFI)
                    : new NetworkRecovery.Status(NetworkRecovery.Stage.WAITING, 0);
        }
        @Implementation protected boolean closed() { return closed; }
        @Implementation protected void close() { closed=true; }
        @Implementation protected long uploadBytes() { return 100; }
        @Implementation protected long downloadBytes() { return 200; }
        @Implementation protected String connectionDescription() { return "加速稳定 · 单通道护航"; }
        @Implementation protected void markConnected(long now) { recoveries++; }
        @Implementation protected void updateRoute(DeviceClient.Route route) { renewals++; }
        @Implementation protected void notifyGameStarted() { }
    }
    private Context context;
    private ServiceController<TunnelService> controller;
    private TunnelService service;
    private ProbeRunner probes;
    private boolean probesPaused;

    @Before public void setup() throws Exception {
        context=RuntimeEnvironment.getApplication();
        ReflectionHelpers.setStaticField(TunnelService.class,"instance",null);
        ReflectionHelpers.setStaticField(TunnelService.class,"snapshot",
                new TunnelService.Snapshot(TunnelService.Phase.CONNECTING,"建立中","coc",81));
        ReflectionHelpers.setStaticField(AccountClient.class,"cached",new JSONObject());
        android.content.pm.PackageInfo info=new android.content.pm.PackageInfo();
        info.packageName=GameCatalog.ALL[0].packageName;
        info.applicationInfo=new android.content.pm.ApplicationInfo();
        info.applicationInfo.packageName=info.packageName; info.applicationInfo.enabled=true;
        shadowOf(context.getPackageManager()).installPackage(info);
        StartupSettings.preferences(context).edit().putBoolean("overlay_permission_asked",true)
                .putBoolean("auto_launch_game",false).commit();
        NativeTunnel.ready=false; NativeTunnel.closed=false; NativeTunnel.retryAvailable=false;
        NativeTunnel.recoveries=NativeTunnel.renewals=NativeTunnel.retries=0;
        NativeTunnel.openedRoute=null;
        NativeTunnel.observedLink=null;
        controller=Robolectric.buildService(TunnelService.class).create(); service=controller.get();
        probes=ReflectionHelpers.getField(service,"probes");
        ReflectionHelpers.setField(service,"game",GameCatalog.ALL[0]);
        ReflectionHelpers.setField(service,"games",new GameSelection(GameCatalog.ALL[0],java.util.Collections.emptyList()));
        ReflectionHelpers.setField(service,"started",true);
        ReflectionHelpers.setField(service,"nextLeaseAt",Long.MAX_VALUE);
        ReflectionHelpers.setField(service,"nextNoticeAt",Long.MAX_VALUE);
        ReflectionHelpers.setField(service,"route",route());
        ReflectionHelpers.setField(service,"kcp",Shadow.newInstanceOf(KcpTunnel.class));
    }
    static DeviceClient.Route route() throws Exception {
        return new DeviceClient.Route(new JSONObject().put("transport","kcp").put("name","预热测试")
                .put("endpoint","8.8.8.8:30000").put("address","10.78.0.2/32").put("dns","1.1.1.1")
                .put("game_package",GameCatalog.ALL[0].packageName).put("expires_at",System.currentTimeMillis()/1000.0+300)
                .put("kcp",new JSONObject().put("lease_id","1".repeat(32)).put("key","a".repeat(64)).put("mtu",1280)),GameCatalog.ALL[0]);
    }
    private void tick() {
        ReflectionHelpers.callInstanceMethod(service,"tick");
        if (!probesPaused && TunnelService.status().phase==TunnelService.Phase.WARMING_UP) {
            try {
                // Drain the first real cycle, then replace only future reply timing.
                ReflectionHelpers.<java.util.concurrent.ScheduledExecutorService>getField(probes,"executor")
                        .submit(() -> {}).get(2,java.util.concurrent.TimeUnit.SECONDS);
                ReflectionHelpers.<java.util.concurrent.ScheduledFuture<?>>getField(probes,"nextTask").cancel(false);
                probesPaused=true;
            } catch (Exception error) { throw new AssertionError(error); }
        }
    }
    private void advance(long ms) { org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofMillis(ms)); }
    private void replies(boolean exit) {
        TunnelWarmup gate=ReflectionHelpers.getField(probes,"warmup");
        long now=SystemClock.elapsedRealtime();
        gate.sample(now-1000,100); gate.sample(now-500,110); gate.sample(now,105);
        ReflectionHelpers.setField(probes,"exit",exit?"203.0.113.24":"检测中");
        ReflectionHelpers.setStaticField(ProbeRunner.class,"snapshot",new ProbeRunner.Snapshot(
                new ProbeStats.Result("105","8","0.0","采样中"),exit?"203.0.113.24":"检测中"));
    }
    private void stop() throws Exception {
        TunnelService.disconnect(context);
        long deadline=System.nanoTime()+java.util.concurrent.TimeUnit.SECONDS.toNanos(3);
        while (!ReflectionHelpers.<Boolean>getField(service,"localClosed") && System.nanoTime()<deadline) {
            shadowOf(android.os.Looper.getMainLooper()).idle(); Thread.sleep(5);
        }
        assertTrue(ReflectionHelpers.<Boolean>getField(service,"localClosed"));
    }
    @After public void cleanup() throws Exception {
        if (!ReflectionHelpers.<Boolean>getField(service,"localClosed")) stop();
        controller.destroy();
        ReflectionHelpers.setStaticField(TunnelService.class,"snapshot",new TunnelService.Snapshot(TunnelService.Phase.IDLE,"idle",null,81));
    }
    @Test public void firstReadyWarmsBeforeUiExposesGameThenPublishesMetrics() throws Exception {
        tick(); assertEquals(TunnelService.Phase.CONNECTING,TunnelService.status().phase);
        NativeTunnel.ready=true; tick();
        assertEquals(TunnelService.Phase.WARMING_UP,TunnelService.status().phase);
        assertTrue(TunnelService.status().active());
        assertFalse(TunnelService.status().connectedTo(GameCatalog.ALL[0]));
        try (var activity=Robolectric.buildActivity(MainActivity.class).setup()) {
            View decor=activity.get().getWindow().getDecorView();
            assertEquals("连接中...",((TextView)decor.findViewWithTag("game_action")).getText().toString());
            assertTrue(((TextView)decor.findViewWithTag("home_status")).getText().toString().contains("检测出口"));
            ReflectionHelpers.callInstanceMethod(activity.get(),"openGame");
            assertNull(shadowOf(activity.get()).getNextStartedActivity());
            TunnelService.gameOpened("coc",81);
            assertFalse(ReflectionHelpers.<Boolean>getField(service,"overlayRequested"));
            advance(1500); replies(true);
            assertTrue(ReflectionHelpers.<Boolean>getField(probes,"connected"));
            assertEquals("before tick","105",ProbeRunner.status().metrics.latency);
            tick();
            assertTrue(ReflectionHelpers.<Boolean>getField(probes,"connected"));
            assertEquals("after tick","105",ProbeRunner.status().metrics.latency);
            assertEquals(TunnelService.Phase.CONNECTED,TunnelService.status().phase);
            assertEquals(SystemClock.elapsedRealtime(),(long)ReflectionHelpers.<Long>getField(service,"startedAt"));
            ReflectionHelpers.callInstanceMethod(activity.get(),"updateHomeState");
            assertEquals("打开游戏",((TextView)decor.findViewWithTag("game_action")).getText().toString());
            assertEquals("105 ms",((TextView)decor.findViewWithTag("metric_0")).getText().toString());
            assertTrue(decor.findViewWithTag("metrics_status").getContentDescription().toString().contains("203.0.113.24"));
        }
    }
    @Test public void slowExitReleasesAtFourSecondsAndPreservesBackgroundProbes() {
        NativeTunnel.ready=true; tick(); advance(3999); replies(false); tick();
        assertEquals(TunnelService.Phase.WARMING_UP,TunnelService.status().phase);
        advance(1);
        assertEquals("before tick","检测中",ProbeRunner.status().exit);
        tick();
        assertEquals(TunnelService.Phase.CONNECTED,TunnelService.status().phase);
        assertFalse(ReflectionHelpers.<Boolean>getField(probes,"closed"));
        assertFalse(ReflectionHelpers.<Boolean>getField(probes,"warming"));
        assertEquals("检测中",ProbeRunner.status().exit);
    }
    @Test public void cancelDuringWarmupClosesResourcesAndRejectsLateReadyAndLaunch() throws Exception {
        NativeTunnel.ready=true; tick();
        java.net.DatagramSocket socket=new java.net.DatagramSocket();
        ReflectionHelpers.setField(probes,"activeSocket",socket);
        ProbeRunner before=probes;
        stop();
        assertTrue(socket.isClosed()); assertTrue(NativeTunnel.closed);
        assertTrue(ReflectionHelpers.<Boolean>getField(before,"closed"));
        assertTrue(ReflectionHelpers.<java.util.concurrent.ExecutorService>getField(before,"executor").isShutdown());
        assertTrue(ReflectionHelpers.<java.util.concurrent.ExecutorService>getField(before,"exitExecutor").isShutdown());
        tick(); TunnelService.gameOpened("coc",81);
        assertFalse(TunnelService.status().connectedTo(GameCatalog.ALL[0]));
        assertFalse(ReflectionHelpers.<Boolean>getField(service,"overlayRequested"));
        assertNull(ReflectionHelpers.getField(service,"kcp"));
    }
    @Test public void phoenixRecoveryAndRenewalDoNotRepeatWarmupOrRestartTimer() throws Exception {
        NativeTunnel.ready=true; tick(); advance(1500); replies(true); tick();
        long readyAt=ReflectionHelpers.getField(service,"startedAt");
        NativeTunnel.ready=false; tick();
        assertEquals(TunnelService.Phase.CONNECTED,TunnelService.status().phase);
        assertEquals(NetworkRecovery.Stage.WAITING,TunnelService.status().networkStatus.stage());
        assertFalse(NativeTunnel.closed);
        advance(30000); NativeTunnel.ready=true;
        Class<?> resultClass=Class.forName(TunnelService.class.getName()+"$LeaseResult");
        Object renewed=ReflectionHelpers.callConstructor(resultClass,
                ReflectionHelpers.ClassParameter.from(DeviceClient.Route.class,route()),
                ReflectionHelpers.ClassParameter.from(Exception.class,null));
        ReflectionHelpers.setField(service,"leaseResult",renewed);
        tick();
        assertEquals(TunnelService.Phase.CONNECTED,TunnelService.status().phase);
        assertEquals(1,NativeTunnel.recoveries);
        assertEquals(1,NativeTunnel.renewals);
        assertEquals(readyAt,(long)ReflectionHelpers.<Long>getField(service,"startedAt"));
    }
    @Test public void failureTextNamesOnlyTheObservedWarmupStage(){
        var hints=new java.util.HashSet<String>();
        for(String code:new String[]{"probe_submit_failed","probe_not_ready","probe_no_reply","probe_invalid",
                "probe_unstable","probe_receive_failed","path_unhealthy","tunnel_not_found","probe_socket_error"}){
            String label=TunnelService.warmupHint(code);
            assertFalse(code,label.isEmpty());assertFalse(label.contains("GB-"));
            assertFalse(label.contains("运营商"));assertFalse(label.contains("服务器未收到"));
            assertTrue(label,hints.add(label));
        }
        assertEquals("",TunnelService.warmupHint("unknown-secret"));
        assertEquals("",TunnelService.warmupHint("entry_timeout"));
    }
    @Test public void deadlineWithoutStableRepliesFailsAndClosesInsteadOfHanging() throws Exception {
        NativeTunnel.ready=true; tick(); advance(4000); tick();
        assertEquals(TunnelService.Phase.WARMING_UP,TunnelService.status().phase);
        advance(6000); tick();
        assertEquals(TunnelService.Phase.STOPPING,TunnelService.status().phase);
        assertTrue(ReflectionHelpers.<Boolean>getField(probes,"closed"));
        assertTrue(ReflectionHelpers.<String>getField(service,"failure").contains("预热未通过"));
        stop();
    }
    @Test @Config(shadows={NativeTunnel.class,ConnectionDiagnosticsTest.Http.class})
    public void warmupFailureCopiesTheReportedAttemptOnlyFromSettingsLogs() throws Exception {
        String device="3".repeat(32),attempt="a".repeat(32);
        var queue=context.getSharedPreferences("connection_diagnostics",0);
        var storage=ReflectionHelpers.<java.util.concurrent.ExecutorService>getStaticField(ConnectionDiagnostics.class,"STORAGE");
        queue.edit().clear().commit();
        LocalOperationLog.clear();
        ReflectionHelpers.setStaticField(ConnectionDiagnostics.class,"inFlight",true);
        try {
            ReflectionHelpers.setStaticField(AccountClient.class,"cached",new JSONObject()
                    .put("account",new JSONObject()).put("account_device_id",device));
            var clicked=ConnectionDiagnostics.begin(context,attempt);
            var trace=ConnectionDiagnostics.restore(context,clicked.save());
            trace.bindLease(route().kcpLease);
            ReflectionHelpers.setField(service,"attempt",trace.id);
            ReflectionHelpers.setField(service,"diagnostics",trace);
            probes.setDiagnostics(trace);
            NativeTunnel.ready=true;
            tick();
            assertEquals(TunnelService.Phase.WARMING_UP,TunnelService.status().phase);
            advance(TunnelWarmup.HARD_LIMIT_MS);
            tick();
            assertTrue(ReflectionHelpers.<String>getField(service,"failure").contains("预热未通过"));
            stop();
            storage.submit(()->{}).get(3,java.util.concurrent.TimeUnit.SECONDS);
            var events=new org.json.JSONArray(queue.getString("outbox","[]"));
            JSONObject last=events.getJSONObject(events.length()-1).getJSONObject("event");
            assertEquals("failed",last.getString("code"));
            assertEquals(attempt,last.getString("attempt"));
            assertTrue(last.getJSONObject("details").has("lease_ref"));
            var failures=LocalOperationLog.snapshotFor(device);
            assertEquals(1,failures.size());
            assertEquals(Math.round(last.getDouble("at")*1000),failures.get(0).at);
            try(var page=Robolectric.buildActivity(LogsActivity.class).setup()){
                var decor=page.get().getWindow().getDecorView();
                var clipboard=page.get().getSystemService(android.content.ClipboardManager.class);
                decor.findViewWithTag("copy_diagnostic_"+failures.get(0).id).performClick();
                String copied=clipboard.getPrimaryClip().getItemAt(0).getText().toString();
                assertEquals("GB-4031b6457f3af447cf0e2405",copied);
                assertEquals(ConnectionDiagnostics.diagnosticId(device,last.getString("attempt")),copied);
            }
        } finally {
            ReflectionHelpers.setStaticField(AccountClient.class,"cached",new JSONObject());
            ReflectionHelpers.setStaticField(ConnectionDiagnostics.class,"inFlight",false);
            queue.edit().clear().commit();
            LocalOperationLog.clear();
        }
    }
    @Test public void initialPlatformTimeoutSchedulesOnlyOneNetworkRetry() throws Exception {
        ReflectionHelpers.setField(service,"route",null);
        Class<?> type=Class.forName(TunnelService.class.getName()+"$LeaseResult");
        Object timeout=ReflectionHelpers.callConstructor(type,
                ReflectionHelpers.ClassParameter.from(DeviceClient.Route.class,null),
                ReflectionHelpers.ClassParameter.from(Exception.class,new java.net.SocketTimeoutException()));
        ReflectionHelpers.setField(service,"leaseResult",timeout);
        tick();
        assertEquals(TunnelService.Phase.CONNECTING,TunnelService.status().phase);
        assertEquals(R.string.network_start_checking,TunnelService.status().startupNotice);
        assertTrue(ReflectionHelpers.<Boolean>getField(service,"controlRetried"));

        ReflectionHelpers.setField(service,"leaseResult",timeout);
        tick();
        assertEquals(TunnelService.Phase.STOPPING,TunnelService.status().phase);
        assertTrue(ReflectionHelpers.<String>getField(service,"failure").contains("连接平台超时"));
        stop();
    }

    @Test public void initialPathTimeoutRetriesOnceWithinTheSameTunnel() {
        NativeTunnel.retryAvailable=true;
        Object shared=ReflectionHelpers.getField(service,"kcp");
        tick();
        advance(15000);
        tick();
        assertEquals(1,NativeTunnel.retries);
        assertEquals(R.string.network_start_retry,TunnelService.status().startupNotice);
        assertSame(shared,ReflectionHelpers.getField(service,"kcp"));
        assertEquals(TunnelService.Phase.CONNECTING,TunnelService.status().phase);
        assertFalse(NativeTunnel.closed);

        NativeTunnel.ready=true; tick();
        advance(2500); replies(true); tick();
        assertEquals(TunnelService.Phase.CONNECTED,TunnelService.status().phase);
        assertEquals(0,TunnelService.status().startupNotice);
        assertEquals(NetworkRecovery.WIFI,TunnelService.status().networkStatus.network());
        assertSame(shared,ReflectionHelpers.getField(service,"kcp"));
    }

    @Test @Config(shadows={NativeTunnel.class,ConnectionDiagnosticsTest.Http.class})
    public void entryTimeoutBeforeFirstProbeKeepsRetryWarmupInRoundTwo() throws Exception {
        var queue=context.getSharedPreferences("connection_diagnostics",0);
        var storage=ReflectionHelpers.<java.util.concurrent.ExecutorService>getStaticField(ConnectionDiagnostics.class,"STORAGE");
        queue.edit().clear().commit();
        ReflectionHelpers.setStaticField(ConnectionDiagnostics.class,"inFlight",true);
        try {
            ReflectionHelpers.setStaticField(AccountClient.class,"cached",new JSONObject()
                    .put("account_device_id","3".repeat(32)).put("account",new JSONObject()));
            var trace=ConnectionDiagnostics.begin(context);
            trace.bindLease(route().kcpLease);
            ReflectionHelpers.setField(service,"attempt",trace.id);
            ReflectionHelpers.setField(service,"diagnostics",trace);
            probes.setDiagnostics(trace);
            NativeTunnel.retryAvailable=true;
            tick();
            advance(14999); tick();
            assertEquals(0,NativeTunnel.retries);
            advance(1); tick();
            assertEquals(1,NativeTunnel.retries);
            NativeTunnel.ready=true; tick();
            assertEquals(TunnelService.Phase.WARMING_UP,TunnelService.status().phase);
            advance(2500); replies(true); tick();
            assertEquals(TunnelService.Phase.CONNECTED,TunnelService.status().phase);
            storage.submit(()->{}).get(3,java.util.concurrent.TimeUnit.SECONDS);
            var events=new org.json.JSONArray(queue.getString("outbox","[]"));
            var actual=new java.util.ArrayList<String>();
            String ref=null;
            for (int i=1;i<events.length();i++) {
                var event=events.getJSONObject(i).getJSONObject("event");
                var data=event.getJSONObject("details");
                assertEquals(trace.id,event.getString("attempt"));
                if (ref==null) ref=data.getString("lease_ref");
                assertEquals(ref,data.getString("lease_ref"));
                String code=event.getString("code");
                if ("entry_result".equals(code)) {
                    assertEquals("entry_timeout",data.getString("reason"));
                    assertEquals("retry",data.getString("outcome"));
                }
                if ("warmup_result".equals(code)) assertEquals("ready",data.getString("outcome"));
                if (code.equals("entry_result") || code.startsWith("warmup_") || code.equals("connected"))
                    actual.add(code+data.optInt("round"));
            }
            assertEquals(java.util.List.of("entry_result1","warmup_started2","warmup_result2","connected0"),actual);
        } finally {
            stop();
            storage.submit(()->{}).get(3,java.util.concurrent.TimeUnit.SECONDS);
            ReflectionHelpers.setStaticField(ConnectionDiagnostics.class,"inFlight",false);
            ReflectionHelpers.setStaticField(AccountClient.class,"cached",new JSONObject());
            queue.edit().clear().commit();
        }
    }

    private void usageTick(long ms,boolean healthy,UsageDiagnostics.Link link,long up,long down) throws Exception {
        NativeTunnel.observedLink=link;
        NativeTunnel.up=up;
        NativeTunnel.down=down;
        NativeTunnel.ready=healthy;
        advance(ms);
        tick();
        var sampling=ReflectionHelpers.<java.util.concurrent.atomic.AtomicBoolean>getField(service,"samplingUsage");
        long deadline=System.nanoTime()+java.util.concurrent.TimeUnit.SECONDS.toNanos(5);
        while (sampling.get() && System.nanoTime()<deadline) Thread.sleep(5);
        assertFalse("optional telemetry blocked the service",sampling.get());
    }

    @Test @Config(shadows={NativeTunnel.class,ConnectionDiagnosticsTest.Http.class})
    public void inUseRecoveryDoesNotRestartWarmupOrChangeManualStop() throws Exception {
        exerciseUsage(false);
    }

    @Test @Config(shadows={NativeTunnel.class,ConnectionDiagnosticsTest.Http.class})
    public void failedDirectAndRelayThenClosedTunnelKeepExplicitDrop() throws Exception {
        exerciseUsage(true);
    }

    private void exerciseUsage(boolean drop) throws Exception {
        var queue=context.getSharedPreferences("connection_diagnostics",0);
        var storage=ReflectionHelpers.<java.util.concurrent.ExecutorService>getStaticField(ConnectionDiagnostics.class,"STORAGE");
        queue.edit().clear().commit();
        ReflectionHelpers.setStaticField(ConnectionDiagnostics.class,"inFlight",true);
        var direct=new UsageDiagnostics.Link(0,1,6,"direct","1".repeat(32),"wifi","unknown");
        var relay=new UsageDiagnostics.Link(1,1,13,"relay","4".repeat(32),"cellular","path_timeout");
        try {
            ReflectionHelpers.setStaticField(AccountClient.class,"cached",new JSONObject()
                    .put("account_device_id","3".repeat(32)).put("account",new JSONObject()));
            var trace=ConnectionDiagnostics.begin(context);
            trace.bindLease(route().kcpLease);
            ReflectionHelpers.setField(service,"attempt",trace.id);
            ReflectionHelpers.setField(service,"diagnostics",trace);
            probes.setDiagnostics(trace);
            NativeTunnel.ready=true;
            tick();
            assertNull(ReflectionHelpers.getField(service,"usage"));
            advance(2500); replies(true);
            usageTick(0,true,direct,10,20);
            assertEquals(TunnelService.Phase.CONNECTED,TunnelService.status().phase);
            usageTick(1000,false,direct,25,20);
            usageTick(1000,true,relay,100,120);
            if (drop) {
                for (int n=1;n<=5;n++) usageTick(1000,false,relay,100+10*n,120);
                NativeTunnel.closed=true;
                tick();
            } else {
                usageTick(1000,true,relay,200,250);
                // Re-select two already installed slots between ordinary 1 s samples.
                usageTick(500,true,direct,220,280);
                usageTick(500,true,relay,260,330);
                assertEquals(TunnelService.Phase.CONNECTED,TunnelService.status().phase);
            }
            stop();
            storage.submit(()->{}).get(3,java.util.concurrent.TimeUnit.SECONDS);
            var all=new org.json.JSONArray(queue.getString("outbox","[]"));
            var codes=new java.util.ArrayList<String>();
            for (int i=0;i<all.length();i++) {
                var event=all.getJSONObject(i).getJSONObject("event");
                assertEquals(trace.id,event.getString("attempt"));
                codes.add(event.getString("code"));
            }
            assertEquals(1,java.util.Collections.frequency(codes,"warmup_started"));
            assertEquals(1,java.util.Collections.frequency(codes,"connected"));
            assertEquals(1,java.util.Collections.frequency(codes,"usage_fault"));
            assertEquals(drop?1:3,java.util.Collections.frequency(codes,"usage_switch"));
            assertEquals(drop,codes.contains("usage_unrecovered"));
            assertEquals(!drop,codes.contains("usage_recovered"));
            assertEquals(drop?"dropped":"disconnected",codes.get(codes.size()-1));
            assertEquals(drop?"tunnel_closed":"manual_stop",
                    all.getJSONObject(all.length()-1).getJSONObject("event").getJSONObject("details").getString("reason"));
            assertEquals(1,NativeTunnel.recoveries);
        } finally {
            ReflectionHelpers.setStaticField(ConnectionDiagnostics.class,"inFlight",false);
            ReflectionHelpers.setStaticField(AccountClient.class,"cached",new JSONObject());
            queue.edit().clear().commit();
            LocalOperationLog.clear();
        }
    }

    @Test public void delayedStableRepliesAfterFourSecondsStillOpenTheGate() {
        NativeTunnel.ready=true; tick(); advance(4500); tick();
        assertEquals(TunnelService.Phase.WARMING_UP,TunnelService.status().phase);
        advance(1500); replies(true); tick();
        assertEquals(TunnelService.Phase.CONNECTED,TunnelService.status().phase);
    }
    @Test public void automaticLaunchIsArmedOnlyAtInitialReadinessAndNotOnRecovery() {
        StartupSettings.setAutoLaunchGame(context,true);
        tick(); assertFalse(ReflectionHelpers.<Boolean>getField(service,"autoLaunchPending"));
        NativeTunnel.ready=true; tick();
        assertFalse(ReflectionHelpers.<Boolean>getField(service,"autoLaunchPending"));
        advance(2500); replies(true); tick();
        assertTrue(ReflectionHelpers.<Boolean>getField(service,"autoLaunchPending"));
        Object owner=new Object();
        assertTrue(TunnelService.claimAutomaticGameLaunch(context,GameCatalog.ALL[0],81,owner));
        TunnelService.releaseAutomaticGameLaunch(owner,81,true);
        NativeTunnel.ready=false; tick(); NativeTunnel.ready=true; tick();
        assertFalse(ReflectionHelpers.<Boolean>getField(service,"autoLaunchPending"));
    }
    @Test public void fullLeaseOpensDirectImmediatelyWithoutRelayReceiptsThenPassesWarmup() throws Exception {
        var full=ColdStartFailbackTest.route();
        ReflectionHelpers.setField(service,"route",null);
        Class<?> resultType=Class.forName(TunnelService.class.getName()+"$LeaseResult");
        Object result=ReflectionHelpers.callConstructor(resultType,
                ReflectionHelpers.ClassParameter.from(DeviceClient.Route.class,full),
                ReflectionHelpers.ClassParameter.from(Exception.class,null));
        ReflectionHelpers.setField(service,"leaseResult",result);
        NativeTunnel.ready=true; tick();
        assertSame(full,NativeTunnel.openedRoute);
        assertEquals(3,NativeTunnel.openedRoute.endpoints.size());
        assertEquals("direct",NativeTunnel.openedRoute.endpoints.get(0).kind);
        assertEquals(TunnelService.Phase.WARMING_UP,TunnelService.status().phase);
        assertEquals(0,NativeTunnel.recoveries);
        advance(2500); replies(true); tick();
        assertEquals(TunnelService.Phase.CONNECTED,TunnelService.status().phase);
        assertEquals(1,NativeTunnel.recoveries);
        assertEquals(3,NativeTunnel.openedRoute.endpoints.size());
    }
}
