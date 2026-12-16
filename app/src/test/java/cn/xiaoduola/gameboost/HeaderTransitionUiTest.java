package cn.xiaoduola.gameboost;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.*;
import android.graphics.*;
import android.os.*;
import android.view.*;
import android.view.animation.PathInterpolator;
import android.widget.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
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
@Config(sdk=35,qualifiers="w393dp-h852dp-mdpi",shadows=HeaderTransitionUiTest.Paths.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class HeaderTransitionUiTest {
    private Context context;
    @Implements(value=NetworkPaths.class,isInAndroidSdk=false)
    public static class Paths {
        @Implementation public static HttpURLConnection direct(Context context,URL url){return new HttpURLConnection(url){
            @Override public OutputStream getOutputStream(){return new ByteArrayOutputStream();}
            @Override public int getResponseCode(){return 200;}
            @Override public InputStream getInputStream(){return new ByteArrayInputStream("{\"announcements\":[],\"nodes\":[],\"messages\":[],\"devices\":[],\"profile\":{},\"membership\":{}}".getBytes(StandardCharsets.UTF_8));}
            @Override public void disconnect(){}
            @Override public boolean usingProxy(){return false;}
            @Override public void connect(){}
        };}
    }
    @Before public void reset()throws Exception{
        context=RuntimeEnvironment.getApplication();context.getSharedPreferences("prototype",0).edit().clear().commit();context.getSharedPreferences("theme_palette",0).edit().clear().commit();ThemePalette.appearance(context,"light");motion(false);
        ReflectionHelpers.setStaticField(AccountClient.class,"cached",new JSONObject().put("account",new JSONObject().put("email","header-fixture@example.com")).put("account_profile",new JSONObject().put("profile",new JSONObject().put("nickname","小哆啦").put("avatar","bell")).put("membership",new JSONObject().put("tier",2).put("current",2).put("remaining_days",50))));ReflectionHelpers.setStaticField(TunnelService.class,"snapshot",new TunnelService.Snapshot(TunnelService.Phase.IDLE,"","coc",94));
    }
    @After public void restore(){motion(true);ReflectionHelpers.setStaticField(AccountClient.class,"cached",new JSONObject());}
    private void motion(boolean enabled){ReflectionHelpers.setStaticField(ValueAnimator.class,"sDurationScale",enabled?1f:0f);}
    private void layout(View v){v.measure(View.MeasureSpec.makeMeasureSpec(393,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(852,View.MeasureSpec.EXACTLY));v.layout(0,0,393,852);}
    private void touch(View v,int action,float y){long t=SystemClock.uptimeMillis();MotionEvent e=MotionEvent.obtain(t,t,action,160,y,0);v.dispatchTouchEvent(e);e.recycle();}
    private Bitmap draw(View v,String name)throws Exception{
        layout(v);v.setAlpha(1);Bitmap b=Bitmap.createBitmap(393,852,Bitmap.Config.ARGB_8888);NativeRender.draw(v,new Canvas(b));String dir=System.getProperty("gb.qa.output");if(dir!=null&&name!=null)try(FileOutputStream file=new FileOutputStream(new File(dir,"header090-"+name+".png"))){b.compress(Bitmap.CompressFormat.PNG,100,file);}return b;
    }
    private int[] position(View v){int[] pos=new int[2];v.getLocationOnScreen(pos);return pos;}
    private int different(Bitmap a,Bitmap b,int bottom){int result=0;for(int y=0;y<Math.min(bottom,a.getHeight());y++)for(int x=0;x<a.getWidth();x++)if(a.getPixel(x,y)!=b.getPixel(x,y))result++;return result;}
    private void progress(PageTransitionHost host,float fraction){ReflectionHelpers.callInstanceMethod(host,"applyProgress",ReflectionHelpers.ClassParameter.from(float.class,fraction));}
    @Test public void mainPagesBlurDuringUpwardStretchAtTheBottom()throws Exception{
        for(String appearance:new String[]{"light","dark"}){
            ThemePalette.appearance(context,appearance);motion(false);
            try(var c=Robolectric.buildActivity(MainActivity.class).create().start().visible()){
                View decor=c.get().getWindow().getDecorView();layout(decor);String[] names={"home","games","tools","profile"};
                for(int tab=0;tab<4;tab++){
                    motion(false);decor.findViewWithTag("nav_"+tab).performClick();layout(decor);ElasticScrollView scroll=decor.findViewWithTag("page_scroll");
                    if(scroll.canScrollVertically(1))scroll.scrollTo(0,scroll.getChildAt(0).getHeight());
                    int bottom=scroll.getScrollY();
                    assertFalse(names[tab],scroll.canScrollVertically(1));View title=decor.findViewWithTag("page_title"),nav=decor.findViewWithTag("bottom_nav"),fog=decor.findViewWithTag("header_fog");int[] titleBefore=position(title),navBefore=position(nav);Bitmap rest=draw(decor,appearance+"-"+names[tab]+"-top");rest.recycle();
                    if(bottom==0)assertNull(ReflectionHelpers.getField(fog,"bitmap"));
                    motion(true);touch(scroll,MotionEvent.ACTION_DOWN,500);touch(scroll,MotionEvent.ACTION_MOVE,150);assertEquals(bottom,scroll.getScrollY());assertTrue(scroll.getChildAt(0).getScaleY()>1);Bitmap actual=draw(decor,appearance+"-"+names[tab]+"-stretch-up");assertNotNull(names[tab]+" must sample the transformed background",ReflectionHelpers.getField(fog,"bitmap"));fog.setVisibility(View.INVISIBLE);Bitmap unmasked=draw(decor,null);assertTrue(names[tab]+" must visibly soften under the toolbar",different(actual,unmasked,fog.getHeight())>100);actual.recycle();unmasked.recycle();fog.setVisibility(View.VISIBLE);assertArrayEquals(titleBefore,position(title));assertArrayEquals(navBefore,position(nav));
                    touch(scroll,MotionEvent.ACTION_CANCEL,150);
                    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(500));
                    assertEquals(bottom,scroll.getScrollY());
                    assertEquals(1f,scroll.getChildAt(0).getScaleY(),0.01f);
                    if(bottom==0){
                        Bitmap settled=draw(decor,null);fog.setVisibility(View.INVISIBLE);Bitmap clear=draw(decor,null);
                        assertEquals(0,different(settled,clear,852));settled.recycle();clear.recycle();fog.setVisibility(View.VISIBLE);
                    }
                }
            }
        }
    }
    @Test public void downwardPullAtTheTopStillDoesNotFogOrWashOutTheFirstCard()throws Exception{
        try(var c=Robolectric.buildActivity(MainActivity.class).create().start().visible()){
            View decor=c.get().getWindow().getDecorView();layout(decor);decor.findViewWithTag("nav_3").performClick();layout(decor);ElasticScrollView scroll=decor.findViewWithTag("page_scroll");View fog=decor.findViewWithTag("header_fog");motion(true);touch(scroll,MotionEvent.ACTION_DOWN,200);touch(scroll,MotionEvent.ACTION_MOVE,500);Bitmap actual=draw(decor,null);assertNull(ReflectionHelpers.getField(fog,"bitmap"));fog.setVisibility(View.INVISIBLE);Bitmap clear=draw(decor,null);assertEquals(0,different(actual,clear,852));actual.recycle();clear.recycle();touch(scroll,MotionEvent.ACTION_CANCEL,500);
        }
    }
    private static class Pattern extends View {
        private final Paint paint=new Paint();Pattern(Context c){super(c);}
        @Override protected void onDraw(Canvas canvas){for(int i=0;i<getWidth();i+=4){paint.setColor((i/4)%2==0?0xFF287BFF:0xFFB9F0E3);canvas.drawRect(i,0,i+4,getHeight(),paint);}}
    }
    @Test public void allSharedSecondaryHostsUseTransformedContentForTheirFrostedHeaders()throws Exception{
        for(Class<? extends ClientActivity> type:java.util.List.of(AboutActivity.class,AccountActivity.class,MembershipActivity.class,RoutesActivity.class,MessageCenterActivity.class,AnnouncementsActivity.class,SupportChatActivity.class,ThemeSettingsActivity.class)){
            motion(false);try(var c=Robolectric.buildActivity(type).create().start().visible()){
                ClientActivity a=c.get();a.content.removeAllViews();a.content.addView(new Pattern(a),new LinearLayout.LayoutParams(-1,180));View decor=a.getWindow().getDecorView();layout(decor);ElasticScrollView scroll=(ElasticScrollView)a.content.getParent();View fog=decor.findViewWithTag("header_fog");motion(true);touch(scroll,MotionEvent.ACTION_DOWN,500);touch(scroll,MotionEvent.ACTION_MOVE,120);Bitmap image=draw(decor,null);image.recycle();assertEquals(type.getSimpleName(),0,scroll.getScrollY());assertNotNull(type.getSimpleName(),ReflectionHelpers.getField(fog,"bitmap"));touch(scroll,MotionEvent.ACTION_CANCEL,120);shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(500));
            }
        }
    }
    @Test public void aboutOpensARealSystemWindowAndLeavesTheHomeInPlace()throws Exception{
        for(String appearance:new String[]{"light","dark"}){
            ThemePalette.appearance(context,appearance);motion(false);
            try(var c=Robolectric.buildActivity(MainActivity.class).create().start().visible()){
                View decor=c.get().getWindow().getDecorView();layout(decor);decor.findViewWithTag("nav_3").performClick();layout(decor);View nav=decor.findViewWithTag("bottom_nav");int[] navAt=position(nav);motion(true);decor.findViewWithTag("profile_menu_3").performClick();Intent next=shadowOf(c.get()).getNextStartedActivity();assertEquals(AboutActivity.class.getName(),next.getComponent().getClassName());PageTransitionHost host=decor.findViewWithTag("page_transition_host");assertFalse(host.isTransitioning());assertArrayEquals(navAt,position(nav));
                try(var about=Robolectric.buildActivity(AboutActivity.class,next).create().start().visible()){
                    View page=about.get().getWindow().getDecorView();layout(page);assertNotNull(page.findViewWithTag("floating_back"));draw(page,appearance+"-native-about").recycle();assertEquals(-1,shadowOf(about.get()).getPendingTransitionEnterAnimationResourceId());page.findViewWithTag("floating_back").performClick();assertTrue(about.get().isFinishing());assertEquals(-1,shadowOf(about.get()).getPendingTransitionExitAnimationResourceId());
                }
                assertArrayEquals(navAt,position(nav));
            }
        }
    }
    public static class TestPage extends ClientActivity {
        @Override public void onCreate(Bundle saved){super.onCreate(saved);page("列表");}
    }
    @Test public void localContentRerendersDoNotAddAFadeOverSystemWindowTransitions(){
        try(var c=Robolectric.buildActivity(TestPage.class).create().start().visible()){
            TestPage a=c.get();layout(a.getWindow().getDecorView());motion(true);a.page("详情");PageTransitionHost host=a.getWindow().getDecorView().findViewWithTag("client_page_host");assertFalse(host.isTransitioning());a.returnTo(()->a.page("列表"));assertFalse(host.isTransitioning());assertEquals(1,a.root.getAlpha(),0);assertEquals(0,a.root.getTranslationX(),0);
        }
    }
    @Test public void independentSecondaryWindowsLeaveSystemWindowAnimationsUntouched(){
        for(Class<? extends ClientActivity> type:java.util.List.of(AboutActivity.class,AccountActivity.class,MembershipActivity.class,RoutesActivity.class,MessageCenterActivity.class,AnnouncementsActivity.class,SupportChatActivity.class,ThemeSettingsActivity.class)){
            motion(true);try(var c=Robolectric.buildActivity(type).create().start()){
                assertEquals(type.getSimpleName(),-1,shadowOf(c.get()).getPendingTransitionEnterAnimationResourceId());assertEquals(type.getSimpleName(),-1,shadowOf(c.get()).getPendingTransitionExitAnimationResourceId());int style=c.get().getWindow().getAttributes().windowAnimations;c.get().finish();assertEquals(style,c.get().getWindow().getAttributes().windowAnimations);assertEquals(-1,shadowOf(c.get()).getPendingTransitionExitAnimationResourceId());
            }
        }
    }
}
