package cn.xiaoduola.gameboost;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.Context;
import android.graphics.*;
import android.os.*;
import android.view.*;
import android.view.animation.OvershootInterpolator;
import android.widget.*;
import java.io.*;
import java.time.Duration;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.util.ReflectionHelpers;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35,qualifiers="w393dp-h852dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class ElasticStretchUiTest {
    private Context context;
    @Before public void setup()throws Exception{
        context=RuntimeEnvironment.getApplication();context.getSharedPreferences("prototype",0).edit().clear().commit();context.getSharedPreferences("theme_palette",0).edit().clear().commit();ThemePalette.appearance(context,"light");motion(false);
        ReflectionHelpers.setStaticField(AccountClient.class,"cached",new JSONObject().put("account",new JSONObject().put("email","stretch-fixture@example.com")));ReflectionHelpers.setStaticField(TunnelService.class,"snapshot",new TunnelService.Snapshot(TunnelService.Phase.IDLE,"","coc",92));
    }
    @After public void restore(){motion(true);ReflectionHelpers.setStaticField(AccountClient.class,"cached",new JSONObject());}
    private void motion(boolean on){ReflectionHelpers.setStaticField(ValueAnimator.class,"sDurationScale",on?1f:0f);}
    private void layout(View root,int w,int h){root.measure(View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(h,View.MeasureSpec.EXACTLY));root.layout(0,0,w,h);}
    private void touch(View root,int action,float y){long t=SystemClock.uptimeMillis();MotionEvent e=MotionEvent.obtain(t,t,action,160,y,0);root.dispatchTouchEvent(e);e.recycle();}
    private ElasticStretch transform(ElasticScrollView scroll){return ReflectionHelpers.getField(scroll,"stretch");}
    private void frame(ElasticStretch stretch,float pixels){ReflectionHelpers.callInstanceMethod(stretch,"apply",ReflectionHelpers.ClassParameter.from(float.class,pixels));}
    private int[] location(View v){int[] pos=new int[2];v.getLocationOnScreen(pos);return pos;}
    private void capture(View root,String name)throws Exception{
        layout(root,393,852);root.setAlpha(1);String dir=System.getProperty("gb.qa.output");if(dir==null)return;Bitmap image=Bitmap.createBitmap(393,852,Bitmap.Config.ARGB_8888);NativeRender.draw(root,new Canvas(image));try(FileOutputStream file=new FileOutputStream(new File(dir,"stretch089-"+name+".png"))){image.compress(Bitmap.CompressFormat.PNG,100,file);}image.recycle();
    }
    @Test public void mainCardsStretchInBothAppearancesWhileHeaderNavigationAndLayoutRemainFixed()throws Exception{
        for(String appearance:new String[]{"light","dark"}){
            ThemePalette.appearance(context,appearance);motion(false);
            try(var c=Robolectric.buildActivity(MainActivity.class).create().start().visible()){
                View decor=c.get().getWindow().getDecorView();layout(decor,393,852);decor.findViewWithTag("nav_3").performClick();layout(decor,393,852);ElasticScrollView scroll=decor.findViewWithTag("page_scroll");View body=scroll.getChildAt(0),card=decor.findViewWithTag("profile_identity"),heading=decor.findViewWithTag("page_title"),nav=decor.findViewWithTag("bottom_nav");int cardHeight=card.getHeight(),bodyHeight=body.getHeight();Rect original=new Rect();card.getGlobalVisibleRect(original);int[] titleAt=location(heading),navAt=location(nav);
                motion(true);touch(scroll,MotionEvent.ACTION_DOWN,240);for(int i=0;i<19;i++){touch(scroll,MotionEvent.ACTION_MOVE,240+290*i/18f);capture(decor,String.format(java.util.Locale.ROOT,"%s-profile-drag-%02d",appearance,i));}assertTrue(body.getScaleY()>1.01f);assertTrue(body.getScaleY()<=1.0301f);assertEquals(1,body.getScaleX(),0);assertTrue(body.getTranslationY()>0&&body.getTranslationY()<=6.5f);Rect pulled=new Rect();card.getGlobalVisibleRect(pulled);assertTrue(pulled.height()>original.height());assertEquals(cardHeight,card.getHeight());assertEquals(bodyHeight,body.getHeight());assertArrayEquals(titleAt,location(heading));assertArrayEquals(navAt,location(nav));capture(decor,appearance+"-profile-pulled");
                touch(scroll,MotionEvent.ACTION_UP,530);ElasticStretch stretch=transform(scroll);float released=stretch.grab();OvershootInterpolator spring=new OvershootInterpolator(.3f);
                for(int i=0;i<25;i++){frame(stretch,released*(1-spring.getInterpolation(Math.min(1,i*16f/ElasticStretch.RELEASE_MS))));assertArrayEquals(titleAt,location(heading));assertArrayEquals(navAt,location(nav));capture(decor,String.format(java.util.Locale.ROOT,"%s-profile-rebound-%02d",appearance,i));}
                assertEquals(1,body.getScaleY(),.001f);assertEquals(0,body.getTranslationY(),.01f);capture(decor,appearance+"-profile-rest");motion(false);
                for(int tab=0;tab<4;tab++){decor.findViewWithTag("nav_"+tab).performClick();layout(decor,393,852);scroll=decor.findViewWithTag("page_scroll");body=scroll.getChildAt(0);motion(true);touch(scroll,MotionEvent.ACTION_DOWN,220);touch(scroll,MotionEvent.ACTION_MOVE,450);assertTrue(body.getScaleY()>1);touch(scroll,MotionEvent.ACTION_CANCEL,450);shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(500));assertEquals(1,body.getScaleY(),.001f);motion(false);}
            }
        }
    }
    private ElasticScrollView scroll(Activity a,int bodyHeight){ElasticScrollView scroll=new ElasticScrollView(a);LinearLayout body=new LinearLayout(a);body.setOrientation(LinearLayout.VERTICAL);body.addView(new View(a),new LinearLayout.LayoutParams(-1,bodyHeight));scroll.addView(body);a.setContentView(scroll);layout(scroll,393,700);scroll.contentTopInset(80);return scroll;}
    @Test public void ordinaryPullsAreGentlerAndStrongPullsAreCappedAtThreePercent(){
        motion(true);try(var c=Robolectric.buildActivity(Activity.class).setup().visible()){
            ElasticScrollView scroll=scroll(c.get(),1800);View body=scroll.getChildAt(0);
            touch(scroll,MotionEvent.ACTION_DOWN,180);touch(scroll,MotionEvent.ACTION_MOVE,330);assertTrue(body.getScaleY()>1);assertTrue("A normal pull should stay around two percent",body.getScaleY()<1.021f);touch(scroll,MotionEvent.ACTION_CANCEL,330);shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(500));
            // The window can relayout the fixture during idle; choose a short viewport
            // explicitly so these extreme pulls exercise the cap, rather than a lower response.
            layout(scroll,393,500);touch(scroll,MotionEvent.ACTION_DOWN,180);touch(scroll,MotionEvent.ACTION_MOVE,10000);assertEquals(1.03f,body.getScaleY(),.0001f);assertEquals(1,body.getScaleX(),0);touch(scroll,MotionEvent.ACTION_CANCEL,10000);shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(500));assertEquals(1,body.getScaleY(),.001f);
            layout(scroll,393,500);scroll.scrollTo(0,1800);touch(scroll,MotionEvent.ACTION_DOWN,350);touch(scroll,MotionEvent.ACTION_MOVE,-10000);assertEquals(1.03f,body.getScaleY(),.0001f);touch(scroll,MotionEvent.ACTION_CANCEL,-10000);shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(500));assertEquals(1,body.getScaleY(),.001f);
        }
    }
    @Test public void bottomStretchAnchorsToViewportAndDoesNotGrowWithListLength(){
        motion(true);float expected=-1;
        try(var c=Robolectric.buildActivity(Activity.class).setup().visible()){
            for(int height:new int[]{1500,15000}){
                ElasticScrollView scroll=scroll(c.get(),height);View body=scroll.getChildAt(0);scroll.scrollTo(0,height);touch(scroll,MotionEvent.ACTION_DOWN,500);touch(scroll,MotionEvent.ACTION_MOVE,170);assertTrue(body.getScaleY()>1);assertTrue(body.getTranslationY()<0);assertEquals(scroll.getHeight(),body.getPivotY()-scroll.getScrollY(),.01f);if(expected<0)expected=body.getScaleY();else assertEquals(expected,body.getScaleY(),.0001f);touch(scroll,MotionEvent.ACTION_CANCEL,170);shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(500));assertEquals(1,body.getScaleY(),.001f);assertEquals(0,body.getTranslationY(),.01f);
            }
        }
    }
    @Test public void ordinaryScrollingStaysUndistortedAndCatchingAReboundHasNoResetJump(){
        motion(true);try(var c=Robolectric.buildActivity(Activity.class).setup().visible()){
            ElasticScrollView scroll=scroll(c.get(),1800);View body=scroll.getChildAt(0);scroll.scrollTo(0,300);touch(scroll,MotionEvent.ACTION_DOWN,400);touch(scroll,MotionEvent.ACTION_MOVE,290);assertEquals(1,body.getScaleY(),0);assertEquals(0,body.getTranslationY(),0);touch(scroll,MotionEvent.ACTION_UP,290);
            scroll.scrollTo(0,0);touch(scroll,MotionEvent.ACTION_DOWN,180);touch(scroll,MotionEvent.ACTION_MOVE,450);touch(scroll,MotionEvent.ACTION_UP,450);float previous=body.getScaleY();touch(scroll,MotionEvent.ACTION_DOWN,220);assertEquals(previous,body.getScaleY(),.0001f);touch(scroll,MotionEvent.ACTION_MOVE,250);assertTrue(body.getScaleY()>=previous-.0001f);touch(scroll,MotionEvent.ACTION_CANCEL,250);shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(500));assertEquals(1,body.getScaleY(),.001f);
        }
    }
    @Test public void rotationDetachMultitouchAndReducedMotionAlwaysRestoreUnitScale(){
        try(var c=Robolectric.buildActivity(Activity.class).setup().visible()){
            ElasticScrollView scroll=scroll(c.get(),1600);View body=scroll.getChildAt(0);motion(true);touch(scroll,MotionEvent.ACTION_DOWN,160);touch(scroll,MotionEvent.ACTION_MOVE,470);touch(scroll,MotionEvent.ACTION_POINTER_DOWN,470);shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(500));assertEquals(1,body.getScaleY(),.001f);
            touch(scroll,MotionEvent.ACTION_DOWN,160);touch(scroll,MotionEvent.ACTION_MOVE,470);layout(scroll,700,393);assertEquals(1,body.getScaleY(),0);assertEquals(0,body.getTranslationY(),0);
            layout(scroll,393,700);touch(scroll,MotionEvent.ACTION_DOWN,160);touch(scroll,MotionEvent.ACTION_MOVE,470);c.get().setContentView(new FrameLayout(c.get()));assertEquals(1,body.getScaleY(),0);assertEquals(0,body.getTranslationY(),0);
            scroll=scroll(c.get(),1600);body=scroll.getChildAt(0);motion(false);touch(scroll,MotionEvent.ACTION_DOWN,160);touch(scroll,MotionEvent.ACTION_MOVE,470);touch(scroll,MotionEvent.ACTION_UP,470);assertEquals(1,body.getScaleY(),0);assertEquals(0,body.getTranslationY(),0);
        }
    }
    @Test public void draggingCancelsCardPressScaleBeforeItCanFightThePageStretch(){
        motion(true);try(var c=Robolectric.buildActivity(Activity.class).setup().visible()){
            FrameLayout root=new FrameLayout(c.get());View card=new View(c.get());card.setOnClickListener(v->fail("drag must not click"));FrameLayout.LayoutParams params=new FrameLayout.LayoutParams(220,120);params.topMargin=100;root.addView(card,params);c.get().setContentView(root);layout(root,393,700);int[] at=location(card);long t=SystemClock.uptimeMillis();MotionEvent down=MotionEvent.obtain(t,t,MotionEvent.ACTION_DOWN,at[0]+60,at[1]+40,0);UiMotion.touch(root,down);down.recycle();java.util.WeakHashMap<View,View> pressed=ReflectionHelpers.getStaticField(UiMotion.class,"pressed");assertSame(card,pressed.get(root));shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(120));MotionEvent move=MotionEvent.obtain(t,t+140,MotionEvent.ACTION_MOVE,at[0]+60,at[1]+100,0);UiMotion.touch(root,move);move.recycle();assertFalse(pressed.containsKey(root));shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(150));assertEquals(1,card.getScaleX(),.001f);assertEquals(1,card.getScaleY(),.001f);UiMotion.clear(root);
        }
    }
    @Test public void actualRouteCardsShareTheStretchAndRefreshIndicatorKeepsItsOwnPosition()throws Exception{
        for(String appearance:new String[]{"light","dark"}){
            motion(false);ThemePalette.appearance(context,appearance);
            try(var c=Robolectric.buildActivity(RoutesActivity.class).create().start().visible()){
                RoutesActivity a=c.get();JSONArray nodes=new JSONArray();for(int i=0;i<6;i++)nodes.put(new JSONObject().put("id",String.format(java.util.Locale.ROOT,"%032d",i+1)).put("name",new String[]{"香港 SVIP 01","印度尼西亚 SVIP 02","新加坡 SVIP 03"}[i%3]).put("tier",2).put("usable",true));a.renderNodes(nodes);View decor=a.getWindow().getDecorView();layout(decor,393,852);ElasticScrollView scroll=(ElasticScrollView)a.content.getParent();PullRefreshLayout pull=(PullRefreshLayout)scroll.getParent();View title=decor.findViewWithTag("page_title");int[] before=location(title);motion(true);
                touch(pull,MotionEvent.ACTION_DOWN,190);touch(pull,MotionEvent.ACTION_MOVE,490);assertTrue(a.content.getScaleY()>1);assertTrue(a.content.getTranslationY()>0);assertArrayEquals(before,location(title));assertFalse(pull.isRefreshing());capture(decor,appearance+"-routes-pulled");touch(pull,MotionEvent.ACTION_CANCEL,490);shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(500));assertEquals(1,a.content.getScaleY(),.001f);assertFalse(pull.isRefreshing());
                touch(pull,MotionEvent.ACTION_DOWN,190);touch(pull,MotionEvent.ACTION_MOVE,490);touch(pull,MotionEvent.ACTION_CANCEL,490);float held=a.content.getScaleY();touch(pull,MotionEvent.ACTION_DOWN,200);touch(pull,MotionEvent.ACTION_MOVE,230);assertTrue(a.content.getScaleY()>=held-.001f);touch(pull,MotionEvent.ACTION_UP,230);assertFalse("A short re-grab must not inherit the previous refresh threshold",pull.isRefreshing());shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(500));assertEquals(1,a.content.getScaleY(),.001f);motion(false);
            }
        }
    }
}
