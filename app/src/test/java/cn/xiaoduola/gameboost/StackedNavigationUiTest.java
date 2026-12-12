package cn.xiaoduola.gameboost;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.graphics.*;
import android.transition.*;
import android.view.*;
import android.widget.FrameLayout;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.util.ReflectionHelpers;
import static org.junit.Assert.*;

/** Navigation must delegate secondary transitions instead of simulating a window animation. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=35,qualifiers="w393dp-h852dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class StackedNavigationUiTest {
    @Before public void before(){motion(true);}
    @After public void after(){motion(true);}
    private void motion(boolean on){ReflectionHelpers.setStaticField(ValueAnimator.class,"sDurationScale",on?1f:0f);}
    private void layout(View v){v.measure(View.MeasureSpec.makeMeasureSpec(393,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(852,View.MeasureSpec.EXACTLY));v.layout(0,0,393,852);}
    private void clean(View v){assertEquals(0,v.getTranslationX(),0);assertEquals(0,v.getTranslationY(),0);assertEquals(1,v.getScaleX(),0);assertEquals(1,v.getScaleY(),0);assertEquals(1,v.getAlpha(),0);}
    public static class RecordingActivity extends Activity {
        int pendingOverrides,windowOverrides;
        @Override public void overridePendingTransition(int enter,int exit){pendingOverrides++;super.overridePendingTransition(enter,exit);}
        @Override public void overrideActivityTransition(int type,int enter,int exit,int background){windowOverrides++;super.overrideActivityTransition(type,enter,exit,background);}
    }
    @Test public void windowPolicyDoesNotOverrideThemeOrSystemAnimations(){
        for(boolean on:new boolean[]{true,false})try(var c=Robolectric.buildActivity(RecordingActivity.class).setup()){
            motion(on);RecordingActivity a=c.get();a.getWindow().setWindowAnimations(12345);int pending=a.pendingOverrides,window=a.windowOverrides;UiMotion.prepare(a);UiMotion.closed(a);assertEquals(12345,a.getWindow().getAttributes().windowAnimations);assertEquals(pending,a.pendingOverrides);assertEquals(window,a.windowOverrides);
        }
    }
    @Test public void systemAnimationScaleDoesNotInstallPrivateWindowTiming(){
        try(var c=Robolectric.buildActivity(RecordingActivity.class).setup()){
            RecordingActivity a=c.get();a.getWindow().setWindowAnimations(12345);int n=a.pendingOverrides;for(float scale:new float[]{0,.5f,1,2}){ReflectionHelpers.setStaticField(ValueAnimator.class,"sDurationScale",scale);UiMotion.prepare(a);UiMotion.closed(a);assertEquals(n,a.pendingOverrides);assertEquals(12345,a.getWindow().getAttributes().windowAnimations);}
        }
    }
    @Test public void inlinePagesUseTheUnmodifiedFrameworkAutoTransitionBothWays(){
        try(var c=Robolectric.buildActivity(Activity.class).setup().visible()){
            PageTransitionHost h=new PageTransitionHost(c.get());c.get().setContentView(h);View a=new FrameLayout(c.get()),b=new FrameLayout(c.get());h.show(a,0);layout(h);
            for(boolean push:new boolean[]{true,false}){
                if(push)h.push(b);else h.pop(a);Transition transition=ReflectionHelpers.getField(h,"systemTransition");Transition expected=new AutoTransition();assertEquals(expected.getClass(),transition.getClass());assertEquals(expected.getDuration(),transition.getDuration());assertEquals(expected.getInterpolator(),transition.getInterpolator());assertNull(ReflectionHelpers.getField(h,"animator"));assertTrue(h.isTransitioning());View next=push?b:a;assertEquals(next,Scene.getCurrentScene(h).getSceneRoot().getChildAt(0));layout(h);h.getViewTreeObserver().dispatchOnPreDraw();h.finishTransition();assertFalse(h.isTransitioning());assertEquals(1,h.getChildCount());clean(a);clean(b);
            }
        }
    }
    @Test public void frameworkTransitionFinishesAndReleasesInputWithoutExplicitCleanup(){
        try(var c=Robolectric.buildActivity(Activity.class).setup().visible()){
            PageTransitionHost h=new PageTransitionHost(c.get());c.get().setContentView(h);View a=new FrameLayout(c.get()),b=new FrameLayout(c.get());h.show(a,0);layout(h);h.push(b);layout(h);h.getViewTreeObserver().dispatchOnPreDraw();
            for(int i=0;i<100;i++){org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(16));h.getViewTreeObserver().dispatchOnPreDraw();}
            assertFalse("Framework completion must unblock page input",h.isTransitioning());assertEquals(1,h.getChildCount());clean(b);assertEquals(View.IMPORTANT_FOR_ACCESSIBILITY_AUTO,b.getImportantForAccessibility());
        }
    }
    @Test public void rapidNavigationAndResizeDoNotLeaveInvisibleOrBlockedPages(){
        try(var c=Robolectric.buildActivity(Activity.class).setup().visible()){
            PageTransitionHost h=new PageTransitionHost(c.get());c.get().setContentView(h);View a=new View(c.get()),b=new View(c.get()),d=new View(c.get());h.show(a,0);layout(h);h.push(b);h.pop(d);layout(h);h.getViewTreeObserver().dispatchOnPreDraw();h.finishTransition();assertEquals(d,h.getChildAt(0));assertEquals(1,h.getChildCount());clean(a);clean(b);clean(d);assertFalse(h.isTransitioning());h.push(a);h.layout(0,0,500,700);assertFalse(h.isTransitioning());clean(a);clean(d);
        }
    }
    @Test public void reducedMotionAndDetachedHostsSwapImmediately(){
        try(var c=Robolectric.buildActivity(Activity.class).setup().visible()){
            PageTransitionHost h=new PageTransitionHost(c.get());c.get().setContentView(h);View a=new View(c.get()),b=new View(c.get());h.show(a,0);layout(h);motion(false);h.push(b);assertFalse(h.isTransitioning());assertEquals(1,h.getChildCount());h.pop(a);assertFalse(h.isTransitioning());clean(a);clean(b);motion(true);c.get().setContentView(new FrameLayout(c.get()));h.push(b);assertFalse(h.isTransitioning());assertEquals(b,h.getChildAt(0));
        }
    }
    @Test public void cancellingPendingFrameworkTransitionRestoresTheVisiblePage(){
        try(var c=Robolectric.buildActivity(Activity.class).setup().visible()){
            PageTransitionHost h=new PageTransitionHost(c.get());c.get().setContentView(h);View a=new View(c.get()),b=new View(c.get());h.show(a,0);layout(h);h.push(b);c.get().setContentView(new FrameLayout(c.get()));assertFalse(h.isTransitioning());clean(a);clean(b);assertEquals(1,h.getChildCount());assertEquals(b,h.getChildAt(0));
        }
    }
    @Test public void windowResumeDoesNotAddAnotherAnimation(){
        try(var c=Robolectric.buildActivity(Activity.class).setup()){
            View v=c.get().getWindow().getDecorView();v.setAlpha(.3f);v.setTranslationX(14);v.setTranslationY(8);UiMotion.windowResumed(c.get());clean(v);assertNull(v.getAnimation());
        }
    }
    @Test public void hostCanvasRemainsOpaqueDuringFrameworkHandoff(){
        try(var c=Robolectric.buildActivity(Activity.class).setup().visible()){
            PageTransitionHost h=new PageTransitionHost(c.get());c.get().setContentView(h);h.show(new View(c.get()),0);layout(h);h.push(new View(c.get()));layout(h);Bitmap b=Bitmap.createBitmap(393,852,Bitmap.Config.ARGB_8888);NativeRender.draw(h,new Canvas(b));assertEquals(255,Color.alpha(b.getPixel(200,400)));b.recycle();h.finishTransition();
        }
    }
}
