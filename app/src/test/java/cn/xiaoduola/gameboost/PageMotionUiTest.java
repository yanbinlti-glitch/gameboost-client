package cn.xiaoduola.gameboost;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.*;
import android.os.*;
import android.view.*;
import android.view.animation.PathInterpolator;
import android.widget.*;
import java.io.*;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicInteger;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.util.ReflectionHelpers;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class) @Config(sdk=35,qualifiers="w393dp-h852dp-mdpi") @GraphicsMode(GraphicsMode.Mode.NATIVE)
public class PageMotionUiTest {
    private Context context;
    @Before public void reset()throws Exception{
        context=RuntimeEnvironment.getApplication();context.getSharedPreferences("prototype",0).edit().clear().commit();context.getSharedPreferences("theme_palette",0).edit().clear().commit();ThemePalette.appearance(context,"light");
        ReflectionHelpers.setStaticField(ValueAnimator.class,"sDurationScale",0f);ReflectionHelpers.setStaticField(AccountClient.class,"cached",new JSONObject().put("account",new JSONObject().put("email","motion-fixture@example.com")));ReflectionHelpers.setStaticField(TunnelService.class,"snapshot",new TunnelService.Snapshot(TunnelService.Phase.IDLE,"","coc",41));
    }
    @After public void restore(){ReflectionHelpers.setStaticField(ValueAnimator.class,"sDurationScale",1f);ReflectionHelpers.setStaticField(AccountClient.class,"cached",new JSONObject());}
    private void layout(View root,int width,int height){root.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(height,View.MeasureSpec.EXACTLY));root.layout(0,0,width,height);}
    private void render(View root,String name)throws Exception{
        layout(root,393,852);new PaletteWidgets().apply(root);root.setAlpha(1);String folder=System.getProperty("gb.qa.output");if(folder==null)return;
        Bitmap b=Bitmap.createBitmap(393,852,Bitmap.Config.ARGB_8888);NativeRender.draw(root,new Canvas(b));try(FileOutputStream out=new FileOutputStream(new File(folder,"motion084-"+name+".png"))){b.compress(Bitmap.CompressFormat.PNG,100,out);}b.recycle();
    }
    private int count(View v,Class<?> type){int n=type.isInstance(v)?1:0;if(v instanceof ViewGroup g)for(int i=0;i<g.getChildCount();i++)n+=count(g.getChildAt(i),type);return n;}
    private void touch(View v,int action,float x,float y){long now=SystemClock.uptimeMillis();MotionEvent e=MotionEvent.obtain(now,now,action,x,y,0);v.dispatchTouchEvent(e);e.recycle();}
    private void progress(PageTransitionHost host,float value){ReflectionHelpers.callInstanceMethod(host,"applyProgress",ReflectionHelpers.ClassParameter.from(float.class,value));}
    @Test public void allFourMainTabsHaveNoRefreshGestureAndKeepNavigationStationary()throws Exception{
        try(var c=Robolectric.buildActivity(MainActivity.class).create().start()){
            View decor=c.get().getWindow().getDecorView();render(decor,"light-home");View nav=decor.findViewWithTag("bottom_nav");int bottom=nav.getBottom();
            for(int i=0;i<4;i++){decor.findViewWithTag("nav_"+i).performClick();render(decor,"tab"+i);assertEquals(0,count(decor,PullRefreshLayout.class));ElasticScrollView scroll=decor.findViewWithTag("page_scroll");View body=scroll.getChildAt(0);touch(scroll,MotionEvent.ACTION_DOWN,150,160);touch(scroll,MotionEvent.ACTION_MOVE,150,330);touch(scroll,MotionEvent.ACTION_UP,150,330);assertSame(scroll,decor.findViewWithTag("page_scroll"));assertSame(body,scroll.getChildAt(0));assertSame(nav,decor.findViewWithTag("bottom_nav"));assertEquals(bottom,nav.getBottom());}
        }
    }
    @Test public void scrollPositionIsRestoredDuringLayoutBeforeTheFirstFrame()throws Exception{
        try(var c=Robolectric.buildActivity(MainActivity.class).create().start()){
            View decor=c.get().getWindow().getDecorView();layout(decor,393,600);decor.findViewWithTag("nav_3").performClick();layout(decor,393,600);ScrollView old=decor.findViewWithTag("page_scroll");old.scrollTo(0,180);assertTrue(old.getScrollY()>0);int expected=old.getScrollY();decor.findViewWithTag("nav_1").performClick();layout(decor,393,600);decor.findViewWithTag("nav_3").performClick();layout(decor,393,600);assertEquals(expected,((ScrollView)decor.findViewWithTag("page_scroll")).getScrollY());
        }
    }
    @Test public void horizontalPageMotionHasNoVerticalTransformAndInterruptedSlidesReleaseOldViews(){
        ReflectionHelpers.setStaticField(ValueAnimator.class,"sDurationScale",1f);
        try(var c=Robolectric.buildActivity(Activity.class).setup().visible()){
            PageTransitionHost host=new PageTransitionHost(c.get());c.get().setContentView(host);View a=new View(c.get()),b=new View(c.get()),d=new View(c.get());host.show(a,0);layout(host,393,700);host.show(b,1);layout(host,393,700);host.getViewTreeObserver().dispatchOnPreDraw();assertTrue(host.isTransitioning());progress(host,.4f);assertEquals(393*.6f,b.getTranslationX(),.01f);assertEquals(-393*.4f,a.getTranslationX(),.01f);assertEquals(0,a.getTranslationY(),0);assertEquals(0,b.getTranslationY(),0);
            host.show(d,-1);layout(host,393,700);host.getViewTreeObserver().dispatchOnPreDraw();assertEquals(2,host.getChildCount());assertNull(a.getParent());progress(host,.5f);assertTrue(d.getTranslationX()<0);assertTrue(b.getTranslationX()>0);host.finishTransition();assertEquals(1,host.getChildCount());assertSame(d,host.getChildAt(0));assertEquals(0,d.getTranslationX(),0);assertFalse(host.isTransitioning());
            host.show(new View(c.get()),1);c.get().setContentView(new FrameLayout(c.get()));assertFalse(host.isTransitioning());
        }
    }
    @Test public void reducedMotionReplacesThePageImmediatelyAndEntryNeverMovesVertically(){
        try(var c=Robolectric.buildActivity(Activity.class).setup().visible()){
            PageTransitionHost host=new PageTransitionHost(c.get());c.get().setContentView(host);host.show(new View(c.get()),0);layout(host,393,700);View b=new View(c.get());host.show(b,1);assertEquals(1,host.getChildCount());assertFalse(host.isTransitioning());assertEquals(0,b.getTranslationX(),0);UiMotion.enter(b);assertEquals(0,b.getTranslationY(),0);assertEquals(1,b.getAlpha(),0);
            ReflectionHelpers.setStaticField(ValueAnimator.class,"sDurationScale",1f);UiMotion.enter(b);assertEquals(0,b.getTranslationY(),0);
        }
    }
    @Test public void edgePullsAreBoundedInBothDirectionsAndCancelDoesNotClickChildren(){
        ReflectionHelpers.setStaticField(ValueAnimator.class,"sDurationScale",1f);
        try(var c=Robolectric.buildActivity(Activity.class).setup().visible()){
            ElasticScrollView scroll=new ElasticScrollView(c.get());LinearLayout body=new LinearLayout(c.get());body.setOrientation(LinearLayout.VERTICAL);AtomicInteger clicks=new AtomicInteger();Button button=new Button(c.get());button.setOnClickListener(v->clicks.incrementAndGet());body.addView(button,new LinearLayout.LayoutParams(-1,400));body.addView(new View(c.get()),new LinearLayout.LayoutParams(-1,1600));scroll.addView(body);c.get().setContentView(scroll);layout(scroll,393,700);
            touch(scroll,MotionEvent.ACTION_DOWN,150,150);touch(scroll,MotionEvent.ACTION_MOVE,150,430);assertTrue(body.getTranslationY()>0&&body.getTranslationY()<=80);touch(scroll,MotionEvent.ACTION_CANCEL,150,430);shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(500));assertEquals(0,body.getTranslationY(),.01f);assertEquals(0,clicks.get());
            scroll.scrollTo(0,2000);touch(scroll,MotionEvent.ACTION_DOWN,150,400);touch(scroll,MotionEvent.ACTION_MOVE,150,100);assertTrue(body.getTranslationY()<0&&body.getTranslationY()>=-80);touch(scroll,MotionEvent.ACTION_POINTER_DOWN,150,100);shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(500));assertEquals(0,body.getTranslationY(),.01f);
            scroll.scrollTo(0,200);touch(scroll,MotionEvent.ACTION_DOWN,150,350);touch(scroll,MotionEvent.ACTION_MOVE,150,250);assertEquals(0,body.getTranslationY(),0);touch(scroll,MotionEvent.ACTION_CANCEL,150,250);scroll.resetStretch();assertEquals(0,body.getTranslationY(),0);
        }
    }
    @Test public void disabledEdgeFeedbackAndReducedMotionDoNotDisplaceTheBody(){
        ElasticScrollView scroll=new ElasticScrollView(context);View body=new View(context);scroll.addView(body,new ScrollView.LayoutParams(393,700));layout(scroll,393,700);
        for(boolean enabled:new boolean[]{false,true}){scroll.edgeFeedback(enabled);touch(scroll,MotionEvent.ACTION_DOWN,150,200);touch(scroll,MotionEvent.ACTION_MOVE,150,500);assertEquals(0,body.getTranslationY(),0);touch(scroll,MotionEvent.ACTION_UP,150,500);}
    }
    @Test public void routesRetainRefreshAndFloatingBackButtonsMatchBothAppearances()throws Exception{
        for(String mode:new String[]{"light","dark"}){ThemePalette.appearance(context,mode);
            try(var c=Robolectric.buildActivity(RoutesActivity.class).create().start()){
                View decor=c.get().getWindow().getDecorView();render(decor,mode+"-routes-back");View back=decor.findViewWithTag("floating_back");assertEquals(48,back.getWidth());assertEquals(48,back.getHeight());View surface=back.findViewWithTag("floating_back_surface");assertEquals(44,surface.getWidth());assertNotNull(surface.getBackground());assertTrue(surface.getElevation()>0);ScrollView scroll=(ScrollView)c.get().content.getParent();PullRefreshLayout refresh=(PullRefreshLayout)scroll.getParent();assertTrue(refresh.createAccessibilityNodeInfo().getActionList().stream().anyMatch(a->a.getId()==R.id.action_pull_refresh));back.performClick();assertTrue(c.get().isFinishing());
            }
            Intent intent=new Intent(context,AccountActivity.class).putExtra("page","settings");try(var c=Robolectric.buildActivity(AccountActivity.class,intent).create().start()){render(c.get().getWindow().getDecorView(),mode+"-settings-back");}
        }
    }
    @Test public void nativeHorizontalFramesKeepTheTabBarFixedInBothAppearances()throws Exception{
        for(String mode:new String[]{"light","dark"}){ThemePalette.appearance(context,mode);
            try(var c=Robolectric.buildActivity(MainActivity.class).create().start().visible()){
                View decor=c.get().getWindow().getDecorView();render(decor,mode+"-home");PageTransitionHost host=decor.findViewWithTag("page_transition_host");View nav=decor.findViewWithTag("bottom_nav");int bottom=nav.getBottom();ReflectionHelpers.setStaticField(ValueAnimator.class,"sDurationScale",1f);PathInterpolator easing=new PathInterpolator(.22f,.8f,.22f,1);
                int frame=0;for(int destination:new int[]{2,0}){decor.findViewWithTag("nav_"+destination).performClick();layout(decor,393,852);host.getViewTreeObserver().dispatchOnPreDraw();assertTrue(host.isTransitioning());for(int step=0;step<20;step++){ReflectionHelpers.callInstanceMethod(nav,"advanceSpring",ReflectionHelpers.ClassParameter.from(float.class,1f/60));progress(host,easing.getInterpolation(step/19f));assertEquals(bottom,nav.getBottom());assertEquals(0,nav.getTranslationY(),0);for(int i=0;i<host.getChildCount();i++)assertEquals(0,host.getChildAt(i).getTranslationY(),0);render(decor,String.format(java.util.Locale.ROOT,"frames-%s-%03d",mode,frame++));}host.finishTransition();}ReflectionHelpers.setStaticField(ValueAnimator.class,"sDurationScale",0f);
            }
        }
    }
    @Test public void nativeEdgeReleaseFramesReturnToRestWithoutMovingNavigation()throws Exception{
        for(String mode:new String[]{"light","dark"}){ThemePalette.appearance(context,mode);
            try(var c=Robolectric.buildActivity(MainActivity.class).create().start().visible()){
                View decor=c.get().getWindow().getDecorView();render(decor,mode+"-edge-before");decor.findViewWithTag("nav_3").performClick();render(decor,mode+"-profile");ReflectionHelpers.setStaticField(ValueAnimator.class,"sDurationScale",1f);ElasticScrollView scroll=decor.findViewWithTag("page_scroll");View nav=decor.findViewWithTag("bottom_nav");int bottom=nav.getBottom();scroll.scrollTo(0,0);
                touch(scroll,MotionEvent.ACTION_DOWN,200,200);touch(scroll,MotionEvent.ACTION_MOVE,200,430);assertTrue(scroll.getChildAt(0).getTranslationY()>0);render(decor,mode+"-edge-pulled");touch(scroll,MotionEvent.ACTION_UP,200,430);
                // Advance the production interpolation explicitly: the test clock may finish
                // platform property animators in one idle step; these are deterministic previews.
                ElasticStretch stretch=ReflectionHelpers.getField(scroll,"stretch");float released=stretch.grab();android.view.animation.OvershootInterpolator rebound=new android.view.animation.OvershootInterpolator(.3f);
                for(int frame=0;frame<25;frame++){float fraction=Math.min(1,frame*16f/ElasticStretch.RELEASE_MS);ReflectionHelpers.callInstanceMethod(stretch,"apply",ReflectionHelpers.ClassParameter.from(float.class,released*(1-rebound.getInterpolation(fraction))));assertEquals(bottom,nav.getBottom());render(decor,String.format(java.util.Locale.ROOT,"edge-frames-%s-%03d",mode,frame));}
                assertEquals(0,scroll.getChildAt(0).getTranslationY(),.01f);assertEquals(1,scroll.getChildAt(0).getScaleY(),.001f);assertEquals(0,count(decor,PullRefreshLayout.class));ReflectionHelpers.setStaticField(ValueAnimator.class,"sDurationScale",0f);
            }
        }
    }
}
