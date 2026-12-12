package cn.xiaoduola.gameboost;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.graphics.*;
import android.os.Looper;
import android.view.View;
import android.widget.FrameLayout;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.util.ReflectionHelpers;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35,qualifiers="w393dp-h852dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class LaunchSplashTransitionTest {
    @After public void reset(){ReflectionHelpers.setStaticField(ValueAnimator.class,"sDurationScale",1f);}
    private void draw(View view){view.measure(View.MeasureSpec.makeMeasureSpec(393,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(852,View.MeasureSpec.EXACTLY));view.layout(0,0,393,852);Bitmap frame=Bitmap.createBitmap(393,852,Bitmap.Config.ARGB_8888);NativeRender.draw(view,new Canvas(frame));frame.recycle();shadowOf(Looper.getMainLooper()).idle();}
    @Test public void systemAndContentReadinessStartOneTimerAndOneMotion(){
        ReflectionHelpers.setStaticField(ValueAnimator.class,"sDurationScale",1f);
        try(var activity=Robolectric.buildActivity(Activity.class).setup()){
            FrameLayout host=new FrameLayout(activity.get()),home=new FrameLayout(activity.get());activity.get().setContentView(host);host.addView(home,new FrameLayout.LayoutParams(-1,-1));LaunchSplashView splash=new LaunchSplashView(activity.get());AtomicInteger done=new AtomicInteger();
            LaunchSplashTransition handoff=new LaunchSplashTransition(home,splash,true,done::incrementAndGet);host.addView(splash,new FrameLayout.LayoutParams(-1,-1));draw(host);
            assertNull(ReflectionHelpers.getField(splash,"animator"));handoff.systemReady();ValueAnimator motion=ReflectionHelpers.getField(splash,"animator");assertNotNull(motion);
            // Probe on the same message clock as the handoff. Animation frame callbacks can
            // advance Robolectric's clock while an outer idleFor call is processing frames.
            AtomicInteger probes=new AtomicInteger();
            splash.postDelayed(()->{assertFalse(ReflectionHelpers.getField(handoff,"exiting"));handoff.systemReady();assertSame(motion,ReflectionHelpers.getField(splash,"animator"));probes.incrementAndGet();},800);
            splash.postDelayed(()->{assertTrue(ReflectionHelpers.getField(handoff,"exiting"));assertNull(ReflectionHelpers.getField(splash,"animator"));probes.incrementAndGet();},1600);
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(2300));assertEquals(2,probes.get());assertEquals(1,done.get());assertNull(splash.getParent());assertEquals(0,home.getTranslationX(),0);assertEquals(1,home.getAlpha(),0);handoff.close();assertEquals(1,done.get());
        }
    }
    @Test public void missingContentDoesNotStartAndBackgroundCancellationNeverReplays(){
        ReflectionHelpers.setStaticField(ValueAnimator.class,"sDurationScale",1f);
        try(var activity=Robolectric.buildActivity(Activity.class).setup()){
            FrameLayout host=new FrameLayout(activity.get()),home=new FrameLayout(activity.get());activity.get().setContentView(host);host.addView(home);LaunchSplashView splash=new LaunchSplashView(activity.get());AtomicInteger done=new AtomicInteger();LaunchSplashTransition handoff=new LaunchSplashTransition(home,splash,true,done::incrementAndGet);host.addView(splash);
            handoff.systemReady();assertFalse(ReflectionHelpers.getField(handoff,"started"));handoff.close();draw(host);handoff.systemReady();shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(5));assertEquals(1,done.get());assertNull(splash.getParent());assertFalse(ReflectionHelpers.getField(handoff,"started"));
        }
    }
    @Test public void reducedMotionAndLegacyHandoffLeaveNoTransformsOrPendingExit(){
        ReflectionHelpers.setStaticField(ValueAnimator.class,"sDurationScale",0f);
        try(var activity=Robolectric.buildActivity(Activity.class).setup()){
            FrameLayout host=new FrameLayout(activity.get()),home=new FrameLayout(activity.get());activity.get().setContentView(host);host.addView(home,new FrameLayout.LayoutParams(-1,-1));LaunchSplashView splash=new LaunchSplashView(activity.get());AtomicInteger done=new AtomicInteger();LaunchSplashTransition handoff=new LaunchSplashTransition(home,splash,false,done::incrementAndGet);host.addView(splash,new FrameLayout.LayoutParams(-1,-1));draw(host);
            assertNull(ReflectionHelpers.getField(splash,"animator"));shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(1500));assertEquals(1,done.get());assertNull(splash.getParent());assertEquals(0,home.getTranslationX(),0);assertEquals(1,home.getAlpha(),0);handoff.close();assertEquals(1,done.get());
        }
    }
    @Test public void cancellationDuringExitRestoresTheHomeBeforeReturning(){
        ReflectionHelpers.setStaticField(ValueAnimator.class,"sDurationScale",1f);
        try(var activity=Robolectric.buildActivity(Activity.class).setup()){
            FrameLayout host=new FrameLayout(activity.get()),home=new FrameLayout(activity.get());activity.get().setContentView(host);host.addView(home,new FrameLayout.LayoutParams(-1,-1));LaunchSplashView splash=new LaunchSplashView(activity.get());AtomicInteger done=new AtomicInteger();LaunchSplashTransition handoff=new LaunchSplashTransition(home,splash,false,done::incrementAndGet);host.addView(splash,new FrameLayout.LayoutParams(-1,-1));draw(host);shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(1500));assertTrue(ReflectionHelpers.getField(handoff,"exiting"));handoff.close();assertEquals(1,done.get());assertEquals(0,home.getTranslationX(),0);assertEquals(1,home.getAlpha(),0);shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(2));assertEquals(1,done.get());
        }
    }
}
