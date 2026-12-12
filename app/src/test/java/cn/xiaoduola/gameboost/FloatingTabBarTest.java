package cn.xiaoduola.gameboost;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.Context;
import android.graphics.*;
import android.os.SystemClock;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.lang.reflect.*;
import java.util.concurrent.atomic.AtomicInteger;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.util.ReflectionHelpers;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class) @Config(sdk=35) @GraphicsMode(GraphicsMode.Mode.NATIVE)
public class FloatingTabBarTest {
    private Context context;
    @Before public void reset()throws Exception{
        context=RuntimeEnvironment.getApplication();RuntimeEnvironment.setQualifiers("w393dp-h852dp-mdpi");context.getSharedPreferences("prototype",0).edit().clear().commit();context.getSharedPreferences("theme_palette",0).edit().clear().commit();
        ThemePalette.appearance(context,"light");ReflectionHelpers.setStaticField(ValueAnimator.class,"sDurationScale",0f);ReflectionHelpers.setStaticField(AccountClient.class,"cached",new JSONObject().put("account",new JSONObject().put("email","navigation-fixture@example.com")));ReflectionHelpers.setStaticField(TunnelService.class,"snapshot",new TunnelService.Snapshot(TunnelService.Phase.IDLE,"","coc",31));
        AccountClient.select(context,new JSONObject().put("id","fixture").put("name","🇮🇩 印度尼西亚"));
    }
    @After public void restore(){ReflectionHelpers.setStaticField(ValueAnimator.class,"sDurationScale",1f);ReflectionHelpers.setStaticField(AccountClient.class,"cached",new JSONObject());}
    private void render(View root,String name,int width,int height)throws Exception{
        root.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(height,View.MeasureSpec.EXACTLY));root.layout(0,0,width,height);new PaletteWidgets().apply(root);root.setAlpha(1);
        String folder=System.getProperty("gb.qa.output");if(folder!=null){Bitmap image=Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888);NativeRender.draw(root,new Canvas(image));try(FileOutputStream out=new FileOutputStream(new File(folder,"nav083-"+name+".png"))){image.compress(Bitmap.CompressFormat.PNG,100,out);}image.recycle();}
    }
    private void event(View view,int action,float x,float y){long now=SystemClock.uptimeMillis();MotionEvent e=MotionEvent.obtain(now,now,action,x,y,0);view.dispatchTouchEvent(e);e.recycle();}
    private FloatingTabBar bar(AtomicInteger calls,AtomicInteger target){FloatingTabBar bar=new FloatingTabBar(context,0,index->{calls.incrementAndGet();target.set(index);return true;});FrameLayout parent=new FrameLayout(context);parent.addView(bar);bar.measure(View.MeasureSpec.makeMeasureSpec(361,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(58,View.MeasureSpec.EXACTLY));bar.layout(0,0,361,58);return bar;}
    private float number(Object target,String field){return ReflectionHelpers.getField(target,field);}
    private void advance(FloatingTabBar bar,float seconds){ReflectionHelpers.callInstanceMethod(bar,"advanceSpring",ReflectionHelpers.ClassParameter.from(float.class,seconds));}
    @Test public void dragTracksContinuouslyAndCommitsOnlyOnceOnRelease(){
        AtomicInteger calls=new AtomicInteger(),target=new AtomicInteger(-1);FloatingTabBar bar=bar(calls,target);
        event(bar,MotionEvent.ACTION_DOWN,50,29);event(bar,MotionEvent.ACTION_MOVE,210,29);
        assertEquals(0,calls.get());assertTrue(number(bar,"position")>1&&number(bar,"position")<2);assertTrue(bar.findViewWithTag("nav_0").isSelected());
        event(bar,MotionEvent.ACTION_MOVE,320,29);assertEquals(0,calls.get());event(bar,MotionEvent.ACTION_UP,320,29);assertEquals(1,calls.get());assertEquals(3,target.get());assertTrue(bar.findViewWithTag("nav_3").isSelected());assertEquals(3f,number(bar,"position"),0);
    }
    @Test public void cancellationVerticalEscapeAndSecondPointerDoNotSwitchPages(){
        AtomicInteger calls=new AtomicInteger(),target=new AtomicInteger();FloatingTabBar bar=bar(calls,target);
        event(bar,MotionEvent.ACTION_DOWN,50,29);event(bar,MotionEvent.ACTION_MOVE,320,29);event(bar,MotionEvent.ACTION_CANCEL,320,29);assertEquals(0,calls.get());assertEquals(0f,number(bar,"position"),0);
        event(bar,MotionEvent.ACTION_DOWN,50,29);event(bar,MotionEvent.ACTION_MOVE,52,-60);event(bar,MotionEvent.ACTION_UP,320,-60);assertEquals(0,calls.get());
        event(bar,MotionEvent.ACTION_DOWN,50,29);event(bar,MotionEvent.ACTION_POINTER_DOWN,120,29);event(bar,MotionEvent.ACTION_MOVE,320,29);event(bar,MotionEvent.ACTION_UP,320,29);assertEquals(0,calls.get());assertEquals(0f,number(bar,"position"),0);
    }
    @Test public void rejectedSelectionRestoresTheCommittedTabAndReducedMotionHasNoFrames(){
        FloatingTabBar bar=new FloatingTabBar(context,1,index->false);bar.measure(View.MeasureSpec.makeMeasureSpec(361,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(58,View.MeasureSpec.EXACTLY));bar.layout(0,0,361,58);bar.findViewWithTag("nav_3").performClick();assertTrue(bar.findViewWithTag("nav_1").isSelected());assertEquals(1f,number(bar,"position"),0);assertFalse(ReflectionHelpers.<Boolean>getField(bar,"springRunning"));assertEquals(1,bar.findViewWithTag("nav_selection").getScaleX(),0);
    }
    @Test public void mainKeepsTheNavigationAttachedWhileSwitchingPagesAndEnvelopeOpensMessages()throws Exception{
        try(var c=Robolectric.buildActivity(MainActivity.class).create().start()){
            View decor=c.get().getWindow().getDecorView();render(decor,"light-home",393,852);View nav=decor.findViewWithTag("bottom_nav");assertNotNull(decor.findViewWithTag("home_message_envelope"));
            for(int i=1;i<4;i++){decor.findViewWithTag("nav_"+i).performClick();assertSame(nav,decor.findViewWithTag("bottom_nav"));assertTrue(decor.findViewWithTag("nav_"+i).isSelected());render(decor,"light-tab"+i,393,852);}
            decor.findViewWithTag("nav_0").performClick();decor.findViewWithTag("home_message_button").performClick();assertEquals(MessageCenterActivity.class.getName(),shadowOf(c.get()).getNextStartedActivity().getComponent().getClassName());
        }
    }
    @Test public void dragOnMainPreservesTheCurrentPageUntilUpAndKeepsTheSameBar()throws Exception{
        for(String mode:new String[]{"light","dark"}){ThemePalette.appearance(context,mode);try(var c=Robolectric.buildActivity(MainActivity.class).create().start()){
            View decor=c.get().getWindow().getDecorView();render(decor,mode+"-idle",393,852);FloatingTabBar nav=decor.findViewWithTag("bottom_nav");
            event(nav,MotionEvent.ACTION_DOWN,50,29);event(nav,MotionEvent.ACTION_MOVE,235,29);assertNotNull(decor.findViewWithTag("home_power"));render(decor,mode+"-drag",393,852);event(nav,MotionEvent.ACTION_UP,320,29);assertSame(nav,decor.findViewWithTag("bottom_nav"));assertNull(decor.findViewWithTag("home_power"));assertTrue(decor.findViewWithTag("nav_3").isSelected());render(decor,mode+"-selected",393,852);
        }}
    }
    @Test public void springRetargetKeepsItsPositionAndVelocityAndDetachmentRemovesFrames()throws Exception{
        ReflectionHelpers.setStaticField(ValueAnimator.class,"sDurationScale",1f);
        try(var c=Robolectric.buildActivity(Activity.class).setup().visible()){
            FloatingTabBar bar=new FloatingTabBar(c.get(),0,index->true);FrameLayout host=new FrameLayout(c.get());host.addView(bar,new FrameLayout.LayoutParams(-1,58,Gravity.BOTTOM));c.get().setContentView(host);render(c.get().getWindow().getDecorView(),"spring-host",393,852);assertTrue(bar.isAttachedToWindow());bar.select(3);assertTrue(ReflectionHelpers.<Boolean>getField(bar,"springRunning"));
            for(int i=0;i<8;i++)advance(bar,1f/120);float before=number(bar,"position"),speed=number(bar,"velocity");bar.select(1);assertEquals(before,number(bar,"position"),0);assertEquals(speed,number(bar,"velocity"),0);
            for(int i=0;i<180;i++){float old=number(bar,"position");advance(bar,1f/120);assertTrue(Math.abs(number(bar,"position")-old)<.25f);}assertEquals(1,number(bar,"position"),.01f);
            c.get().setContentView(new FrameLayout(c.get()));assertFalse(ReflectionHelpers.<Boolean>getField(bar,"springRunning"));
        }
    }
    @Test public void accessibleButtonsAndNativeSpringFramesRenderInBothModes()throws Exception{
        for(String mode:new String[]{"light","dark"}){ThemePalette.appearance(context,mode);AtomicInteger calls=new AtomicInteger(),target=new AtomicInteger();FloatingTabBar bar=bar(calls,target);
            android.view.accessibility.AccessibilityNodeInfo info=bar.findViewWithTag("nav_0").createAccessibilityNodeInfo();assertEquals("android.widget.Button",info.getClassName());assertTrue(info.isSelected());
            FrameLayout canvas=new FrameLayout(context);canvas.setClipChildren(false);canvas.setClipToPadding(false);canvas.setBackground(GlassStyle.background(context));((ViewGroup)bar.getParent()).removeView(bar);FrameLayout.LayoutParams params=new FrameLayout.LayoutParams(361,58);params.leftMargin=16;params.topMargin=18;canvas.addView(bar,params);
            for(int frame=0;frame<72;frame++){
                if(frame==0||frame==36){int destination=frame==0?3:0;ReflectionHelpers.setField(bar,"target",(float)destination);ReflectionHelpers.setField(bar,"selected",destination);ReflectionHelpers.callInstanceMethod(bar,"updateDescriptions");}
                advance(bar,1f/60);render(canvas,String.format(java.util.Locale.ROOT,"frames-%s-%03d",mode,frame),393,94);
            }
        }
    }
}
