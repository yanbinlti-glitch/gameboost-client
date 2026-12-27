package cn.xiaoduola.gameboost;

import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.net.VpnService;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;
import org.robolectric.util.ReflectionHelpers;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, shadows = TunnelConfigTest.ShadowVpnBuilder.class)
public final class TunnelConfigTest {
    @Test public void phoenixDoesNotReopenFusedEndpointFromOlderSnapshot() {
        DeviceClient.Endpoint old=new DeviceClient.Endpoint("8.8.8.8",51823,"direct","旧入口");
        DeviceClient.Endpoint next=new DeviceClient.Endpoint("1.1.1.1",51823,"relay","备用入口");
        KcpTunnel.Phoenix phoenix=new KcpTunnel.Phoenix(List.of(old));
        assertEquals(old,phoenix.begin(0,100));
        phoenix.update(List.of());
        assertTrue(phoenix.description(0,new long[]{0,-1},2100,false).contains("隧道已连接"));
        assertNull(phoenix.advance(0,2200,new long[]{2000,-1}));
        assertNull(phoenix.begin(0,2300));
        phoenix.update(List.of(next));
        assertEquals(next,phoenix.begin(0,2500));
    }
    private static DeviceClient.Endpoint entry(String host,String kind) {
        return new DeviceClient.Endpoint(host,30000,kind,host);
    }
    private static KcpTunnel.Phoenix established(List<DeviceClient.Endpoint> pool) {
        var state=new KcpTunnel.Phoenix(pool); state.everReady=true; state.connected(0);
        for (var slot:state.slots) slot.authenticated=true;
        return state;
    }
    @Test public void fullPoolStartsDirectWithoutWaitingForLoadReceipts() throws Exception {
        var route=new DeviceClient.Route(lease(GameCatalog.ALL[0]).put("wait_for_load",true)
                .put("endpoints",new JSONArray()
                        .put(new JSONObject().put("ipv4","8.8.8.8").put("port",30000).put("kind","relay"))
                        .put(new JSONObject().put("ipv4","9.9.9.9").put("port",30001).put("kind","relay"))
                        .put(new JSONObject().put("ipv4","1.1.1.1").put("port",30002).put("kind","direct"))),GameCatalog.ALL[0]);
        assertEquals(List.of("direct","relay","relay"),route.endpoints.stream().map(item -> item.kind).toList());
        var state=new KcpTunnel.Phoenix(route.endpoints);
        assertSame(route.endpoints.get(0),state.begin(0,4432));
        assertFalse(state.timedOut(0,8931,-1)); assertTrue(state.timedOut(0,8932,-1));
        assertSame(route.endpoints.get(1),state.advance(0,8932,new long[]{-1,-1}));
        assertEquals(3,route.endpoints.size());
    }

    @Test public void candidatesAndMaintenanceAreParsedWithoutChangingTunnelIdentity() throws Exception {
        GameCatalog.Game game=GameCatalog.ALL[0];
        JSONObject response=lease(game);
        DeviceClient.Route legacy=new DeviceClient.Route(response,game);
        assertEquals(1,legacy.endpoints.size());
        assertEquals(legacy.host(),legacy.endpoints.get(0).host);
        assertEquals(legacy.port,legacy.endpoints.get(0).port);
        assertFalse(legacy.maintenanceWarning);
        response.put("endpoints",new JSONArray());
        assertEquals(1,new DeviceClient.Route(response,game).endpoints.size());
        response.put("endpoint","new-primary.example.com:30000")
                .put("maintenance_warning",true).put("maintenance_message","请打完本局后换节点")
                .put("endpoints",new JSONArray()
                        .put(new JSONObject().put("ipv4","8.8.8.8").put("port",30000).put("kind","relay"))
                        .put(new JSONObject().put("host","Backup.example.com").put("port",30001).put("kind","relay"))
                        .put(new JSONObject().put("ipv4","1.1.1.1").put("port",30002).put("kind","direct")));
        DeviceClient.Route next=new DeviceClient.Route(response,game);
        assertEquals(List.of("1.1.1.1","8.8.8.8","backup.example.com"),
                next.endpoints.stream().map(e -> e.host).toList());
        assertEquals("direct",next.endpoints.get(0).kind);
        assertEquals(30001,next.endpoints.get(2).port);
        assertTrue(next.maintenanceWarning);
        assertEquals("请打完本局后换节点",next.maintenanceMessage);
        assertTrue(legacy.sameTunnel(next));
        response.getJSONObject("kcp").put("key","b".repeat(64));
        assertFalse(legacy.sameTunnel(new DeviceClient.Route(response,game)));
    }

    @Test public void malformedCandidatesFailClosedAndFreshMaintenanceMoveCannotRenew() throws Exception {
        GameCatalog.Game game=GameCatalog.ALL[0];
        for (JSONObject endpoint : new JSONObject[]{
                new JSONObject().put("host","https://bad/path").put("port",123).put("kind","relay"),
                new JSONObject().put("ipv4","8.8.8.8").put("port",65536).put("kind","direct"),
                new JSONObject().put("ipv4","8.8.8.8").put("port",123).put("kind","other")}) {
            assertThrows(IllegalStateException.class, () -> new DeviceClient.Route(
                    lease(game).put("endpoints",new JSONArray().put(endpoint)),game));
        }
        JSONObject move=DeviceClient.connectionOptions(false,true);
        assertTrue(move.getBoolean("switch_landing"));
        assertFalse(move.has("renew"));
        assertTrue(DeviceClient.connectionOptions(true,false).getBoolean("renew"));
        assertThrows(IllegalArgumentException.class, () -> DeviceClient.connectionOptions(true,true));
    }

    @Test public void phoenixTriesDirectFor4500ThenEachRelayWithoutDiscardingThePool() {
        var primary=entry("primary.example.com","relay");
        var backup=entry("backup.example.com","relay");
        var direct=entry("direct.example.com","direct");
        var state=new KcpTunnel.Phoenix(List.of(primary,backup,direct));
        assertEquals(direct,state.begin(0,100));
        assertFalse(state.timedOut(0,4599,-1)); assertTrue(state.timedOut(0,4600,-1));
        assertEquals(primary,state.advance(0,4600,new long[]{-1,-1})); state.begin(0,4600);
        assertFalse(state.timedOut(0,9099,-1)); assertTrue(state.timedOut(0,9100,-1));
        assertEquals(backup,state.advance(0,9100,new long[]{-1,-1})); state.begin(0,9100);
        assertTrue(state.observe(0,0));
        assertEquals("隧道已连接 · 中转护航",state.description(0,new long[]{0,-1},9100,false));
        assertFalse(state.timedOut(0,14600,5499)); assertTrue(state.timedOut(0,14600,5500));
    }

    @Test public void phoenixKeepsPrimaryThroughRadioJitterAndEscapesAt5500() {
        DeviceClient.Endpoint primary=entry("primary.example.com","relay"),
                backup=entry("backup.example.com","relay"),direct=entry("direct.example.com","direct");
        KcpTunnel.Phoenix state=established(List.of(primary,backup,direct));
        state.begin(0,0); state.observe(0,0);
        for (long idle : new long[]{2500,4000,5499}) {
            assertFalse(state.timedOut(0,idle,idle));
            assertEquals(primary,state.slots[0].endpoint);
        }
        assertTrue(state.timedOut(0,5500,5500));
        assertEquals(backup,state.advance(0,5500,new long[]{5500,-1}));
        state.begin(0,5500);
        assertTrue(state.observe(0,0));
        assertFalse(state.timedOut(0,12000,4000));
    }

    @Test public void phoenixStaggersBothSlotsAndAlignsOnlyAfterProbeTimeout() {
        DeviceClient.Endpoint primary=entry("primary.example.com","relay"),
                backup=entry("backup.example.com","relay"),direct=entry("direct.example.com","direct");
        KcpTunnel.Phoenix state=established(List.of(primary,backup,direct));
        state.begin(0,0); state.begin(1,0);
        assertEquals("隧道已连接 · 中转护航 · 双通道",state.description(0,new long[]{0,0},100,false));
        assertTrue(state.timedOut(0,5500,5500));
        assertEquals(backup,state.advance(0,5500,new long[]{5500,5500})); state.begin(0,5500);
        assertEquals(direct,state.advance(1,5500,new long[]{-1,5500})); state.begin(1,5500);
        assertEquals("不死鸟护航 · 已直连落地",state.description(1,new long[]{-1,0},5500,false));
        assertFalse(state.timedOut(0,10999,-1));
        assertTrue(state.timedOut(0,11000,-1));
        assertEquals(direct,state.advance(0,11000,new long[]{-1,10}));
    }

    @Test public void renewalNeverReturnsHealthyBackupToPrimaryEvenWhenSnapshotChanges() {
        DeviceClient.Endpoint primary=entry("primary.example.com","relay"),
                backup=entry("backup.example.com","relay"),direct=entry("direct.example.com","direct");
        KcpTunnel.Phoenix state=established(List.of(primary,backup,direct));
        state.begin(0,0); state.observe(0,0);
        state.advance(0,1800,new long[]{1800,-1}); state.begin(0,1800);
        state.observe(0,0);
        state.update(List.of(primary,direct));
        assertEquals(backup,state.slots[0].endpoint);
        assertFalse(state.timedOut(0,32000,20));
        assertEquals("隧道已连接 · 中转护航",state.description(0,new long[]{20,-1},32000,false));
        assertTrue(state.timedOut(0,34000,5500));
        assertEquals(primary,state.advance(0,34000,new long[]{1800,-1}));
    }

    @Test public void healthyCellularPrimaryDoesNotTrapWifiAtItsUnreachablePrimary() {
        DeviceClient.Endpoint primary=entry("primary.example.com","relay"),
                backup=entry("backup.example.com","relay"),direct=entry("direct.example.com","direct");
        KcpTunnel.Phoenix state=established(List.of(primary,backup,direct));
        state.begin(0,0); state.begin(1,0); state.observe(1,0);
        assertEquals(backup,state.advance(0,1800,new long[]{1800,0})); state.begin(0,1800);
        assertEquals(direct,state.advance(0,3600,new long[]{-1,0}));
        state.update(List.of(primary));
        assertTrue(state.hasAlternatives(0));
    }

    @Test public void voluntaryMaintenanceReconnectStopsOldServiceBeforeIssuingFreshStart() throws Exception {
        android.app.Application app=org.robolectric.RuntimeEnvironment.getApplication();
        while (shadowOf(app).getNextStartedService()!=null) { }
        TunnelService.Snapshot old=TunnelService.status();
        var controller=Robolectric.buildService(TunnelService.class).create();
        TunnelService service=controller.get();
        GameCatalog.Game game=GameCatalog.ALL[0];
        ReflectionHelpers.setField(service,"generation",9091L);
        ReflectionHelpers.setField(service,"game",game);
        ReflectionHelpers.setField(service,"games",new GameSelection(game,List.of(GameCatalog.find("boombeach"))));
        ReflectionHelpers.setField(service,"started",true);
        ReflectionHelpers.setStaticField(TunnelService.class,"snapshot",
                new TunnelService.Snapshot(TunnelService.Phase.CONNECTED,"隧道已连接",game.id,9091L));
        try {
            ReflectionHelpers.setField(service,"route",new DeviceClient.Route(lease(game),game));
            assertFalse(TunnelService.reconnectAfterMaintenance());
            service.updateMaintenance(true,"准备维护");
            assertTrue(TunnelService.reconnectAfterMaintenance());
            assertEquals(TunnelService.Phase.STOPPING,TunnelService.status().phase);
            assertNull(shadowOf(app).getNextStartedService());
            controller.destroy();
            android.content.Intent next=null;
            long until=System.nanoTime()+TimeUnit.SECONDS.toNanos(3);
            while (next==null && System.nanoTime()<until) {
                shadowOf(android.os.Looper.getMainLooper()).idle();
                next=shadowOf(app).getNextStartedService();
                if (next==null) Thread.sleep(5);
            }
            assertNotNull(next);
            assertEquals(game.id,next.getStringExtra("game_id"));
            assertArrayEquals(new String[]{"boombeach"},next.getStringArrayExtra("secondary_game_ids"));
            assertTrue(next.getBooleanExtra("switch_landing",false));
            assertNotEquals(9091L,next.getLongExtra("generation",9091L));
            assertEquals(TunnelService.Phase.CONNECTING,TunnelService.status().phase);
        } finally {
            ReflectionHelpers.setStaticField(TunnelService.class,"snapshot",old);
            ReflectionHelpers.setStaticField(TunnelService.class,"instance",null);
        }
    }

    @Test public void expandedTunnelPoolKeepsIpv4Boundaries() throws Exception {
        GameCatalog.Game game = GameCatalog.ALL[0];
        for (String address : new String[]{"10.78.0.2/32", "10.78.0.255/32", "10.78.1.0/32", "10.78.3.254/32"}) {
            assertEquals(address, new DeviceClient.Route(lease(game).put("address", address), game).address);
        }
        for (String address : new String[]{"10.78.0.1/32", "10.78.3.255/32", "10.78.4.2/32", "10.78.2.999/32"}) {
            assertThrows(IllegalStateException.class, () -> new DeviceClient.Route(lease(game).put("address", address), game));
        }
    }
    @Test public void newAttemptCannotInheritOrReleaseAnotherGeneration() throws Exception {
        String oldAttempt="a".repeat(32), wrongGeneration="b".repeat(32), next="c".repeat(32);
        JSONObject store=new JSONObject().put("lease_attempt",oldAttempt).put("lease_generation",wrongGeneration)
                .put("lease_node","same-route").put("lease_issued",true);
        assertEquals("",AccountClient.replaceLeaseAttempt(store,next,"same-route"));
        assertTrue(AccountClient.ownsLeaseAttempt(store,next));
        assertFalse(AccountClient.ownsLeaseAttempt(store,oldAttempt));
        assertFalse(store.has("lease_issued"));
        assertEquals(next,AccountClient.replaceLeaseAttempt(store,"d".repeat(32),"same-route"));
        assertFalse(AccountClient.ownsLeaseAttempt(store,next));
    }

    @Test public void cancelledBackgroundRequestDoesNotStopOtherServiceTasks() throws Exception {
        TunnelTasks tasks = new TunnelTasks();
        CountDownLatch request = new CountDownLatch(1);
        CountDownLatch monitor = new CountDownLatch(1);
        try {
            tasks.execute(() -> {
                request.countDown();
                throw new CancellationException();
            });
            assertTrue(request.await(3,TimeUnit.SECONDS));
            tasks.repeat(() -> {
                monitor.countDown();
                return 0;
            });
            assertTrue(monitor.await(3,TimeUnit.SECONDS));
        } finally {
            tasks.close();
        }
    }

    @Test public void renewalOnlyStopsOnDefinitiveAuthorizationLoss() {
        assertFalse(TunnelService.terminalLeaseError(new AccountClient.Error(503,"线路暂不可用","route_temporarily_unavailable")));
        assertFalse(TunnelService.terminalLeaseError(new AccountClient.Error(429,"平台暂不可用")));
        assertFalse(TunnelService.terminalLeaseError(new AccountClient.Error(403,"平台暂不可用")));
        assertFalse(TunnelService.terminalLeaseError(new AccountClient.Error(409,"此连接请求已取消")));
        assertFalse(TunnelService.terminalLeaseError(new AccountClient.Error(409,"此连接请求已取消","attempt_cancelled")));
        assertTrue(TunnelService.terminalLeaseError(new AccountClient.Error(409,"连接授权已到期","lease_ended")));
        assertTrue(TunnelService.terminalLeaseError(new AccountClient.Error(409,"此连接的授权已撤销","lease_revoked")));
        assertTrue(TunnelService.terminalLeaseError(new AccountClient.Error(401,"登录已失效，请重新登录")));
    }

    @Test public void autoFailbackProbesWholePoolTwelveSecondsAfterConnected() {
        var primary=entry("primary.example.com","relay");var backup1=entry("backup1.example.com","relay");
        var backup2=entry("backup2.example.com","relay");var direct=entry("direct.example.com","direct");
        var state=new KcpTunnel.Phoenix(List.of(primary,backup1,backup2,direct));
        state.slots[0].endpoint=direct; state.connected(100);
        assertTrue(state.probesDue(0,100,new long[]{0,-1}).isEmpty());
        assertTrue(state.probesDue(0,12099,new long[]{0,-1}).isEmpty());
        assertEquals(List.of(primary,backup1,backup2),state.probesDue(0,12100,new long[]{0,-1}));
        state.returned(0,backup2,15120);
        assertEquals("隧道已连接 · 中转护航",state.description(0,new long[]{0,-1},15120,false));
        for (long now:new long[]{30120,60120,90120}) {
            assertTrue(state.probesDue(0,now,new long[]{0,-1}).isEmpty());
            assertEquals(backup2,state.slots[0].endpoint);
        }
        state.slots[1].endpoint=direct; state.slots[1].everRelayed=true;
        assertTrue(state.probesDue(1,100000,new long[]{0,0}).isEmpty());
        assertEquals(List.of(primary,backup1,backup2),state.probesDue(1,115000,new long[]{0,0}));
        state.update(List.of(direct)); state.slots[0].endpoint=direct;
        assertTrue(state.probesDue(0,130000,new long[]{0,-1}).isEmpty());
        assertSame(direct,state.slots[0].endpoint);
    }

    @Test public void autoFailbackBackoffIsPerRelayAndResetsAfter60StableSeconds() {
        var primary=entry("primary.example.com","relay");var backup=entry("backup.example.com","relay");
        var direct=entry("direct.example.com","direct");
        var state=new KcpTunnel.Phoenix(List.of(primary,backup,direct)); state.connected(0);
        state.returned(0,backup,1000);
        state.advance(0,10000,new long[]{5500,-1}); state.slots[0].endpoint=direct;
        assertEquals(15000,state.cooldowns.get(backup).interval);
        state.probesDue(0,10000,new long[]{0,-1});
        assertEquals(List.of(primary,backup),state.probesDue(0,25000,new long[]{0,-1}));
        state.returned(0,backup,26000); state.advance(0,27000,new long[]{5500,-1});
        state.slots[0].endpoint=direct;
        assertEquals(30000,state.cooldowns.get(backup).interval);
        state.probesDue(0,27000,new long[]{0,-1});
        assertEquals(List.of(primary),state.probesDue(0,42000,new long[]{0,-1}));
        assertEquals(List.of(primary,backup),state.probesDue(0,72000,new long[]{0,-1}));
        state.returned(0,backup,80000); state.advance(0,90000,new long[]{5500,-1});
        assertEquals(60000,state.cooldowns.get(backup).interval);
        state.returned(0,backup,120000);
        state.probesDue(0,179999,new long[]{0,-1}); assertTrue(state.cooldowns.containsKey(backup));
        state.probesDue(0,180000,new long[]{0,-1}); assertFalse(state.cooldowns.containsKey(backup));
        state.advance(0,181000,new long[]{5500,-1}); assertFalse(state.cooldowns.containsKey(backup));
    }

    @Implements(VpnService.Builder.class)
    public static final class ShadowVpnBuilder {
        // Robolectric has no package-manager Binder service. The app still checks installed games.
        @Implementation protected void verifyApp(String packageName) {}
    }

    private static JSONObject lease(GameCatalog.Game game) throws Exception {
        return new JSONObject().put("transport", "kcp").put("name", "测试线路")
                .put("endpoint", "node.example.com:51830").put("address", "10.78.0.2/32")
                .put("dns", "1.1.1.1").put("expires_at", System.currentTimeMillis() / 1000.0 + 60)
                .put("supported_games", new JSONArray().put(new JSONObject()
                        .put("id", game.id).put("package_name", game.packageName)))
                .put("kcp", new JSONObject().put("lease_id", "1".repeat(32))
                        .put("key", "a".repeat(64)).put("mtu", 1280));
    }

    @Test public void everyGameCapturesOnlyThatGameAndTheDiagnosticClient() throws Exception {
        VpnService service = Robolectric.buildService(VpnService.class).create().get();
        for (GameCatalog.Game game : GameCatalog.ALL) {
            PackageInfo installed = new PackageInfo();
            installed.packageName = game.packageName;
            installed.applicationInfo = new ApplicationInfo();
            installed.applicationInfo.packageName = game.packageName;
            installed.applicationInfo.enabled = true;
            shadowOf(service.getPackageManager()).installPackage(installed);
            DeviceClient.Route route = new DeviceClient.Route(lease(game), game);
            VpnService.Builder builder = TunnelConfig.build(service, route, game);
            Object config = ReflectionHelpers.getField(builder, "mConfig");
            assertEquals(List.of(game.packageName, service.getPackageName()),
                    ReflectionHelpers.getField(config, "allowedApplications"));
            assertNull(ReflectionHelpers.getField(config, "disallowedApplications"));
            assertEquals(Integer.valueOf(1280), ReflectionHelpers.<Integer>getField(config, "mtu"));

            JSONObject response = lease(game);
            response.getJSONObject("kcp").put("mtu", 1400);
            route = new DeviceClient.Route(response, game);
            config = ReflectionHelpers.getField(TunnelConfig.build(service, route, game), "mConfig");
            assertEquals(1280, route.mtu);
            assertEquals(Integer.valueOf(1280), ReflectionHelpers.<Integer>getField(config, "mtu"));

            response.getJSONObject("kcp").put("mtu", 1100);
            route = new DeviceClient.Route(response, game);
            config = ReflectionHelpers.getField(TunnelConfig.build(service, route, game), "mConfig");
            assertEquals(1100, route.mtu);
            assertEquals(Integer.valueOf(1100), ReflectionHelpers.<Integer>getField(config, "mtu"));
        }
    }

    @Test public void multiGameVpnIncludesOnlyTheChosenPackagesAndRequiresThemToStayInstalled() throws Exception {
        VpnService service = Robolectric.buildService(VpnService.class).create().get();
        GameCatalog.Game primary = GameCatalog.ALL[0];
        GameCatalog.Game boom = GameCatalog.find("boombeach");
        for (GameCatalog.Game game : List.of(primary, boom, GameCatalog.ALL[1])) {
            PackageInfo installed = new PackageInfo();
            installed.packageName = game.packageName;
            installed.applicationInfo = new ApplicationInfo();
            installed.applicationInfo.packageName = game.packageName;
            installed.applicationInfo.enabled = true;
            shadowOf(service.getPackageManager()).installPackage(installed);
        }
        GameSelection selection = GameSelection.fromIds(primary, new String[]{"boombeach","coc","boombeach","unknown"});
        DeviceClient.Route route = new DeviceClient.Route(lease(primary), primary);
        Object config = ReflectionHelpers.getField(TunnelConfig.build(service, route, selection), "mConfig");
        assertEquals(List.of(primary.packageName, service.getPackageName(), boom.packageName),
                ReflectionHelpers.getField(config, "allowedApplications"));
        GameSelection boomPrimary = new GameSelection(boom, List.of(primary));
        DeviceClient.Route boomRoute = new DeviceClient.Route(lease(boom), boom);
        Object reversed = ReflectionHelpers.getField(TunnelConfig.build(service, boomRoute, boomPrimary), "mConfig");
        assertEquals(List.of(boom.packageName, service.getPackageName(), primary.packageName),
                ReflectionHelpers.getField(reversed, "allowedApplications"));
        shadowOf(service.getPackageManager()).removePackage(boom.packageName);
        assertThrows(IllegalStateException.class, () -> TunnelConfig.build(service, route, selection));
    }

    @Test public void googleAppsAreOptionalAndOnlyInstalledEnabledPackagesJoinVpn() throws Exception {
        VpnService service=Robolectric.buildService(VpnService.class).create().get();
        GameCatalog.Game game=GameCatalog.ALL[0];
        for (String name:new String[]{game.packageName,"com.android.vending","com.google.android.gms","com.other.app"}) {
            PackageInfo info=new PackageInfo(); info.packageName=name;
            info.applicationInfo=new ApplicationInfo(); info.applicationInfo.packageName=name; info.applicationInfo.enabled=true;
            shadowOf(service.getPackageManager()).installPackage(info);
        }
        DeviceClient.Route route=new DeviceClient.Route(lease(game),game);
        Object config=ReflectionHelpers.getField(TunnelConfig.build(service,route,game),"mConfig");
        assertEquals(List.of(game.packageName,service.getPackageName(),"com.android.vending","com.google.android.gms"),
                ReflectionHelpers.getField(config,"allowedApplications"));
        service.getPackageManager().setApplicationEnabledSetting("com.android.vending",
                android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DISABLED,0);
        shadowOf(service.getPackageManager()).removePackage("com.google.android.gms");
        config=ReflectionHelpers.getField(TunnelConfig.build(service,route,game),"mConfig");
        assertEquals(List.of(game.packageName,service.getPackageName()),ReflectionHelpers.getField(config,"allowedApplications"));
    }

    @Test public void unknownAndUninstalledGamesCannotBuildTheVpn() throws Exception {
        VpnService service = Robolectric.buildService(VpnService.class).create().get();
        GameCatalog.Game game = GameCatalog.ALL[0];
        DeviceClient.Route route = new DeviceClient.Route(lease(game), game);
        assertThrows(IllegalStateException.class, () -> TunnelConfig.build(service, route, game));
        GameCatalog.Game forged = new GameCatalog.Game(game.id, "伪造", "com.other.app", 0, 0);
        assertThrows(IllegalArgumentException.class, () -> TunnelConfig.build(service, route, forged));
    }

    @Test public void routeRequiresExplicitKcpAndTheSelectedGame() throws Exception {
        GameCatalog.Game game = GameCatalog.ALL[0];
        JSONObject response = lease(game);
        assertThrows(DeviceClient.UnsupportedGame.class, () -> new DeviceClient.Route(response, GameCatalog.ALL[1]));
        response.put("transport", "other");
        assertThrows(DeviceClient.UnsupportedTransport.class, () -> new DeviceClient.Route(response, game));
        response.remove("transport");
        assertThrows(DeviceClient.UnsupportedTransport.class, () -> new DeviceClient.Route(response, game));
    }

    @Test public void platformRequiresHttpsWithoutCredentialPathOrQuery() throws Exception {
        for (String value : new String[]{"http://example.com", "https://u:p@example.com", "https://example.com/path",
                "https://example.com?token=x", "https://example.com/#x", "file:///tmp/x"})
            assertThrows(IllegalArgumentException.class, () -> DeviceClient.platform(value));
        assertEquals("https://example.com", DeviceClient.platform("https://example.com/"));
    }
}
