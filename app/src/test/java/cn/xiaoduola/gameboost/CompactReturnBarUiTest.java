package cn.xiaoduola.gameboost;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.Looper;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicInteger;
import org.json.JSONObject;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.util.ReflectionHelpers;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35,qualifiers="w393dp-h852dp-mdpi",shadows={HeaderTransitionUiTest.Paths.class,ReturnFeedbackUiTest.Store.class})
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class CompactReturnBarUiTest {
    private Context context;
    @Before public void setup(){context=RuntimeEnvironment.getApplication();AppearanceSettings.reset(context);ThemePalette.appearance(context,"light");ReflectionHelpers.setStaticField(ValueAnimator.class,"sDurationScale",0f);ReflectionHelpers.setStaticField(AccountClient.class,"cached",new JSONObject());ReturnFeedbackUiTest.Store.value=new JSONObject();}
    @After public void reset(){ReflectionHelpers.setStaticField(ValueAnimator.class,"sDurationScale",1f);ReflectionHelpers.setStaticField(AccountClient.class,"cached",new JSONObject());}
    private void layout(Activity a,int width,int height){Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(24));View view=a.getWindow().getDecorView();view.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(height,View.MeasureSpec.EXACTLY));view.layout(0,0,width,height);NativeRender.prepare(view);}
    private void check(View root){
        View back=root.findViewWithTag("floating_back");TextView title=root.findViewWithTag("page_title");assertNotNull(back);assertNotNull(title);assertEquals(48,back.getWidth());assertEquals(48,back.getHeight());FrameLayout surface=back.findViewWithTag("floating_back_surface");assertEquals(44,surface.getWidth());assertEquals(44,surface.getHeight());View icon=surface.getChildAt(0);assertEquals(22,icon.getWidth());assertEquals(22,icon.getHeight());assertTrue(title.getTypeface().isBold());assertFalse(title.getIncludeFontPadding());
        int[] b=new int[2],t=new int[2];back.getLocationOnScreen(b);title.getLocationOnScreen(t);assertEquals(b[1]+24,t[1]+title.getHeight()/2f,.5f);assertTrue(title.getWidth()>0);assertTrue(((View)back.getParent()).getHeight()>=56);assertEquals(18f,title.getTextSize()/title.getResources().getDisplayMetrics().density,.01f);
    }
    private void capture(Activity a,String name)throws Exception{String folder=System.getProperty("gb.qa.output");if(folder==null)return;View decor=a.getWindow().getDecorView();Bitmap image=Bitmap.createBitmap(decor.getWidth(),decor.getHeight(),Bitmap.Config.ARGB_8888);NativeRender.draw(decor,new Canvas(image));try(var file=new FileOutputStream(new File(folder,name+".png"))){image.compress(Bitmap.CompressFormat.PNG,100,file);}image.recycle();}
    @Test public void everySharedSecondaryActivityUsesTheSameCompactReturnBar()throws Exception{
        for(String mode:new String[]{"light","dark"})for(Class<? extends ClientActivity> type:java.util.List.of(AboutActivity.class,AccountActivity.class,MembershipActivity.class,RoutesActivity.class,MessageCenterActivity.class,AnnouncementsActivity.class,SupportChatActivity.class,ThemeSettingsActivity.class,FontSettingsActivity.class,LogsActivity.class)){
            ThemePalette.appearance(context,mode);
            try(var c=Robolectric.buildActivity(type).create().start().visible()){
                layout(c.get(),393,852);check(c.get().getWindow().getDecorView());if(type==AboutActivity.class)capture(c.get(),"return140-about-"+mode);
            }
        }
    }
    public static class LongTitlePage extends ClientActivity {@Override public void onCreate(android.os.Bundle state){super.onCreate(state);page("设备与连接修复及账号安全设置");pageAction("更多操作",()->{});}}
    @Test public void narrowLargeFontAndLandscapeKeepTheTitleCenteredAndUnclipped(){
        for(int[] size:new int[][]{{393,852,1},{320,640,2},{852,393,1}}){
            RuntimeEnvironment.setQualifiers("w"+size[0]+"dp-h"+size[1]+"dp-mdpi");Configuration config=new Configuration(context.getResources().getConfiguration());config.fontScale=size[2];context.getResources().updateConfiguration(config,null);
            try(var c=Robolectric.buildActivity(LongTitlePage.class).create().start().visible()){
                layout(c.get(),size[0],size[1]);View root=c.get().getWindow().getDecorView(),back=root.findViewWithTag("floating_back");TextView title=root.findViewWithTag("page_title");int[] b=new int[2],t=new int[2];back.getLocationOnScreen(b);title.getLocationOnScreen(t);assertEquals(48,back.getWidth());assertEquals(b[1]+24,t[1]+title.getHeight()/2f,.5f);assertTrue(title.getHeight()>=title.getLayout().getHeight());assertTrue(title.getTextSize()>=18);assertTrue(title.getWidth()>0);assertEquals(10,t[0]-b[0]-back.getWidth());
            }
        }
    }
    @Test public void legacyMainHeadersAndStoreHeaderUseTheSameFactory(){
        try(var c=Robolectric.buildActivity(MainActivity.class).create().start().visible()){
            for(int page:new int[]{1,2}){ReflectionHelpers.setField(c.get(),"tab",3);ReflectionHelpers.setField(c.get(),"myPage",page);ReflectionHelpers.callInstanceMethod(c.get(),"render");layout(c.get(),393,852);check(c.get().getWindow().getDecorView());}
        }
        try(var c=Robolectric.buildActivity(ScStoreActivity.class).create().start().visible()){
            layout(c.get(),393,852);check(c.get().getWindow().getDecorView());
        }
    }
    @Test public void compactCircleKeepsA48DpTapTarget(){
        try(var c=Robolectric.buildActivity(Activity.class).setup().visible()){
            AtomicInteger clicks=new AtomicInteger();LinearLayout row=new LinearLayout(c.get());row.setPadding(16,0,0,0);row.setGravity(Gravity.CENTER_VERTICAL);View back=SoftUi.backButton(c.get(),clicks::incrementAndGet);row.addView(back,new LinearLayout.LayoutParams(48,48));c.get().setContentView(row);row.measure(View.MeasureSpec.makeMeasureSpec(150,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(56,View.MeasureSpec.EXACTLY));row.layout(0,0,150,56);assertEquals(44,back.findViewWithTag("floating_back_surface").getWidth());
            long now=android.os.SystemClock.uptimeMillis();for(int action:new int[]{MotionEvent.ACTION_DOWN,MotionEvent.ACTION_UP}){MotionEvent event=MotionEvent.obtain(now,now,action,63,28,0);row.dispatchTouchEvent(event);event.recycle();}Shadows.shadowOf(Looper.getMainLooper()).idle();assertEquals(1,clicks.get());
        }
    }
}
