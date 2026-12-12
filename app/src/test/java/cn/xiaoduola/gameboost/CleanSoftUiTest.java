package cn.xiaoduola.gameboost;

import android.animation.ValueAnimator;
import android.content.*;
import android.content.res.Configuration;
import android.graphics.*;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.lang.reflect.*;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.*;
import org.robolectric.util.ReflectionHelpers;
import static org.junit.Assert.*;

/** Native Android/Skia fixtures, never represented as phone acceptance. */
@RunWith(RobolectricTestRunner.class) @Config(sdk=35) @GraphicsMode(GraphicsMode.Mode.NATIVE)
public class CleanSoftUiTest {
    private Context context;
    static void field(Object owner,String name,Object value)throws Exception{Field f=owner.getClass().getDeclaredField(name);f.setAccessible(true);f.set(owner,value);}
    static void global(Class<?> owner,String name,Object value)throws Exception{Field f=owner.getDeclaredField(name);f.setAccessible(true);f.set(null,value);}
    static void call(Object o,String name)throws Exception{Method m=o.getClass().getDeclaredMethod(name);m.setAccessible(true);m.invoke(o);}
    @Before public void reset()throws Exception{context=RuntimeEnvironment.getApplication();context.getSharedPreferences("prototype",0).edit().clear().commit();context.getSharedPreferences("theme_palette",0).edit().clear().commit();ReflectionHelpers.setStaticField(ValueAnimator.class,"sDurationScale",0f);size(393,852,1);ThemePalette.appearance(context,"light");global(AccountClient.class,"cached",new JSONObject());global(TunnelService.class,"snapshot",new TunnelService.Snapshot(TunnelService.Phase.IDLE,"","coc",7));global(ProbeRunner.class,"snapshot",new ProbeRunner.Snapshot(new ProbeStats.Result("—","—","—","未连接"),"未检测"));}
    @After public void restore()throws Exception{global(AccountClient.class,"cached",new JSONObject());ThemePalette.appearance(context,"system");ThemePalette.select(context,"default",false);ReflectionHelpers.setStaticField(ValueAnimator.class,"sDurationScale",1f);}
    private void size(int width,int height,float scale){RuntimeEnvironment.setQualifiers("w"+width+"dp-h"+height+"dp-mdpi");Configuration config=context.getResources().getConfiguration();config.fontScale=scale;context.getResources().updateConfiguration(config,null);ThemePalette.reload(context);}
    private JSONObject node(String id,String name)throws Exception{return new JSONObject().put("id",id).put("name",name).put("tier",2).put("usable",true).put("locked",false);}
    private void account()throws Exception{JSONObject profile=new JSONObject().put("profile",new JSONObject().put("nickname","小哆啦").put("avatar","bell")).put("membership",new JSONObject().put("tier",2).put("label","SVIP").put("current_until",System.currentTimeMillis()/1000d+50*86400)).put("devices",new JSONArray().put(new JSONObject().put("id","local").put("name","Android 当前设备").put("enabled",1)).put(new JSONObject().put("id","other").put("name","Android 另一台设备").put("enabled",1))).put("max_devices",3);global(AccountClient.class,"cached",new JSONObject().put("account",new JSONObject().put("email","ui-fixture@example.com")).put("account_device_id","local").put("account_profile",profile));AccountClient.select(context,node("id","🇮🇩 印度尼西亚"));}
    private View draw(android.app.Activity a,String name,int w,int h)throws Exception{return draw(a.getWindow().getDecorView(),name,w,h);}
    private View draw(View decor,String name,int w,int h)throws Exception{decor.measure(View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(h,View.MeasureSpec.EXACTLY));decor.layout(0,0,w,h);decor.setAlpha(1);decor.setTranslationY(0);String output=System.getProperty("gb.qa.output");if(output!=null){File dir=new File(output);dir.mkdirs();Bitmap image=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);NativeRender.draw(decor,new Canvas(image));try(FileOutputStream f=new FileOutputStream(new File(dir,"clean-"+name+".png"))){image.compress(Bitmap.CompressFormat.PNG,100,f);}image.recycle();}return decor;}
    private String text(View view){String result=view instanceof TextView?((TextView)view).getText().toString():"";if(view instanceof ViewGroup g)for(int i=0;i<g.getChildCount();i++)result+="\n"+text(g.getChildAt(i));return result;}
    private void catalog(MembershipActivity a)throws Exception{call(a,"render");}
    @Test public void appearanceMatrixFollowsSystemWithoutChangingBrand()throws Exception{
        assertEquals(0xFFEEF2F7,ThemePalette.current().bg);assertEquals(0xFFFFFFFF,ThemePalette.current().surface);ThemePalette.select(context,"coc",false);ThemePalette.appearance(context,"dark");assertEquals("coc",ThemePalette.current().id);assertEquals(0xFF0D1117,ThemePalette.current().bg);assertEquals(0xFF171E29,ThemePalette.current().surface);assertEquals(ThemePalette.GAME_COC,ThemePalette.current().brand);
        ThemePalette.appearance(context,"system");Configuration c=context.getResources().getConfiguration();c.uiMode=(c.uiMode&~Configuration.UI_MODE_NIGHT_MASK)|Configuration.UI_MODE_NIGHT_YES;context.getResources().updateConfiguration(c,null);ThemePalette.reload(context);assertTrue(ThemePalette.current().dark);ThemePalette.appearance(context,"light");assertFalse(ThemePalette.current().dark);assertEquals("light",ThemePalette.appearance(context));Bundle snap=context.getContentResolver().call(android.net.Uri.parse("content://"+context.getPackageName()+".theme"),"palette",null,null);assertFalse(snap.getBoolean("dark"));assertEquals("light",snap.getString("appearance"));
    }
    @Test public void lightAndDarkCoreScreensRender()throws Exception{
        for(String mode:new String[]{"light","dark"}){ThemePalette.appearance(context,mode);account();
            try(ActivityController<MainActivity> c=Robolectric.buildActivity(MainActivity.class).create().start()){
                MainActivity a=c.get();View decor=draw(a,mode+"-home",393,852);assertNull(decor.findViewWithTag("network_separator"));assertEquals(View.GONE,decor.findViewWithTag("network_wave").getVisibility());assertFalse(decor.findViewWithTag("selected_game_card").isClickable());View nav=decor.findViewWithTag("bottom_nav");int[] at=new int[2];nav.getLocationOnScreen(at);assertTrue(nav.getLeft()>=16);assertTrue(nav.getBottom()<=842);
                for(int i=1;i<4;i++){decor.findViewWithTag("nav_"+i).performClick();draw(a,mode+new String[]{"","-games","-tools","-profile"}[i],393,852);assertFalse(text(decor).contains("白名单后补"));}
            }
            try(ActivityController<AccountActivity> c=Robolectric.buildActivity(AccountActivity.class,new Intent(context,AccountActivity.class).putExtra("page","settings")).create().start()){View d=draw(c.get(),mode+"-settings",393,852);assertTrue(d.findViewWithTag("appearance_"+mode).isSelected());assertTrue(text(d).contains("主题与外观"));}
            try(ActivityController<MembershipActivity> c=Robolectric.buildActivity(MembershipActivity.class).create().start()){catalog(c.get());View d=draw(c.get(),mode+"-membership",393,852);assertFalse(text(d).contains("¥"));assertTrue(text(d).contains("立即兑换"));assertFalse(text(d).contains("立即开通"));assertTrue(text(d).contains("卡密兑换"));}
            try(ActivityController<RoutesActivity> c=Robolectric.buildActivity(RoutesActivity.class).create().start()){c.get().renderNodes(new JSONArray().put(node("hk","🇭🇰 香港 SVIP 01")).put(node("id","🇮🇩 印度尼西亚 SVIP 02")).put(node("jp","🇯🇵 日本 SVIP 03")));draw(c.get(),mode+"-routes",393,852);assertTrue(c.get().getWindow().getDecorView().findViewWithTag("route_flag:id") instanceof FlagView);}
            try(ActivityController<MessageCenterActivity> c=Robolectric.buildActivity(MessageCenterActivity.class).create().start()){draw(c.get(),mode+"-messages",393,852);}
            try(ActivityController<AccountActivity> c=Robolectric.buildActivity(AccountActivity.class,new Intent(context,AccountActivity.class).putExtra("page","devices")).create().start()){draw(c.get(),mode+"-devices",393,852);}
            try(ActivityController<MainActivity> c=Robolectric.buildActivity(MainActivity.class).create().start()){RouteSheet sheet=new RouteSheet(c.get(),()->{});sheet.show();sheet.render(new JSONArray().put(node("hk","🇭🇰 香港")).put(node("id","🇮🇩 印度尼西亚")).put(node("sg","🇸🇬 新加坡")));MotionDialog dialog=ReflectionHelpers.getField(sheet,"dialog");draw(dialog.getWindow().getDecorView(),mode+"-route-sheet",393,430);sheet.close();}
            global(AccountClient.class,"cached",new JSONObject());for(String purpose:new String[]{"login","register","reset"})try(ActivityController<AccountActivity> c=Robolectric.buildActivity(AccountActivity.class,new Intent(context,AccountActivity.class).putExtra("page",purpose)).create().start()){View d=draw(c.get(),mode+"-"+purpose,393,852);assertFalse(text(d).contains("查看协议与隐私说明"));assertTrue(text(d).contains("《用户协议》"));}
        }
    }
    @Test public void narrowLargeTextAndLandscapeKeepCheckoutAndNavVisible()throws Exception{
        for(String mode:new String[]{"light","dark"})for(int[] viewport:new int[][]{{320,852,2},{740,393,1}}){int w=viewport[0],h=viewport[1];size(w,h,viewport[2]);ThemePalette.appearance(context,mode);account();String label=mode+"-"+w+"-font"+viewport[2];
            try(ActivityController<MainActivity> c=Robolectric.buildActivity(MainActivity.class).create().start()){View d=draw(c.get(),label+"-home",w,h);View nav=d.findViewWithTag("bottom_nav");assertTrue(nav.getHeight()>48);assertTrue(nav.getBottom()<=h);ScrollView scroll=d.findViewWithTag("page_scroll");assertTrue(scroll.getHeight()>100);c.get().getWindow().getDecorView().findViewWithTag("nav_3").performClick();draw(c.get(),label+"-profile",w,h);}
            try(ActivityController<MembershipActivity> c=Robolectric.buildActivity(MembershipActivity.class).create().start()){catalog(c.get());View d=draw(c.get(),label+"-membership",w,h);assertNotNull(d.findViewWithTag("membership_summary"));assertNull(d.findViewWithTag("membership_purchase"));}
        }
    }
    @Test public void reducedMotionAndAllSwordStatesRenderWithoutAnimator()throws Exception{for(String mode:new String[]{"light","dark"}){ThemePalette.appearance(context,mode);for(DemoConnection.State state:DemoConnection.State.values()){AccelerationButtonView v=new AccelerationButtonView(context);v.setState(state);v.setHostActive(true);draw(v,mode+"-swords-"+state,320,340);assertNull(ReflectionHelpers.getField(v,"animator"));assertTrue(text(v).contains(state==DemoConnection.State.CONNECTED?"打开游戏":state==DemoConnection.State.CONNECTING?"连接中":state==DemoConnection.State.IDLE?"开始加速":"正在停止"));}}}
}
