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
import android.widget.Switch;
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
        boolean running=true,warning,billing=true;
        int changes,switches,ends;
        final long started=SystemClock.elapsedRealtime();
        @Override public FloatingOverlayManager.State state() {
            return new FloatingOverlayManager.State(running,started,"印度尼西亚","不死鸟护航 · 已切备选中转",warning,billing);
        }
        @Override public void billing(boolean enabled) { billing=enabled; changes++; }
        @Override public void switchNode() { switches++; }
        @Override public void endGame() { ends++; running=false; }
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

    @Test public void billingSwitchCallsLiveControlWithoutRecreatingWindowAndPersistsDefault() {
        assertTrue(StartupSettings.googleBilling(context));
        Controls controls=new Controls();
        try (FloatingOverlayManager manager=new FloatingOverlayManager(context,controls)) {
            manager.start(); FrameLayout view=root(manager);
            view.findViewWithTag("overlay_bubble").performClick();
            Switch toggle=view.findViewWithTag("overlay_billing");
            assertTrue(toggle.isChecked()); toggle.setChecked(false);
            assertFalse(controls.billing); assertEquals(1,controls.changes);
            refresh(manager); assertSame(view,root(manager)); assertEquals(1,controls.changes);
            TunnelService.setGoogleBillingEnabled(context,false);
            assertFalse(StartupSettings.googleBilling(context));
            TunnelService.setGoogleBillingEnabled(context,true); assertTrue(StartupSettings.googleBilling(context));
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
