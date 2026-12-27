package cn.xiaoduola.gameboost;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.Looper;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.TextView;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowAlertDialog;
import org.robolectric.shadows.ShadowSettings;
import org.robolectric.util.ReflectionHelpers;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public final class FloatingOverlayTest {
    private Context context;
    @Before public void reset() {
        context=RuntimeEnvironment.getApplication();
        StartupSettings.preferences(context).edit().clear().commit();
        RuntimeEnvironment.setQualifiers("w393dp-h852dp-mdpi");
        ShadowSettings.setCanDrawOverlays(true);
    }
    private static final class Controls implements FloatingOverlayManager.Controls {
        boolean running=true,warning,allowGames=true;
        int switches,ends,networkChecks,reports;
        GameTrafficDiagnostics.Status business;
        @Override public GameTrafficDiagnostics.Status gameStatus(){return business;}
        @Override public boolean recordGameIssue(){reports++;return true;}
        boolean detectNetwork;
        NetworkRecovery.Status network=NetworkRecovery.Status.NORMAL;
        java.util.List<GameCatalog.Game> games = java.util.Collections.emptyList();
        GameCatalog.Game foreground;
        final long started=SystemClock.elapsedRealtime();
        @Override public FloatingOverlayManager.State state() {
            return new FloatingOverlayManager.State(running,started,"印度尼西亚","不死鸟护航 · 已切备选中转",warning,network);
        }
        @Override public boolean networkCheckAvailable() { return detectNetwork; }
        @Override public void checkNetwork() { networkChecks++; }
        @Override public void switchNode() { switches++; }
        @Override public void endGame() { ends++; running=false; }
        @Override public java.util.List<GameCatalog.Game> switchableGames() { return games; }
        @Override public boolean canSwitchGames() { return allowGames && !games.isEmpty(); }
        @Override public GameCatalog.Game foregroundGame() { return foreground; }
        @Override public boolean switchGame(GameCatalog.Game game) { foreground = game; return true; }
    }
    private FrameLayout root(FloatingOverlayManager manager) {
        FrameLayout root=ReflectionHelpers.getField(manager,"root");
        assertNotNull("overlay must attach after permission",root); return root;
    }
    private void refresh(FloatingOverlayManager manager) { manager.refresh(); shadowOf(Looper.getMainLooper()).idle(); }

    @Test public void overlayPermissionAlreadyGrantedNeedsNoOtherGuide() {
        AtomicInteger launches=new AtomicInteger();
        try (var controller=Robolectric.buildActivity(Activity.class).setup()) {
            new OverlayPermissionGuide(controller.get(),false,launches::incrementAndGet).start();
            assertEquals(1,launches.get());
            assertNull(shadowOf(controller.get()).getNextStartedActivityForResult());
            assertTrue(StartupSettings.googleBilling(context));
        }
    }

    @Test public void optionalPermissionGuideCanSkipOnceAndStillLaunchGame() {
        ShadowSettings.setCanDrawOverlays(false);
        AtomicInteger launches=new AtomicInteger();
        try (var controller=Robolectric.buildActivity(Activity.class).setup()) {
            OverlayPermissionGuide guide=new OverlayPermissionGuide(controller.get(),false,launches::incrementAndGet);
            guide.start();
            assertEquals(0,launches.get());
            ShadowAlertDialog.getLatestAlertDialog().getButton(AlertDialog.BUTTON_NEGATIVE).performClick();
            shadowOf(Looper.getMainLooper()).idle();
            assertEquals(1,launches.get());
            new OverlayPermissionGuide(controller.get(),false,launches::incrementAndGet).start();
            assertEquals(2,launches.get());
        }
    }
    @Test public void disabledOverlaySkipsPermissionGuideAndContinuesGameLaunch() {
        StartupSettings.setFloatingOverlay(context,false);
        ShadowSettings.setCanDrawOverlays(false);
        AtomicInteger launches=new AtomicInteger();
        try (var controller=Robolectric.buildActivity(Activity.class).setup()) {
            new OverlayPermissionGuide(controller.get(),false,launches::incrementAndGet).start();
            assertEquals(1,launches.get());
            assertFalse(StartupSettings.preferences(context).getBoolean("overlay_permission_asked",false));
            assertNull(shadowOf(controller.get()).getNextStartedActivityForResult());
        }
    }
    @Test public void permissionGuideWaitsForActualSettingsGrant() {
        ShadowSettings.setCanDrawOverlays(false);
        AtomicInteger launches=new AtomicInteger();
        try (var controller=Robolectric.buildActivity(Activity.class).setup()) {
            Activity activity=controller.get();
            OverlayPermissionGuide guide=new OverlayPermissionGuide(activity,false,launches::incrementAndGet);
            guide.start();
            ShadowAlertDialog.getLatestAlertDialog().getButton(AlertDialog.BUTTON_POSITIVE).performClick();
            shadowOf(Looper.getMainLooper()).idle();
            assertEquals(103,shadowOf(activity).getNextStartedActivityForResult().requestCode);
            assertEquals(0,launches.get()); ShadowSettings.setCanDrawOverlays(true); guide.result(103);
            assertEquals(1,launches.get());
            assertFalse(guide.result(999));
            guide.result(103); assertEquals(1,launches.get());
        }
    }

    @Test public void gameIndicatorAndManualMarkAreIndependentOfTunnelAndSafeInLandscape(){
        RuntimeEnvironment.setQualifiers("w852dp-h393dp-land-mdpi");
        Controls controls=new Controls();controls.detectNetwork=true;
        controls.business=new GameTrafficDiagnostics.Status("stalled","游戏回包中断",true);
        try(var manager=new FloatingOverlayManager(context,controls)){
            manager.start();
            var view=root(manager);view.findViewWithTag("overlay_bubble").performClick();
            TextView marker=view.findViewWithTag("overlay_mark_game");
            TextView business=view.findViewWithTag("overlay_game_status");
            TextView route=view.findViewWithTag("overlay_connection");
            assertEquals("游戏回包中断",business.getText().toString());
            int alert=business.getCurrentTextColor();
            assertEquals(ThemePalette.mix(ThemePalette.ERROR,ThemePalette.current().text,.22f),alert);
            assertTrue(android.graphics.Color.red(alert)>android.graphics.Color.green(alert));
            assertEquals(android.graphics.text.LineBreaker.BREAK_STRATEGY_BALANCED,route.getBreakStrategy());
            assertFalse(route.getText().toString().contains("稳定"));
            marker.performClick();marker.performClick();
            assertEquals(1,controls.reports);assertEquals(0,controls.ends);assertEquals(0,controls.switches);
            assertEquals("已记录",marker.getText().toString());
            controls.business=new GameTrafficDiagnostics.Status("gap","游戏收发数据缺失",false);
            refresh(manager);assertEquals("游戏收发数据缺失",business.getText().toString());
        }
    }

    @Test public void repairUsesOrangeAndShowsOnlyTheConfirmedNetworkMode() {
        Controls controls=new Controls();
        controls.detectNetwork=true;
        controls.network=new NetworkRecovery.Status(NetworkRecovery.Stage.RECOVERING,0);
        try (FloatingOverlayManager manager=new FloatingOverlayManager(context,controls)) {
            manager.start();
            FrameLayout view=root(manager);
            view.findViewWithTag("overlay_bubble").performClick();
            TextView message=view.findViewWithTag("overlay_connection");
            TextView mode=view.findViewWithTag("overlay_network_mode");
            assertEquals("线路异常 · 正在恢复",message.getText().toString());
            assertEquals(ThemePalette.WARNING,message.getCurrentTextColor());
            assertEquals("暂无可用通道",mode.getText().toString());
            TextView currentNetwork=view.findViewWithTag("overlay_detect_network");
            assertEquals("当前网络",currentNetwork.getText().toString());
            currentNetwork.performClick();
            assertEquals(1,controls.networkChecks);

            controls.network=new NetworkRecovery.Status(NetworkRecovery.Stage.VERIFY_CELL,NetworkRecovery.CELL);
            refresh(manager);
            assertEquals("已切至移动数据 · 正在验证",message.getText().toString());
            assertEquals("单通道 · 移动数据",mode.getText().toString());
            controls.network=new NetworkRecovery.Status(NetworkRecovery.Stage.NORMAL,NetworkRecovery.BOTH);
            refresh(manager);
            assertEquals("不死鸟护航 · 已切备选中转",message.getText().toString());
            assertEquals(ThemePalette.current().accent,message.getCurrentTextColor());
            assertEquals("双通道 · Wi-Fi + 移动数据",mode.getText().toString());

            WindowManager.LayoutParams frame=ReflectionHelpers.getField(manager,"params");
            view.measure(View.MeasureSpec.makeMeasureSpec(frame.width,View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(frame.height,View.MeasureSpec.EXACTLY));
            view.layout(0,0,frame.width,frame.height);
            View channelDot=view.findViewWithTag("overlay_channel_dot");
            View networkDot=view.findViewWithTag("overlay_network_dot");
            assertTrue(channelDot.getWidth()>0);
            int[] upper=new int[2], lower=new int[2];
            channelDot.getLocationInWindow(upper);
            networkDot.getLocationInWindow(lower);
            assertEquals(upper[0],lower[0]);
            assertTrue(lower[1]>upper[1]);
        }
    }

    @Test public void gameSwitcherOnlyAppearsForMultipleGamesAndKeepsTheOverlay() {
        Controls controls = new Controls();
        try (FloatingOverlayManager manager = new FloatingOverlayManager(context, controls)) {
            manager.start();
            assertNull(root(manager).findViewWithTag("overlay_switch_game"));
        }
        GameCatalog.Game primary = GameCatalog.ALL[0];
        GameCatalog.Game boom = GameCatalog.find("boombeach");
        var installed = new android.content.pm.PackageInfo();
        installed.packageName = boom.packageName;
        installed.applicationInfo = new android.content.pm.ApplicationInfo();
        installed.applicationInfo.packageName = boom.packageName;
        installed.applicationInfo.enabled = true;
        shadowOf(context.getPackageManager()).installPackage(installed);
        controls.games = java.util.List.of(primary, boom);
        controls.foreground = primary;
        try (FloatingOverlayManager manager = new FloatingOverlayManager(context, controls)) {
            manager.start();
            FrameLayout view = root(manager);
            view.findViewWithTag("overlay_bubble").performClick();
            View statusTab = view.findViewWithTag("overlay_status_tab");
            View gamesTab = view.findViewWithTag("overlay_switch_game");
            View statusPage = view.findViewWithTag("overlay_status_page");
            View gamesPage = view.findViewWithTag("overlay_game_choices");
            assertTrue(statusTab.isSelected());
            gamesTab.performClick();
            assertTrue(gamesTab.isSelected());
            assertEquals(View.GONE, statusPage.getVisibility());
            assertEquals(View.VISIBLE, gamesPage.getVisibility());
            FrameLayout icon = view.findViewWithTag("overlay_game_" + boom.id);
            assertTrue(icon.getChildAt(0) instanceof GameIconView);
            assertEquals(boom.name, icon.getContentDescription());
            assertTrue(view.findViewWithTag("overlay_game_" + primary.id).isSelected());

            statusTab.performClick();
            assertEquals(View.VISIBLE, statusPage.getVisibility());
            assertEquals(View.GONE, gamesPage.getVisibility());
            gamesTab.performClick();
            controls.warning = true;
            refresh(manager);
            assertTrue(statusTab.isSelected());
            assertEquals(View.VISIBLE, view.findViewWithTag("overlay_warning").getVisibility());
            controls.warning = false;
            refresh(manager);

            gamesTab.performClick();
            controls.allowGames = false;
            refresh(manager);
            assertEquals(View.GONE, view.findViewWithTag("overlay_game_tabs").getVisibility());
            assertEquals(View.VISIBLE, statusPage.getVisibility());
            controls.allowGames = true;
            refresh(manager);
            gamesTab.performClick();
            view.findViewWithTag("overlay_game_" + boom.id).performClick();
            assertSame(boom, controls.foreground);
            assertTrue(controls.running);
            assertEquals(0, controls.ends);
            assertSame(view, root(manager));
        }
    }

    @Test public void overlayRendersWithoutTheStartupBillingControl() {
        Controls controls=new Controls();
        try (FloatingOverlayManager manager=new FloatingOverlayManager(context,controls)) {
            manager.start(); FrameLayout view=root(manager);
            view.findViewWithTag("overlay_bubble").performClick();
            assertNull(view.findViewWithTag("overlay_billing"));
            assertNotNull(view.findViewWithTag("overlay_start_game"));
            refresh(manager);
            assertSame(view,root(manager));
        }
    }
    @Test public void maintenanceOpensOnceSnoozesThenReappearsAndSwitchHasExplicitAction() {
        Controls controls=new Controls();
        try (FloatingOverlayManager manager=new FloatingOverlayManager(context,controls)) {
            manager.start(); FrameLayout view=root(manager); controls.warning=true; refresh(manager);
            assertEquals(View.VISIBLE,view.findViewWithTag("overlay_panel").getVisibility());
            assertEquals(View.VISIBLE,view.findViewWithTag("overlay_warning").getVisibility());
            view.findViewWithTag("overlay_ack").performClick();
            refresh(manager); assertEquals(View.GONE,view.findViewWithTag("overlay_panel").getVisibility());
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(59));
            assertEquals(View.GONE,view.findViewWithTag("overlay_panel").getVisibility());
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(2));
            assertEquals(View.VISIBLE,view.findViewWithTag("overlay_panel").getVisibility());
            assertEquals(0,controls.switches); view.findViewWithTag("overlay_switch_node").performClick();
            assertEquals(1,controls.switches);
            controls.warning=false; refresh(manager);
            assertEquals(View.GONE,view.findViewWithTag("overlay_warning").getVisibility());
        }
    }
    @Test public void dragClampsSnapsOutsideTapCollapsesAndStopRemovesOverlay() {
        Controls controls=new Controls();
        FloatingOverlayManager manager=new FloatingOverlayManager(context,controls);
        try {
            manager.start(); FrameLayout view=root(manager); View ball=view.findViewWithTag("overlay_bubble");
            long now=SystemClock.uptimeMillis();
            for (MotionEvent event:new MotionEvent[]{
                    MotionEvent.obtain(now,now,MotionEvent.ACTION_DOWN,350,250,0),
                    MotionEvent.obtain(now,now+10,MotionEvent.ACTION_MOVE,-500,-500,0),
                    MotionEvent.obtain(now,now+20,MotionEvent.ACTION_UP,-500,-500,0)}) {
                ball.dispatchTouchEvent(event); event.recycle();
            }
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(300));
            WindowManager.LayoutParams params=ReflectionHelpers.getField(manager,"params");
            assertTrue(params.x>=0); assertTrue(params.y>=0); assertTrue(params.x<30);
            ball.performClick(); assertEquals(View.VISIBLE,view.findViewWithTag("overlay_panel").getVisibility());
            MotionEvent outside=MotionEvent.obtain(now,now,MotionEvent.ACTION_OUTSIDE,0,0,0);
            view.dispatchTouchEvent(outside); outside.recycle();
            assertEquals(View.GONE,view.findViewWithTag("overlay_panel").getVisibility());
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(3400));
            assertEquals(.35f,view.getAlpha(),.01f);
            assertEquals(16,params.width);
            controls.running=false; refresh(manager);
            assertNull(ReflectionHelpers.getField(manager,"root")); assertFalse(view.isAttachedToWindow());
        } finally { manager.close(); }
    }
    @Test public void permissionLossRemovesWindowAndGrantRestoresItWithoutStoppingSession() {
        Controls controls=new Controls();
        try (FloatingOverlayManager manager=new FloatingOverlayManager(context,controls)) {
            manager.start(); FrameLayout before=root(manager);
            ShadowSettings.setCanDrawOverlays(false); refresh(manager);
            assertFalse(before.isAttachedToWindow()); assertTrue(controls.running);
            ShadowSettings.setCanDrawOverlays(true); refresh(manager);
            assertNotSame(before,root(manager));
        }
    }
    @Test public void preferenceSwitchReattachesAndRemovesOverlayDuringTheSameSession() {
        Controls controls=new Controls();
        StartupSettings.setFloatingOverlay(context,false);
        try (FloatingOverlayManager manager=new FloatingOverlayManager(context,controls)) {
            manager.start();
            manager.gameEntered();
            assertNull(ReflectionHelpers.getField(manager,"root"));
            assertNull(ReflectionHelpers.getField(manager,"entry"));

            StartupSettings.setFloatingOverlay(context,true);
            shadowOf(Looper.getMainLooper()).idle();
            FrameLayout first=root(manager);
            first.findViewWithTag("overlay_bubble").performClick();
            assertEquals(View.VISIBLE,first.findViewWithTag("overlay_panel").getVisibility());

            StartupSettings.setFloatingOverlay(context,false);
            shadowOf(Looper.getMainLooper()).idle();
            assertNull(ReflectionHelpers.getField(manager,"root"));
            assertFalse(first.isAttachedToWindow());
            assertTrue(controls.running);
            assertEquals(0,controls.ends);

            StartupSettings.setFloatingOverlay(context,true);
            shadowOf(Looper.getMainLooper()).idle();
            FrameLayout restored=root(manager);
            assertNotSame(first,restored);
            assertEquals(View.GONE,restored.findViewWithTag("overlay_panel").getVisibility());
        }
    }
    @Test public void endGameRequiresSecondTapWithinThreeSecondsAndRemovesWindow() {
        Controls controls=new Controls();
        try (FloatingOverlayManager manager=new FloatingOverlayManager(context,controls)) {
            manager.start(); FrameLayout view=root(manager);
            view.findViewWithTag("overlay_bubble").performClick();
            TextView end=view.findViewWithTag("overlay_end_game");
            end.performClick(); assertEquals(0,controls.ends);
            assertEquals(context.getString(R.string.overlay_end_confirm),end.getText().toString());
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(3100));
            assertEquals(context.getString(R.string.overlay_end_game),end.getText().toString());
            end.performClick(); assertEquals(0,controls.ends);
            end.performClick(); assertEquals(1,controls.ends);
            assertFalse(view.isAttachedToWindow());
        }
    }
    @Test public void idleHandleFitsBothEdgesAndPhoenixChangeWakesIt() {
        for (boolean right:new boolean[]{false,true}) {
            StartupSettings.preferences(context).edit().putBoolean("overlay_dock_right",right).commit();
            Controls controls=new Controls();
            try (FloatingOverlayManager manager=new FloatingOverlayManager(context,controls)) {
                manager.start(); FrameLayout view=root(manager);
                shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(2900));
                WindowManager.LayoutParams params=ReflectionHelpers.getField(manager,"params");
                assertEquals(16,params.width); assertEquals(.35f,view.getAlpha(),.01f);
                View ball=view.findViewWithTag("overlay_bubble"); ball.performClick();
                shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(300));
                assertEquals(1f,view.getAlpha(),.01f);
                assertEquals(View.VISIBLE,view.findViewWithTag("overlay_panel").getVisibility());
                view.findViewWithTag("overlay_collapse").performClick();
                ReflectionHelpers.setField(manager,"lastConnection","双通道稳定");
                refresh(manager);
                assertEquals(View.VISIBLE,view.findViewWithTag("overlay_panel").getVisibility());
            }
        }
    }
    @Test public void durationUsesElapsedTimeAndPanelFitsPortraitLandscapeAndLargeFonts() throws Exception {
        assertEquals("00:25:18",FloatingOverlayManager.duration(1518000,0));
        assertEquals("00:00:00",FloatingOverlayManager.duration(1000,2000));
        for (int width:new int[]{320,393,760}) for (float scale:new float[]{1,2}) {
            RuntimeEnvironment.setQualifiers("w"+width+"dp-h"+(width==760?360:852)+"dp-mdpi");
            Configuration configuration=context.getResources().getConfiguration(); configuration.fontScale=scale;
            context.getResources().updateConfiguration(configuration,null);
            Controls controls=new Controls(); controls.warning=true;
            try (FloatingOverlayManager manager=new FloatingOverlayManager(context,controls)) {
                manager.start(); FrameLayout view=root(manager);
                WindowManager.LayoutParams params=ReflectionHelpers.getField(manager,"params");
                assertTrue(params.width<=width); assertTrue(params.height<=(width==760?360:852));
                view.measure(View.MeasureSpec.makeMeasureSpec(params.width,View.MeasureSpec.EXACTLY),
                        View.MeasureSpec.makeMeasureSpec(params.height,View.MeasureSpec.EXACTLY));
                view.layout(0,0,params.width,params.height);
                assertTrue(((TextView)view.findViewWithTag("overlay_status")).getText().toString().contains("印度尼西亚"));
                String folder=System.getProperty("gb.qa.output");
                if (folder!=null) {
                    Bitmap bitmap=Bitmap.createBitmap(params.width,params.height,Bitmap.Config.ARGB_8888);
                    NativeRender.draw(view,new Canvas(bitmap));
                    try (var file=new java.io.FileOutputStream(new java.io.File(folder,"overlay-"+width+"-font"+scale+".png"))) {
                        bitmap.compress(Bitmap.CompressFormat.PNG,100,file);
                    }
                    bitmap.recycle();
                }
                controls.warning=false; refresh(manager);
                params=ReflectionHelpers.getField(manager,"params");
                view.measure(View.MeasureSpec.makeMeasureSpec(params.width,View.MeasureSpec.EXACTLY),
                        View.MeasureSpec.makeMeasureSpec(params.height,View.MeasureSpec.EXACTLY));
                view.layout(0,0,params.width,params.height);
                if (folder!=null) {
                    Bitmap bitmap=Bitmap.createBitmap(params.width,params.height,Bitmap.Config.ARGB_8888);
                    NativeRender.draw(view,new Canvas(bitmap));
                    try (var file=new java.io.FileOutputStream(new java.io.File(folder,"overlay-stable-"+width+"-font"+scale+".png"))) {
                        bitmap.compress(Bitmap.CompressFormat.PNG,100,file);
                    }
                    bitmap.recycle();
                }
            }
        }
    }
}
