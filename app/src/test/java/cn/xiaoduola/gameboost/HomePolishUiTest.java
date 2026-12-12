package cn.xiaoduola.gameboost;

import android.animation.ValueAnimator;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.*;
import android.os.SystemClock;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.lang.reflect.*;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.util.ReflectionHelpers;
import static org.junit.Assert.*;

/** Geometry and native pixel evidence for the 0.8.1 home alignment. */
@RunWith(RobolectricTestRunner.class) @Config(sdk=35) @GraphicsMode(GraphicsMode.Mode.NATIVE)
public class HomePolishUiTest {
    private Context app;
    @Before public void reset()throws Exception{
        app=RuntimeEnvironment.getApplication();app.getSharedPreferences("prototype",0).edit().clear().commit();app.getSharedPreferences("message_hub",0).edit().clear().commit();
        ReflectionHelpers.setStaticField(ValueAnimator.class,"sDurationScale",0f);size(393,852,1);
        ReflectionHelpers.setStaticField(AccountClient.class,"cached",new JSONObject().put("account",new JSONObject().put("email","home-fixture@example.com")));
        AccountClient.select(app,new JSONObject().put("id","sample").put("name","🇮🇩 印度尼西亚"));
    }
    @After public void restore(){ReflectionHelpers.setStaticField(AccountClient.class,"cached",new JSONObject());ReflectionHelpers.setStaticField(ValueAnimator.class,"sDurationScale",1f);}
    private void size(int w,int h,float font){RuntimeEnvironment.setQualifiers("w"+w+"dp-h"+h+"dp-mdpi");Configuration c=app.getResources().getConfiguration();c.fontScale=font;app.getResources().updateConfiguration(c,null);}
    private void status(TunnelService.Phase phase)throws Exception{
        ReflectionHelpers.setStaticField(TunnelService.class,"snapshot",new TunnelService.Snapshot(phase,"加速稳定 · 中转护航","coc",18));
        ReflectionHelpers.setStaticField(TunnelService.class,"traffic",new TunnelService.TrafficSnapshot(18,SystemClock.elapsedRealtime(),12698,88269));
        ReflectionHelpers.setStaticField(ProbeRunner.class,"snapshot",new ProbeRunner.Snapshot(new ProbeStats.Result(phase==TunnelService.Phase.CONNECTED?"38":"—",phase==TunnelService.Phase.CONNECTED?"2":"—",phase==TunnelService.Phase.CONNECTED?"0":"—","测试夹具"),"203.0.113.24"));
    }
    private void update(MainActivity a)throws Exception{Method m=MainActivity.class.getDeclaredMethod("updateHomeState");m.setAccessible(true);m.invoke(a);}
    private View render(MainActivity a,String name,int width,int height)throws Exception{
        LinearLayout root=ReflectionHelpers.getField(a,"root");root.setPadding(0,24,0,24);
        View decor=a.getWindow().getDecorView();decor.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(height,View.MeasureSpec.EXACTLY));decor.layout(0,0,width,height);decor.setAlpha(1);
        String folder=System.getProperty("gb.qa.output");if(folder!=null){File dir=new File(folder);dir.mkdirs();Bitmap image=Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888);NativeRender.draw(decor,new Canvas(image));try(FileOutputStream out=new FileOutputStream(new File(dir,"home081-"+name+".png"))){image.compress(Bitmap.CompressFormat.PNG,100,out);}image.recycle();}return decor;
    }
    private Rect bounds(View v){Rect r=new Rect();assertTrue(v.getGlobalVisibleRect(r));return r;}
    @Test public void coreStatesKeepExactGeometryAndFourteenDpBottomGap()throws Exception{
        for(String mode:new String[]{"light","dark"}){ThemePalette.appearance(app,mode);status(TunnelService.Phase.IDLE);
            try(var c=Robolectric.buildActivity(MainActivity.class).create().start()){
                Rect previousCard=null,previousHero=null,previousButton=null;
                for(TunnelService.Phase phase:new TunnelService.Phase[]{TunnelService.Phase.IDLE,TunnelService.Phase.CONNECTING,TunnelService.Phase.WARMING_UP,TunnelService.Phase.CONNECTED}){
                    status(phase);update(c.get());View d=render(c.get(),mode+"-"+phase,393,852);
                    assertEquals(50,d.findViewWithTag("selected_game_card").getHeight());assertEquals(32,d.findViewWithTag("home_route_selector").getHeight());assertEquals(40,d.findViewWithTag("home_message_button").getHeight());
                    TextView title=d.findViewWithTag("page_title");assertEquals(22,title.getTextSize(),.01f);assertEquals(58,d.findViewWithTag("bottom_nav").getHeight());
                    for(int i=0;i<3;i++){assertEquals(62,d.findViewWithTag("metric_cell_"+i).getHeight());TextView number=d.findViewWithTag("metric_"+i);assertEquals(1,number.getLayout().getLineCount());assertEquals(0,number.getLayout().getEllipsisCount(0));}
                    for(int i=0;i<4;i++)assertNull(d.findViewWithTag("nav_"+i).getBackground());
                    Rect card=bounds(d.findViewWithTag("network_panel")),nav=bounds(d.findViewWithTag("bottom_nav")),hero=bounds(d.findViewWithTag("home_hero")),button=bounds(d.findViewWithTag("game_action"));
                    assertEquals(14,nav.top-card.bottom);assertEquals(136,button.width());assertEquals(40,button.height());
                    if(previousCard!=null){assertEquals(previousCard,card);assertEquals(previousHero,hero);assertEquals(previousButton,button);}previousCard=card;previousHero=hero;previousButton=button;
                    TextView action=d.findViewWithTag("game_action");assertEquals(phase==TunnelService.Phase.CONNECTED?"打开游戏":phase==TunnelService.Phase.IDLE?"开始加速":"连接中...",action.getText().toString());
                    assertEquals(phase==TunnelService.Phase.CONNECTED?View.VISIBLE:View.INVISIBLE,d.findViewWithTag("home_stop").getVisibility());
                    if(phase==TunnelService.Phase.CONNECTED){assertEquals("38 ms",((TextView)d.findViewWithTag("metric_0")).getText().toString());assertEquals("0%",((TextView)d.findViewWithTag("metric_2")).getText().toString());}
                }
            }
        }
    }
    @Test public void compactAndLargeTextKeepConnectedCardAboveNavigation()throws Exception{
        for(String mode:new String[]{"light","dark"})for(int[] viewport:new int[][]{{360,780,1},{393,852,2},{320,740,2}}){
            int w=viewport[0],h=viewport[1];size(w,h,viewport[2]);ThemePalette.appearance(app,mode);status(TunnelService.Phase.CONNECTED);
            try(var c=Robolectric.buildActivity(MainActivity.class).create().start()){
                View d=render(c.get(),mode+"-"+w+"-font"+viewport[2],w,h);ScrollView scroll=d.findViewWithTag("page_scroll");scroll.scrollTo(0,Math.max(0,scroll.getChildAt(0).getHeight()-scroll.getHeight()));d=render(c.get(),mode+"-"+w+"-font"+viewport[2]+"-bottom",w,h);
                Rect card=bounds(d.findViewWithTag("network_panel")),nav=bounds(d.findViewWithTag("bottom_nav"));assertEquals(d.findViewWithTag("network_panel").getHeight(),card.height());assertTrue(nav.top-card.bottom>=14);
                TextView open=d.findViewWithTag("game_action");assertEquals("打开游戏",open.getText().toString());assertEquals(open.length(),open.getLayout().getLineEnd(open.getLayout().getLineCount()-1));
            }
        }
    }
    private Rect inkBounds(View v){
        Bitmap image=Bitmap.createBitmap(v.getWidth(),v.getHeight(),Bitmap.Config.ARGB_8888);NativeRender.draw(v,new Canvas(image));int left=image.getWidth(),top=image.getHeight(),right=-1,bottom=-1;
        for(int y=0;y<image.getHeight();y++)for(int x=0;x<image.getWidth();x++)if(Color.alpha(image.getPixel(x,y))>64){left=Math.min(left,x);top=Math.min(top,y);right=Math.max(right,x);bottom=Math.max(bottom,y);}
        image.recycle();assertTrue(right>=left&&bottom>=top);return new Rect(left,top,right+1,bottom+1);
    }
    private void centeredInk(View v){Rect ink=inkBounds(v);assertEquals("glyph center for "+v.getTag(),v.getHeight()/2f,ink.exactCenterY(),1.1f);}
    @Test public void routeAndDashboardGlyphsShareTheRealHorizontalMidline()throws Exception{
        for(String mode:new String[]{"light","dark"})for(float font:new float[]{1,2}){
            size(393,852,font);ThemePalette.appearance(app,mode);status(TunnelService.Phase.CONNECTED);
            try(var c=Robolectric.buildActivity(MainActivity.class).create().start()){
                View d=render(c.get(),mode+"-aligned-font"+(int)font,393,852);LinearLayout pill=d.findViewWithTag("home_route_selector");TextView country=d.findViewWithTag("home_route_name"),arrow=d.findViewWithTag("home_route_arrow"),game=d.findViewWithTag("selected_game_name");
                assertEquals(android.view.ViewGroup.LayoutParams.WRAP_CONTENT,pill.getLayoutParams().width);assertEquals(32,pill.getHeight());assertEquals(10,pill.getPaddingLeft());assertEquals(10,pill.getPaddingRight());assertFalse(country.getIncludeFontPadding());assertFalse(arrow.getIncludeFontPadding());assertFalse(game.getIncludeFontPadding());
                View flag=pill.getChildAt(0);assertEquals(6,country.getLeft()-flag.getRight());assertEquals(4,arrow.getLeft()-country.getRight());assertTrue("wrap width follows rendered country text",country.getWidth()-country.getPaint().measureText(country.getText().toString())<=2);centeredInk(country);centeredInk(arrow);centeredInk(game);
                assertEquals(pill.getHeight()/2f,flag.getTop()+flag.getHeight()/2f,.01f);assertEquals(LinearLayout.HORIZONTAL,((LinearLayout)d.findViewWithTag("dashboard_exit")).getOrientation());
                for(String tag:new String[]{"metrics_bolt","metrics_status","traffic_rates"})centeredInk(d.findViewWithTag(tag));
                View bolt=d.findViewWithTag("metrics_bolt");Rect boltInk=inkBounds(bolt);assertEquals(bolt.getWidth()/2f,boltInk.exactCenterX(),1.1f);
                for(int i=0;i<3;i++){LinearLayout cell=d.findViewWithTag("metric_cell_"+i);assertFalse(((TextView)cell.getChildAt(0)).getIncludeFontPadding());assertFalse(((TextView)cell.getChildAt(1)).getIncludeFontPadding());assertEquals(cell.getChildAt(0).getTop(),cell.getHeight()-cell.getChildAt(1).getBottom());}
                java.lang.reflect.Field desired=AccelerationButtonView.class.getDeclaredField("preferredDiameterDp");desired.setAccessible(true);assertEquals(Math.min(393*.66f,256f),desired.getFloat(d.findViewWithTag("home_power")),.01f);
            }
        }
    }
    @Test public void bladeHasStraightGoldGuardAndBlueHaloHasVisibleOutsidePixels()throws Exception{
        ThemePalette.appearance(app,"light");AccelerationButtonView power=new AccelerationButtonView(app);power.measure(View.MeasureSpec.makeMeasureSpec(320,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(340,View.MeasureSpec.EXACTLY));power.layout(0,0,320,340);
        Bitmap image=Bitmap.createBitmap(320,340,Bitmap.Config.ARGB_8888);image.eraseColor(0xFFF5F7FA);NativeRender.draw(power,new Canvas(image));int halo=image.getPixel(300,159);assertTrue("visible blue halo outside radius 128",Color.blue(halo)-Color.red(halo)>20);assertEquals(136,power.actionView().getWidth());assertEquals(20f,(340-52+238f*256/212f)/2f-power.actionView().getTop(),.55f);assertEquals(10,power.findViewWithTag("home_stop").getTop()-power.actionView().getBottom());
        image.eraseColor(Color.TRANSPARENT);Method sword=AccelerationButtonView.class.getDeclaredMethod("sword",Canvas.class,float.class,float.class,boolean.class);sword.setAccessible(true);sword.invoke(power,new Canvas(image),0f,0f,false);
        for(int x=128;x<=172;x++){int gold=image.getPixel(x,167);assertTrue("unbroken horizontal gold face at x="+x,Color.alpha(gold)>230&&Color.red(gold)-Color.blue(gold)>30);}
        assertTrue("round gold pommel",Color.alpha(image.getPixel(150,213))>230);image.recycle();
    }
}
