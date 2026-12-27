package cn.xiaoduola.gameboost;

import android.app.Dialog;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.content.res.Configuration;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import java.io.ByteArrayInputStream;
import java.net.HttpURLConnection;
import java.net.Proxy;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;
import org.robolectric.annotation.RealObject;
import org.robolectric.shadows.ShadowDialog;
import org.robolectric.shadows.ShadowNetwork;
import org.robolectric.util.ReflectionHelpers;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;
import java.time.Duration;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public final class ForwardingUiTest {
    @org.junit.Before public void cleanState() throws Exception {
        setStatus(TunnelService.Phase.IDLE,null);
        // Each scenario opts in to its own device and account. Robolectric
        // can retain the process-wide cache between methods in this class.
        ReflectionHelpers.setStaticField(AccountClient.class,"cached",new org.json.JSONObject());
        RuntimeEnvironment.getApplication().getSharedPreferences("prototype",0).edit().clear().commit();
        StartupSettings.preferences(RuntimeEnvironment.getApplication()).edit()
                .putBoolean("overlay_permission_asked",true).commit();
        while (shadowOf(RuntimeEnvironment.getApplication()).getNextStartedService()!=null) { }
        RuntimeEnvironment.setQualifiers("w393dp-h852dp-mdpi");
        Configuration config=RuntimeEnvironment.getApplication().getResources().getConfiguration(); config.fontScale=1f;
        RuntimeEnvironment.getApplication().getResources().updateConfiguration(config,null);
    }
    @org.junit.After public void restoreStatus() throws Exception { setStatus(TunnelService.Phase.IDLE,null); }
    private void setStatus(TunnelService.Phase phase,String game) throws Exception {
        java.lang.reflect.Field field=TunnelService.class.getDeclaredField("snapshot"); field.setAccessible(true);
        field.set(null,new TunnelService.Snapshot(phase,"test",game,81));
    }
    private void refresh(MainActivity activity) throws Exception {
        java.lang.reflect.Method method=MainActivity.class.getDeclaredMethod("updateHomeState"); method.setAccessible(true); method.invoke(activity);
    }
    private void installGame(GameCatalog.Game game,boolean launchable) {
        android.content.pm.PackageInfo info=new android.content.pm.PackageInfo(); info.packageName=game.packageName;
        info.applicationInfo=new android.content.pm.ApplicationInfo(); info.applicationInfo.packageName=game.packageName;
        info.applicationInfo.enabled=true;
        android.content.pm.PackageManager pm=RuntimeEnvironment.getApplication().getPackageManager();
        shadowOf(pm).installPackage(info);
        if (launchable) {
            android.content.pm.ResolveInfo resolved=new android.content.pm.ResolveInfo();
            resolved.activityInfo=new android.content.pm.ActivityInfo(); resolved.activityInfo.packageName=game.packageName;
            resolved.activityInfo.name=game.packageName+".MainActivity"; resolved.activityInfo.enabled=true; resolved.activityInfo.exported=true;
            shadowOf(pm).addResolveInfoForIntent(new android.content.Intent(android.content.Intent.ACTION_MAIN)
                    .addCategory(android.content.Intent.CATEGORY_LAUNCHER).setPackage(game.packageName),resolved);
        }
    }
    @Test public void originalCardActionChangesOnlyAfterMatchingConnection() throws Exception {
        try(ActivityController<MainActivity> c=Robolectric.buildActivity(MainActivity.class).setup()){
            MainActivity a=c.get();View d=a.getWindow().getDecorView();TextView action=d.findViewWithTag("game_action");assertEquals("开始加速",action.getText().toString());
            setStatus(TunnelService.Phase.CONNECTING,"coc");refresh(a);assertEquals("连接中...",action.getText().toString());assertEquals(View.INVISIBLE,d.findViewWithTag("home_stop").getVisibility());
            setStatus(TunnelService.Phase.CONNECTED,"cr");refresh(a);assertEquals("开始加速",action.getText().toString());
            setStatus(TunnelService.Phase.CONNECTED,"coc");refresh(a);assertEquals("打开游戏",action.getText().toString());assertEquals(View.VISIBLE,d.findViewWithTag("home_stop").getVisibility());assertFalse(d.findViewWithTag("selected_game_card").isClickable());
            setStatus(TunnelService.Phase.IDLE,null);refresh(a);assertEquals("开始加速",action.getText().toString());assertEquals(View.INVISIBLE,d.findViewWithTag("home_stop").getVisibility());
        }
    }
    @Test public void manualLaunchTargetsActualConnectedGameOnly() throws Exception {
        for (GameCatalog.Game game:GameCatalog.ALL) {
            installGame(game,true); setStatus(TunnelService.Phase.CONNECTED,game.id);
            try (ActivityController<MainActivity> controller=Robolectric.buildActivity(MainActivity.class).setup()) {
                MainActivity activity=controller.get(); activity.getWindow().getDecorView().findViewWithTag("game_action").performClick();
                android.content.Intent launch=shadowOf(activity).getNextStartedActivity(); assertNotNull(launch);
                assertEquals(game.packageName,launch.getComponent().getPackageName());
                assertTrue(TunnelService.status().connectedTo(game));
                setStatus(TunnelService.Phase.IDLE,null);
                java.lang.reflect.Method open=MainActivity.class.getDeclaredMethod("openGame");open.setAccessible(true);open.invoke(activity);
                assertNull(shadowOf(activity).getNextStartedActivity());
            }
        }
    }
    @Test public void installedGameWithoutLauncherKeepsTunnelAndReportsFailure() throws Exception {
        installGame(GameCatalog.ALL[1],false); setStatus(TunnelService.Phase.CONNECTED,"cr");
        try (ActivityController<MainActivity> controller=Robolectric.buildActivity(MainActivity.class).setup()) {
            MainActivity activity=controller.get(); activity.getWindow().getDecorView().findViewWithTag("game_action").performClick();
            assertTrue(allText(ShadowDialog.getLatestDialog().getWindow().getDecorView()).contains("无法打开游戏"));
            assertTrue(TunnelService.status().connectedTo(GameCatalog.ALL[1]));
            assertNull(shadowOf(activity).getNextStartedActivity());
        }
    }
    @Test public void firstGameLaunchOffersOptionalOverlayPermissionsWithoutStoppingTunnel() throws Exception {
        installGame(GameCatalog.ALL[0],true); setStatus(TunnelService.Phase.CONNECTED,"coc");
        android.content.Context app=RuntimeEnvironment.getApplication();
        StartupSettings.preferences(app).edit().putBoolean("overlay_permission_asked",false)
                .commit();
        org.robolectric.shadows.ShadowSettings.setCanDrawOverlays(false);
        try (ActivityController<MainActivity> controller=Robolectric.buildActivity(MainActivity.class).setup()) {
            MainActivity activity=controller.get();
            activity.getWindow().getDecorView().findViewWithTag("game_action").performClick();
            assertNull(shadowOf(activity).getNextStartedActivity());
            org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog().getButton(android.app.AlertDialog.BUTTON_NEGATIVE).performClick();
            shadowOf(Looper.getMainLooper()).idle();
            assertEquals(GameCatalog.ALL[0].packageName,shadowOf(activity).getNextStartedActivity().getComponent().getPackageName());
            assertTrue(TunnelService.status().connectedTo(GameCatalog.ALL[0]));
        }
    }
    @Test public void switchingActiveGameRequiresConfirmationAndCancelsOldPermissionRequest() throws Exception {
        installGame(GameCatalog.ALL[0],true); installGame(GameCatalog.ALL[1],true);
        setStatus(TunnelService.Phase.CONNECTED,"coc");
        try (ActivityController<MainActivity> controller=Robolectric.buildActivity(MainActivity.class).setup()) {
            MainActivity activity=controller.get();
            java.lang.reflect.Field cached=AccountClient.class.getDeclaredField("cached"); cached.setAccessible(true);
            cached.set(null,new org.json.JSONObject().put("account_device_id","test").put("account",new org.json.JSONObject()));
            java.lang.reflect.Field pending=MainActivity.class.getDeclaredField("pendingGameId"); pending.setAccessible(true); pending.set(activity,"coc");
            activity.getWindow().getDecorView().findViewWithTag("nav_1").performClick();
            activity.getWindow().getDecorView().findViewWithTag("game_cr").performClick();
            assertTrue(TunnelService.status().connectedTo(GameCatalog.ALL[0]));
            ShadowDialog.getLatestDialog().getWindow().getDecorView().findViewWithTag("confirm_game_switch").performClick();
            assertNull(pending.get(activity));
            activity.onActivityResult(101,android.app.Activity.RESULT_OK,null);
            assertNull(shadowOf(RuntimeEnvironment.getApplication()).getNextStartedService());
            assertEquals("皇室战争",((TextView)activity.getWindow().getDecorView().findViewWithTag("selected_game_name")).getText().toString());
        }
    }
    @Test public void removedGameCannotLaunchAndCardReflectsInstallationChanges() throws Exception {
        installGame(GameCatalog.ALL[0],true); setStatus(TunnelService.Phase.CONNECTED,"coc");
        try (ActivityController<MainActivity> controller=Robolectric.buildActivity(MainActivity.class).setup()) {
            MainActivity activity=controller.get();
            shadowOf(activity.getPackageManager()).removePackage(GameCatalog.ALL[0].packageName);
            refresh(activity);
            assertFalse(GameCatalog.ALL[0].installed(activity));assertFalse(activity.getWindow().getDecorView().findViewWithTag("selected_game_card").isClickable());
            activity.getWindow().getDecorView().findViewWithTag("game_action").performClick();
            assertNull(shadowOf(activity).getNextStartedActivity());
            assertFalse(TunnelService.status().active());
            assertTrue(allText(ShadowDialog.getLatestDialog().getWindow().getDecorView()).contains("未检测到国际服"));
        }
    }
    @Test public void oldPlatformFailureGivesUpgradeActionAndLargeFontLaunchRemainsVisible() throws Exception {
        for (int width:new int[]{320,393}) for (float scale:new float[]{1f,2f}) {
            RuntimeEnvironment.setQualifiers("w"+width+"dp-h852dp-mdpi");
            Configuration config=RuntimeEnvironment.getApplication().getResources().getConfiguration(); config.fontScale=scale;
            RuntimeEnvironment.getApplication().getResources().updateConfiguration(config,null);
            installGame(GameCatalog.ALL[1],true); setStatus(TunnelService.Phase.CONNECTED,"cr");
            try (ActivityController<MainActivity> controller=Robolectric.buildActivity(MainActivity.class).setup()) {
                MainActivity activity=controller.get(); View decor=activity.getWindow().getDecorView();
                decor.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(852,View.MeasureSpec.EXACTLY));
                decor.layout(0,0,width,852);
                TextView action=decor.findViewWithTag("game_action");
                assertEquals("打开游戏",action.getText().toString());
                assertTrue(action.getMeasuredWidth()>=76); assertTrue(action.getMeasuredHeight()>=38);
                for (int line=0;line<action.getLayout().getLineCount();line++) assertEquals(0,action.getLayout().getEllipsisCount(line));
                String output=System.getProperty("gb.qa.output");
                if(output!=null) {
                    Bitmap bitmap=Bitmap.createBitmap(width,852,Bitmap.Config.ARGB_8888); NativeRender.draw(decor,new Canvas(bitmap));
                    try(java.io.FileOutputStream file=new java.io.FileOutputStream(new java.io.File(output,"launch-"+width+"-font"+scale+".png"))) { bitmap.compress(Bitmap.CompressFormat.PNG,100,file); }
                    bitmap.recycle();
                }
                java.lang.reflect.Field field=TunnelService.class.getDeclaredField("snapshot"); field.setAccessible(true);
                field.set(null,new TunnelService.Snapshot(TunnelService.Phase.FAILED,"当前平台未支持此游戏，请先升级主平台",null,81));
                refresh(activity); assertTrue(allText(decor.findViewWithTag("home_hint")).contains("升级主平台"));
            }
        }
    }
    @Test public void recreatingWhileOldTunnelStopsKeepsNewSelection() throws Exception {
        RuntimeEnvironment.getApplication().getSharedPreferences("prototype",0).edit()
                .putInt("game",1).putString("game_id","cr").commit();
        setStatus(TunnelService.Phase.STOPPING,"coc");
        try(ActivityController<MainActivity> controller=Robolectric.buildActivity(MainActivity.class).setup()) {
            View decor=controller.get().getWindow().getDecorView();
            assertEquals("皇室战争",((TextView)decor.findViewWithTag("selected_game_name")).getText().toString());
            assertEquals("正在停止...",((TextView)decor.findViewWithTag("game_action")).getText().toString());
            assertEquals("正在停止连接",((TextView)decor.findViewWithTag("home_status")).getText().toString());
        }
    }
    @Test public void platformCapabilitiesKeepLegacyFallbackAndRejectArbitraryPackages() throws Exception {
        org.json.JSONObject legacy=new org.json.JSONObject().put("game_package","com.supercell.clashofclans");
        assertEquals(java.util.Collections.singleton("coc"),GameCatalog.supported(legacy));
        org.json.JSONArray games=new org.json.JSONArray()
                .put(new org.json.JSONObject().put("id","cr").put("package_name","com.supercell.clashroyale"))
                .put(new org.json.JSONObject().put("id","coc").put("package_name","com.other.app"))
                .put(new org.json.JSONObject().put("id","unknown").put("package_name","com.other.app"));
        legacy.put("supported_games",games);
        assertEquals(java.util.Collections.singleton("cr"),GameCatalog.supported(legacy));
        games.put(new org.json.JSONObject().put("id","hayday").put("package_name","com.supercell.hayday"));
        assertEquals(java.util.Set.of("cr","hayday"),GameCatalog.supported(legacy));
        legacy.put("supported_games",new org.json.JSONArray()); assertTrue(GameCatalog.supported(legacy).isEmpty());
        legacy.put("supported_games",org.json.JSONObject.NULL);
        try { GameCatalog.supported(legacy); fail(); } catch (org.json.JSONException expected) { }
    }
    @Test public void boomBeachStartsOnItsOwnWithMultiGameOff() throws Exception {
        GameCatalog.Game boom = GameCatalog.find("boombeach");
        installGame(boom, true);
        var app = RuntimeEnvironment.getApplication();
        var prefs = app.getSharedPreferences("prototype", 0);
        var cached = AccountClient.class.getDeclaredField("cached");
        cached.setAccessible(true);
        Object previous = cached.get(null);
        try (var controller = Robolectric.buildActivity(MainActivity.class).setup()) {
            MainActivity activity = controller.get();
            View root = activity.getWindow().getDecorView();
            assertFalse(GameSelection.enabled(prefs));
            root.findViewWithTag("nav_1").performClick();
            assertTrue(root.findViewWithTag("game_boombeach").performClick());
            assertSame(boom, GameSelection.savedPrimary(prefs));
            assertEquals(boom.name, ((TextView) root.findViewWithTag("selected_game_name")).getText());

            cached.set(null, new org.json.JSONObject().put("account_device_id", "test")
                    .put("account", new org.json.JSONObject()));
            AccountClient.select(activity, new org.json.JSONObject().put("id", "test-route").put("name", "测试线路"));
            root.findViewWithTag("game_action").performClick();
            activity.onRequestPermissionsResult(102, new String[]{"android.permission.POST_NOTIFICATIONS"},
                    new int[]{android.content.pm.PackageManager.PERMISSION_GRANTED});
            activity.onActivityResult(101, android.app.Activity.RESULT_OK, null);
            android.content.Intent request = shadowOf(app).getNextStartedService();
            assertNotNull(request);
            assertEquals(boom.id, request.getStringExtra("game_id"));
            assertArrayEquals(new String[0], request.getStringArrayExtra("secondary_game_ids"));
        } finally {
            cached.set(null, previous);
        }
    }

    @Test public void multiGamePickerPersistsRolesAndAddsOnlyTheSecondaryListToTheServiceIntent() {
        GameCatalog.Game primary = GameCatalog.ALL[1];
        GameCatalog.Game boom = GameCatalog.find("boombeach");
        installGame(primary, true);
        installGame(boom, true);
        var context = RuntimeEnvironment.getApplication();
        var prefs = context.getSharedPreferences("prototype", 0);
        try (var controller = Robolectric.buildActivity(MainActivity.class).setup()) {
            MainActivity activity = controller.get();
            View root = activity.getWindow().getDecorView();
            root.findViewWithTag("nav_1").performClick();
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(500));
            View toolbar = root.findViewWithTag("pinned_toolbar");
            var toggle = (android.widget.Switch) toolbar.findViewWithTag("multi_game_switch");
            assertNotNull(toggle);
            assertFalse(toggle.isChecked());
            toggle.performClick();
            Dialog cancelled = ShadowDialog.getLatestDialog();
            assertTrue(cancelled.isShowing());
            cancelled.getWindow().getDecorView().findViewWithTag("multi_game_cancel").performClick();
            shadowOf(Looper.getMainLooper()).idle();
            assertFalse(toggle.isChecked());
            assertFalse(GameSelection.enabled(prefs));

            toggle.performClick();
            Dialog dialog = ShadowDialog.getLatestDialog();
            View view = dialog.getWindow().getDecorView();
            var main = (android.widget.RadioGroup) view.findViewWithTag("multi_game_primary");
            assertTrue(main.findViewWithTag(boom).isEnabled());
            var primaryCard = (android.widget.RadioButton) main.findViewWithTag(primary);
            assertNotNull(primaryCard.getCompoundDrawablesRelative()[0]);
            assertNotNull(primaryCard.getCompoundDrawablesRelative()[2]);
            assertFalse(main.findViewWithTag(GameCatalog.ALL[2]).isEnabled());
            primaryCard.performClick();
            assertEquals(primaryCard.getId(), main.getCheckedRadioButtonId());
            var secondary = (android.widget.LinearLayout) view.findViewWithTag("multi_game_secondary");
            for (int i = 0; i < secondary.getChildCount(); i++) {
                var choice = (android.widget.CheckBox) secondary.getChildAt(i);
                if (boom.name.contentEquals(choice.getText())) {
                    assertNotNull(choice.getCompoundDrawablesRelative()[0]);
                    assertNotNull(choice.getCompoundDrawablesRelative()[2]);
                    choice.performClick();
                    assertTrue(choice.isChecked());
                }
            }
            view.findViewWithTag("multi_game_save").performClick();
            assertTrue(GameSelection.enabled(prefs));
            assertSame(primary, GameSelection.savedPrimary(prefs));
            GameSelection selection = GameSelection.read(prefs, primary);
            assertEquals(java.util.List.of(boom), selection.secondary());
            toggle = root.findViewWithTag("multi_game_switch");
            assertTrue(toggle.isChecked());
            assertFalse(root.findViewWithTag("game_boombeach").performClick());
            assertFalse(dialog.isShowing());
            toggle.performClick();
            assertFalse(GameSelection.enabled(prefs));
            assertFalse(dialog.isShowing());
            toggle = root.findViewWithTag("multi_game_switch");
            toggle.performClick();
            Dialog reopened = ShadowDialog.getLatestDialog();
            assertTrue(reopened.isShowing());
            var reopenedMain = (android.widget.RadioGroup) reopened.getWindow().getDecorView().findViewWithTag("multi_game_primary");
            assertEquals(reopenedMain.findViewWithTag(primary).getId(), reopenedMain.getCheckedRadioButtonId());
            reopened.dismiss();

            TunnelService.connect(context, selection);
            var intent = shadowOf(context).getNextStartedService();
            assertEquals(primary.id, intent.getStringExtra("game_id"));
            assertArrayEquals(new String[]{boom.id}, intent.getStringArrayExtra("secondary_game_ids"));
            GameSelection.disable(prefs);
            assertTrue(GameSelection.read(prefs, primary).secondary().isEmpty());
            assertEquals(java.util.List.of(boom), selection.secondary());
        }
    }

    @Test public void switchingToASecondaryLaunchesItWithoutChangingTheActiveLease() throws Exception {
        GameCatalog.Game primary = GameCatalog.ALL[0];
        GameCatalog.Game secondary = GameCatalog.find("boombeach");
        installGame(primary, true);
        installGame(secondary, true);
        setStatus(TunnelService.Phase.CONNECTED, primary.id);
        var before = TunnelService.status();
        var controller = Robolectric.buildService(TunnelService.class).create();
        try {
            TunnelService service = controller.get();
            org.robolectric.util.ReflectionHelpers.setField(service, "game", primary);
            org.robolectric.util.ReflectionHelpers.setField(service, "games", new GameSelection(primary, java.util.List.of(secondary)));
            boolean switched = org.robolectric.util.ReflectionHelpers.callInstanceMethod(service, "openConnectedGame",
                    org.robolectric.util.ReflectionHelpers.ClassParameter.from(GameCatalog.Game.class, secondary));
            assertTrue(switched);
            var app = RuntimeEnvironment.getApplication();
            assertEquals(secondary.packageName,
                    shadowOf(app).getNextStartedActivity().getComponent().getPackageName());
            assertSame(before, TunnelService.status());
            assertNull(shadowOf(app).getNextStartedService());
        } finally {
            controller.destroy();
        }
    }

    @Test public void connectionRequestCarriesGameAndCannotReplaceActiveTunnel() throws Exception {
        TunnelService.connect(RuntimeEnvironment.getApplication(),GameCatalog.ALL[2]);
        android.content.Intent request=shadowOf(RuntimeEnvironment.getApplication()).getNextStartedService();
        assertNotNull(request); assertEquals("bs",request.getStringExtra("game_id"));
        TunnelService.connect(RuntimeEnvironment.getApplication(),GameCatalog.ALL[0]);
        assertNull(shadowOf(RuntimeEnvironment.getApplication()).getNextStartedService());
        assertEquals("bs",TunnelService.status().gameId);
    }

    @Test public void cancellingBeforeServiceCreationLeavesRoomForNextRequest() {
        android.content.Context context=RuntimeEnvironment.getApplication();
        TunnelService.connect(context,GameCatalog.ALL[0]);
        long old=TunnelService.status().generation;
        TunnelService.disconnect(context);
        assertEquals(TunnelService.Phase.IDLE,TunnelService.status().phase);
        TunnelService.connect(context,GameCatalog.ALL[1]);
        assertEquals(TunnelService.Phase.CONNECTING,TunnelService.status().phase);
        assertTrue(TunnelService.status().generation>old);
        assertEquals("cr",TunnelService.status().gameId);
    }

    @Test public void destroyingServiceDuringPendingStartResetsTheRightRequest() {
        android.content.Context context=RuntimeEnvironment.getApplication();
        TunnelService.connect(context,GameCatalog.ALL[0]);
        long request=TunnelService.status().generation;
        var service=Robolectric.buildService(TunnelService.class).create();
        TunnelService.disconnect(context);
        assertEquals(TunnelService.Phase.STOPPING,TunnelService.status().phase);
        service.destroy();
        assertEquals(TunnelService.Phase.IDLE,TunnelService.status().phase);
        assertEquals(request,TunnelService.status().generation);
    }

    @Test public void notificationFormatsTunnelRatesWithDirectionIndependentUnits() {
        assertEquals("0 B/s",TunnelService.rate(0));
        assertEquals("314 B/s",TunnelService.rate(314));
        assertEquals("1.6 KB/s",TunnelService.rate(1638));
        assertEquals("2.0 MB/s",TunnelService.rate(2097152));
    }

    @Test public void stoppingRunsLocalTeardownBeforeTheBoundServiceIsDestroyed() throws Exception {
        setStatus(TunnelService.Phase.CONNECTED,"coc");
        var service=Robolectric.buildService(TunnelService.class).create();
        var started=TunnelService.class.getDeclaredField("started");
        started.setAccessible(true);
        started.set(service.get(),true);
        var localClosed=TunnelService.class.getDeclaredField("localClosed");
        localClosed.setAccessible(true);
        try {
            TunnelService.disconnect(RuntimeEnvironment.getApplication());
            long deadline=System.nanoTime()+java.util.concurrent.TimeUnit.SECONDS.toNanos(3);
            while (!localClosed.getBoolean(service.get()) && System.nanoTime()<deadline) {
                shadowOf(android.os.Looper.getMainLooper()).idle();
                Thread.sleep(5);
            }
            assertTrue(localClosed.getBoolean(service.get()));
        } finally {
            service.destroy();
        }
        assertEquals(TunnelService.Phase.IDLE,TunnelService.status().phase);
    }

    @Implements(android.net.Network.class)
    public static final class ControlHttpShadow extends ShadowNetwork {
        @RealObject private android.net.Network network;
        static android.net.Network openedOn;

        @Implementation protected java.net.URLConnection openConnection(URL url, Proxy proxy) {
            openedOn=network;
            assertEquals(Proxy.NO_PROXY,proxy);
            return new HttpURLConnection(url) {
                @Override public int getResponseCode() { return 200; }
                @Override public java.io.InputStream getInputStream() {
                    return new ByteArrayInputStream("{\"ok\":true}".getBytes(StandardCharsets.UTF_8));
                }
                @Override public void connect() { }
                @Override public void disconnect() { }
                @Override public boolean usingProxy() { return false; }
            };
        }
    }

    @Test @Config(shadows=ControlHttpShadow.class)
    public void probesSelectOnlyMatchingVpnAndControlsSelectUnderlyingNetwork() throws Exception {
        android.content.Context context=RuntimeEnvironment.getApplication();
        android.net.ConnectivityManager cm=context.getSystemService(android.net.ConnectivityManager.class);
        org.robolectric.shadows.ShadowConnectivityManager shadow=shadowOf(cm);
        shadow.clearAllNetworks();
        android.net.Network wifi=org.robolectric.shadows.ShadowNetwork.newInstance(101);
        android.net.Network vpn=org.robolectric.shadows.ShadowNetwork.newInstance(102);
        shadow.addNetwork(wifi,null);shadow.addNetwork(vpn,null);
        android.net.NetworkCapabilities wifiCaps=org.robolectric.shadows.ShadowNetworkCapabilities.newInstance();
        shadowOf(wifiCaps).addTransportType(android.net.NetworkCapabilities.TRANSPORT_WIFI);
        shadowOf(wifiCaps).addCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET);
        shadowOf(wifiCaps).addCapability(android.net.NetworkCapabilities.NET_CAPABILITY_NOT_VPN);
        shadowOf(wifiCaps).addCapability(android.net.NetworkCapabilities.NET_CAPABILITY_VALIDATED);
        shadow.setNetworkCapabilities(wifi,wifiCaps);
        android.net.NetworkCapabilities vpnCaps=org.robolectric.shadows.ShadowNetworkCapabilities.newInstance();
        shadowOf(vpnCaps).removeCapability(android.net.NetworkCapabilities.NET_CAPABILITY_NOT_VPN);
        shadowOf(vpnCaps).addTransportType(android.net.NetworkCapabilities.TRANSPORT_VPN);
        shadow.setNetworkCapabilities(vpn,vpnCaps);
        android.net.LinkProperties link=new android.net.LinkProperties();
        android.net.LinkAddress address=org.robolectric.util.ReflectionHelpers.callConstructor(android.net.LinkAddress.class,
                org.robolectric.util.ReflectionHelpers.ClassParameter.from(String.class,"10.77.0.2/32"));
        org.robolectric.util.ReflectionHelpers.callInstanceMethod(link,"addLinkAddress",
                org.robolectric.util.ReflectionHelpers.ClassParameter.from(android.net.LinkAddress.class,address));
        shadow.setLinkProperties(vpn,link);
        assertEquals(wifi,NetworkPaths.underlying(context));
        assertTrue(AccountClient.call(context,"/api/customer/capabilities",null).getBoolean("ok"));
        assertEquals(wifi,ControlHttpShadow.openedOn);
        assertEquals(vpn,NetworkPaths.tunnel(context,"10.77.0.2/32"));
        assertNull(NetworkPaths.tunnel(context,"10.77.0.3/32"));
        shadow.removeNetwork(wifi);
        // Even if a VPN reports Internet and NOT_VPN capabilities, controls must not use it.
        shadowOf(vpnCaps).addCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET);
        shadowOf(vpnCaps).addCapability(android.net.NetworkCapabilities.NET_CAPABILITY_NOT_VPN);
        shadow.setNetworkCapabilities(vpn,vpnCaps);
        ControlHttpShadow.openedOn=null;
        assertThrows(java.io.IOException.class,()->AccountClient.call(context,"/api/customer/capabilities",null));
        assertNull(ControlHttpShadow.openedOn);
        assertEquals(vpn,NetworkPaths.tunnel(context,"10.77.0.2/32"));
        shadow.removeNetwork(vpn);assertNull(NetworkPaths.tunnel(context,"10.77.0.2/32"));
        shadow.clearAllNetworks();assertNull(NetworkPaths.underlying(context));
    }
    @Test public void metricsStayInlineAndProbeFailureDoesNotChangeTunnelStatus() throws Exception {
        java.lang.reflect.Field tunnel=TunnelService.class.getDeclaredField("snapshot");tunnel.setAccessible(true);
        java.lang.reflect.Field probe=ProbeRunner.class.getDeclaredField("snapshot");probe.setAccessible(true);
        Object oldTunnel=tunnel.get(null),oldProbe=probe.get(null);
        try {
            RuntimeEnvironment.setQualifiers("w393dp-h852dp-mdpi");
            installGame(GameCatalog.ALL[0],true);
            String[][] states={{"—","—","—","采样中","检测中"},{"168","7","1.7","最近5分钟","203.0.113.24"},{"—","—","100.0","探测无响应","检测失败"}};
            for (int index=0;index<states.length;index++) {
                String[] state=states[index];
                tunnel.set(null,new TunnelService.Snapshot(TunnelService.Phase.CONNECTED,"加速稳定 · 中转护航","coc",1));
                probe.set(null,new ProbeRunner.Snapshot(new ProbeStats.Result(state[0],state[1],state[2],state[3]),state[4]));
                try (ActivityController<MainActivity> controller=Robolectric.buildActivity(MainActivity.class).setup()) {
                    View decor=controller.get().getWindow().getDecorView();
                    assertEquals("加速稳定 · 中转护航",((TextView)decor.findViewWithTag("home_status")).getText().toString());
                    for (int i=0;i<3;i++) assertEquals(state[i].equals("—")?"—":state[i]+(i<2?" ms":"%"),((TextView)decor.findViewWithTag("metric_"+i)).getText().toString());
                    View card=decor.findViewWithTag("metrics_card");
                    assertFalse(card.isClickable());assertFalse(allText(card).contains("非游戏"));
                    assertFalse(allText(card).contains("次探测"));
                    decor.measure(View.MeasureSpec.makeMeasureSpec(393,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(852,View.MeasureSpec.EXACTLY));
                    decor.layout(0,0,393,852);
                    String output=System.getProperty("gb.qa.output");
                    if (output!=null) {
                        Bitmap bitmap=Bitmap.createBitmap(393,852,Bitmap.Config.ARGB_8888);NativeRender.draw(decor,new Canvas(bitmap));
                        try (java.io.FileOutputStream file=new java.io.FileOutputStream(new java.io.File(output,"quality-home-"+index+".png"))) {
                            bitmap.compress(Bitmap.CompressFormat.PNG,100,file);
                        }
                        bitmap.recycle();
                    }
                }
            }
        } finally { tunnel.set(null,oldTunnel);probe.set(null,oldProbe); }
    }
    @Test public void homeGameIconPreservesTheOriginalTransparentCorners() {
        var prefs = RuntimeEnvironment.getApplication().getSharedPreferences("prototype", 0);
        prefs.edit().putString("game_id", "hayday").apply();
        try (var controller = Robolectric.buildActivity(MainActivity.class).setup()) {
            View root = controller.get().getWindow().getDecorView();
            android.widget.ImageView icon = root.findViewWithTag("home_game_icon");
            assertNull(icon.getBackground());
            assertFalse(icon.getClipToOutline());
            assertEquals(android.widget.ImageView.ScaleType.FIT_CENTER, icon.getScaleType());
            Bitmap artwork = ((android.graphics.drawable.BitmapDrawable) icon.getDrawable()).getBitmap();
            assertEquals(0, android.graphics.Color.alpha(artwork.getPixel(0,0)));
            assertEquals(0, android.graphics.Color.alpha(artwork.getPixel(artwork.getWidth()-1,artwork.getHeight()-1)));
            assertEquals("卡通农场", ((TextView) root.findViewWithTag("selected_game_name")).getText().toString());
        }
    }

    @Test public void homeBoomBeachIconHasRoundedCornersWithoutAnAddedBackground() {
        var prefs = RuntimeEnvironment.getApplication().getSharedPreferences("prototype", 0);
        prefs.edit().putString("game_id", "boombeach").apply();
        try (var controller = Robolectric.buildActivity(MainActivity.class).setup()) {
            View root = controller.get().getWindow().getDecorView();
            var icon = (android.widget.ImageView) root.findViewWithTag("home_game_icon");
            assertNull(icon.getBackground());
            assertEquals(android.widget.ImageView.ScaleType.FIT_CENTER, icon.getScaleType());
            int size = icon.getLayoutParams().width;
            icon.measure(View.MeasureSpec.makeMeasureSpec(size, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(size, View.MeasureSpec.EXACTLY));
            icon.layout(0, 0, size, size);
            Bitmap bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
            icon.draw(new Canvas(bitmap));
            assertEquals(0, android.graphics.Color.alpha(bitmap.getPixel(0, 0)));
            assertEquals(0, android.graphics.Color.alpha(bitmap.getPixel(size-1, 0)));
            assertEquals(0, android.graphics.Color.alpha(bitmap.getPixel(0, size-1)));
            assertEquals(0, android.graphics.Color.alpha(bitmap.getPixel(size-1, size-1)));
            assertEquals(255, android.graphics.Color.alpha(bitmap.getPixel(size/2, size/2)));
            bitmap.recycle();
        }
    }

    @Test public void renderHomeFromCurrentAndroidViews() throws Exception {
        RuntimeEnvironment.setQualifiers("w393dp-h852dp-mdpi");
        try (ActivityController<MainActivity> controller=Robolectric.buildActivity(MainActivity.class).setup()) {
            View decor=controller.get().getWindow().getDecorView();
            decor.measure(View.MeasureSpec.makeMeasureSpec(393,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(852,View.MeasureSpec.EXACTLY));
            decor.layout(0,0,393,852);
            String output=System.getProperty("gb.qa.output");
            if (output != null) {
                java.io.File target=new java.io.File(output,"android-home.png"); target.getParentFile().mkdirs();
                Bitmap bitmap=Bitmap.createBitmap(393,852,Bitmap.Config.ARGB_8888);
                NativeRender.draw(decor,new Canvas(bitmap));
                try (java.io.FileOutputStream stream=new java.io.FileOutputStream(target)) { bitmap.compress(Bitmap.CompressFormat.PNG,100,stream); }
                bitmap.recycle();
            }
        }
    }
    @Test public void idleDoesNotBecomeConnectedAfterOldDemoDeadline() {
        try (ActivityController<MainActivity> controller=Robolectric.buildActivity(MainActivity.class).setup()) {
            MainActivity activity=controller.get();
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(3));
            TextView status=activity.getWindow().getDecorView().findViewWithTag("home_status");
            assertEquals("尚未连接",status.getText().toString());
            assertEquals("未连接",((TextView)activity.getWindow().getDecorView().findViewWithTag("metrics_status")).getText().toString());assertEquals(TunnelService.Phase.IDLE,TunnelService.status().phase);
        }
    }
    @Test public void missingGameNeverStartsVpnAndGivesClearMessage() {
        try (ActivityController<MainActivity> controller=Robolectric.buildActivity(MainActivity.class).setup()) {
            MainActivity activity=controller.get();
            assertTrue(AccountClient.diagnosticDevice(activity).isEmpty());
            activity.getWindow().getDecorView().findViewWithTag("home_power").performClick();
            Dialog dialog=ShadowDialog.getLatestDialog();
            assertNotNull(dialog); assertTrue(allText(dialog.getWindow().getDecorView()).contains("未检测到国际服"));
            assertNull(dialog.getWindow().getDecorView().findViewWithTag("copy_diagnostic"));
            assertNull(shadowOf(RuntimeEnvironment.getApplication()).getNextStartedService());
        }
    }

    @Test public void failuresKeepHomeAndDialogsFreeOfCodesButRecordEachAttemptInLogs() throws Exception {
        String device="1".repeat(32);
        LocalOperationLog.clear();
        Object previous=ReflectionHelpers.getStaticField(AccountClient.class,"cached");
        ReflectionHelpers.setStaticField(ConnectionDiagnostics.class,"inFlight",true);
        java.util.concurrent.ExecutorService storage=ReflectionHelpers.getStaticField(ConnectionDiagnostics.class,"STORAGE");
        try (var host=Robolectric.buildActivity(MainActivity.class).setup()) {
            MainActivity activity=host.get();
            ReflectionHelpers.setStaticField(AccountClient.class,"cached",new org.json.JSONObject()
                    .put("account",new org.json.JSONObject()).put("account_device_id",device));
            ReflectionHelpers.setStaticField(TunnelService.class,"snapshot",
                    new TunnelService.Snapshot(TunnelService.Phase.FAILED,
                            "通道预热未通过。"+activity.getString(R.string.network_start_routes_unavailable),"coc",91));
            refresh(activity);
            View decor=activity.getWindow().getDecorView();
            assertTrue(allText(decor).contains("通道预热未通过"));
            assertFalse(allText(decor).contains("诊断编号"));
            assertNull(decor.findViewWithTag("copy_diagnostic"));
            decor.findViewWithTag("home_power").performClick();
            assertEquals(TunnelService.Phase.IDLE,TunnelService.status().phase);
            Dialog missing=ShadowDialog.getLatestDialog();
            String first=LocalOperationLog.snapshotFor(device).get(0).diagnostic;
            assertTrue(first.matches("GB-[0-9a-f]{24}"));
            String missingText=allText(missing.getWindow().getDecorView());
            assertTrue(missingText.contains("未检测到国际服"));
            assertFalse(missingText.contains(first));
            assertFalse(missingText.contains("诊断编号"));
            missing.dismiss();
            ConnectionDiagnostics.Trace pending=ConnectionDiagnostics.begin(activity);
            ReflectionHelpers.setField(activity,"pendingDiagnostics",pending);
            ReflectionHelpers.setField(activity,"pendingGameId","coc");
            activity.onActivityResult(101,android.app.Activity.RESULT_CANCELED,null);
            Dialog denied=ShadowDialog.getLatestDialog();
            String warning=allText(denied.getWindow().getDecorView());
            assertTrue(warning.contains("VPN 授权未通过"));
            assertFalse(warning.contains("诊断编号"));
            assertFalse(warning.contains(pending.diagnosticId()));
            assertFalse(allText(decor).contains(first));
            var rows=LocalOperationLog.snapshotFor(device);
            assertEquals(pending.diagnosticId(),rows.get(0).diagnostic);
            assertEquals("VPN 授权未通过",rows.get(0).message);
            assertNotEquals(first,rows.get(0).diagnostic);
            assertEquals(first,rows.get(1).diagnostic);
            denied.dismiss();
        } finally {
            storage.submit(()->{}).get(3,java.util.concurrent.TimeUnit.SECONDS);
            ReflectionHelpers.setStaticField(AccountClient.class,"cached",previous);
            ReflectionHelpers.setStaticField(ConnectionDiagnostics.class,"inFlight",false);
            RuntimeEnvironment.getApplication().getSharedPreferences("connection_diagnostics",0).edit().clear().commit();
            LocalOperationLog.clear();
        }
    }
    @Test public void routeCardOpensIndependentSelectionPage() {
        try(ActivityController<MainActivity> c=Robolectric.buildActivity(MainActivity.class).setup()){c.get().getWindow().getDecorView().findViewWithTag("home_route_selector").performClick();Dialog dialog=ShadowDialog.getLatestDialog();assertNotNull(dialog);assertTrue(allText(dialog.getWindow().getDecorView()).contains("切换线路"));java.util.ArrayList<View> links=new java.util.ArrayList<>();dialog.getWindow().getDecorView().findViewsWithText(links,"全部线路",View.FIND_VIEWS_WITH_TEXT);assertEquals(1,links.size());links.get(0).performClick();assertEquals(RoutesActivity.class.getName(),shadowOf(c.get()).getNextStartedActivity().getComponent().getClassName());}
    }

    @Test public void storeDoesNotOpenWhenVpnStatusHasNoReadyTunnel() throws Exception {
        setStatus(TunnelService.Phase.CONNECTED, "coc");
        android.content.Intent tools = new android.content.Intent().putExtra("tab", 2);
        try (ActivityController<MainActivity> controller = Robolectric.buildActivity(MainActivity.class, tools).setup()) {
            MainActivity activity = controller.get();
            View decor = activity.getWindow().getDecorView();
            decor.findViewWithTag("sc_store_card").performClick();
            Dialog dialog = ShadowDialog.getLatestDialog();
            View popup = dialog.getWindow().getDecorView();
            assertTrue(allText(popup).contains("检查网络中"));
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(5));
            assertTrue(allText(popup).contains("尚未连接到节点"));
            assertTrue(dialog.isShowing());
            assertNull(shadowOf(activity).getNextStartedActivity());
            java.util.ArrayList<View> buttons = new java.util.ArrayList<>();
            popup.findViewsWithText(buttons, "返回", View.FIND_VIEWS_WITH_TEXT);
            assertEquals(1, buttons.size());
            buttons.get(0).performClick();
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(160));
            assertFalse(dialog.isShowing());
            assertNotNull(decor.findViewWithTag("sc_store_card"));
        }
    }

    @Test public void fullscreenStoreBackUsesOnlyWebHistoryAndLeftArrowExits() throws Exception {
        try (ActivityController<ScStoreActivity> controller = Robolectric.buildActivity(ScStoreActivity.class).setup()) {
            ScStoreActivity activity = controller.get();
            View decor = activity.getWindow().getDecorView();
            View fullscreen = describedView(decor, "全屏浏览");
            View exit = describedView(decor, "返回小工具");
            java.lang.reflect.Field browserField = ScStoreActivity.class.getDeclaredField("browser");
            browserField.setAccessible(true);
            android.webkit.WebView page = new android.webkit.WebView(activity);
            browserField.set(activity, page);
            try {
                page.loadUrl(ScStorePage.HOME);
                fullscreen.performClick();
                assertEquals("退出全屏", fullscreen.getContentDescription().toString());
                shadowOf(page).setCanGoBack(true);
                activity.onBackPressed();
                assertEquals(1, shadowOf(page).getGoBackInvocations());
                assertSame(page, browserField.get(activity));
                assertEquals("退出全屏", fullscreen.getContentDescription().toString());
                shadowOf(page).setCanGoBack(false);
                activity.onBackPressed();
                assertEquals(1, shadowOf(page).getGoBackInvocations());
                assertFalse(activity.isFinishing());
                assertEquals("退出全屏", fullscreen.getContentDescription().toString());
                fullscreen.performClick();
                assertEquals("全屏浏览", fullscreen.getContentDescription().toString());
                assertSame(page, browserField.get(activity));
                assertEquals(ScStorePage.HOME, shadowOf(page).getLastLoadedUrl());
                activity.onBackPressed();
                assertFalse(activity.isFinishing());
                exit.performClick();
                assertTrue(activity.isFinishing());
            } finally {
                browserField.set(activity, null);
                page.destroy();
            }
        }
    }

    @Test public void fullscreenStoreCoversTheCutoutAndRestoresSafeInsetsOnExit() {
        try (ActivityController<ScStoreActivity> controller = Robolectric.buildActivity(ScStoreActivity.class).setup()) {
            ScStoreActivity activity = controller.get();
            ViewGroup content = activity.findViewById(android.R.id.content);
            View root = content.getChildAt(0);
            int middle = activity.getWindowManager().getCurrentWindowMetrics().getBounds().width() / 2;
            android.view.WindowInsets centered = storeCutout(new android.graphics.Rect(middle - 12, 0, middle + 12, 42));
            root.dispatchApplyWindowInsets(centered);
            assertEquals(42, root.getPaddingTop());
            describedView(root, "全屏浏览").performClick();
            root.dispatchApplyWindowInsets(centered);
            assertEquals(0, root.getPaddingTop());
            assertEquals(View.GONE,root.findViewWithTag("sc_store_header").getVisibility());
            root.dispatchApplyWindowInsets(storeCutout(new android.graphics.Rect(15, 0, 45, 42)));
            assertEquals(0, root.getPaddingTop());
            describedView(root, "退出全屏").performClick();
            root.dispatchApplyWindowInsets(centered);
            assertEquals(42, root.getPaddingTop());
            assertEquals(View.VISIBLE,root.findViewWithTag("sc_store_header").getVisibility());
        }
    }

    private android.view.WindowInsets storeCutout(android.graphics.Rect bounds) {
        int type = android.view.WindowInsets.Type.displayCutout();
        android.graphics.Insets safe = android.graphics.Insets.of(0, bounds.bottom, 0, 0);
        android.view.DisplayCutout cutout = new android.view.DisplayCutout(
                safe, null, bounds, null, null);
        return new android.view.WindowInsets.Builder()
                .setDisplayCutout(cutout).setInsets(type, safe).setVisible(type, true).build();
    }

    private View describedView(View root, String description) {
        java.util.ArrayList<View> result = new java.util.ArrayList<>();
        root.findViewsWithText(result, description, View.FIND_VIEWS_WITH_CONTENT_DESCRIPTION);
        assertEquals(1, result.size());
        return result.get(0);
    }

    @Test public void narrowAndLargeFontHomeKeepsFourNavigationEntries() {
        for (int width:new int[]{320,393}) for (float scale:new float[]{1f,2f}) {
            RuntimeEnvironment.setQualifiers("w"+width+"dp-h852dp");
            Configuration config=RuntimeEnvironment.getApplication().getResources().getConfiguration();
            config.fontScale=scale;
            RuntimeEnvironment.getApplication().getResources().updateConfiguration(config,null);
            try (ActivityController<MainActivity> controller=Robolectric.buildActivity(MainActivity.class).setup()) {
                View decor=controller.get().getWindow().getDecorView();
                decor.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(852,View.MeasureSpec.EXACTLY));
                decor.layout(0,0,width,852);
                for (int i=0;i<4;i++) assertNotNull(decor.findViewWithTag("nav_"+i));
                assertTrue(decor.findViewWithTag("home_route_selector").getMeasuredHeight()>=32);
            }
        }
    }
    private String allText(View view) {
        StringBuilder result=new StringBuilder();
        if (view instanceof TextView) result.append(((TextView)view).getText());
        if (view instanceof ViewGroup) {
            ViewGroup group=(ViewGroup)view;
            for (int i=0;i<group.getChildCount();i++) result.append(allText(group.getChildAt(i)));
        }
        return result.toString();
    }
}
