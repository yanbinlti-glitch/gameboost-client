package cn.xiaoduola.gameboost;

import android.animation.ValueAnimator;
import android.app.*;
import android.content.*;
import android.content.res.Configuration;
import android.graphics.*;
import android.os.Bundle;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.lang.reflect.*;
import java.util.TreeMap;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.util.ReflectionHelpers;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class) @Config(sdk=35) @GraphicsMode(GraphicsMode.Mode.NATIVE)
public class CleanSoftFlowTest {
    private Context context;
    @Before public void reset()throws Exception{context=RuntimeEnvironment.getApplication();context.getSharedPreferences("prototype",0).edit().clear().commit();context.getSharedPreferences("theme_palette",0).edit().clear().commit();context.getSharedPreferences("message_hub",0).edit().clear().commit();ReflectionHelpers.setStaticField(ValueAnimator.class,"sDurationScale",0f);size(393,1);account("ui-fixture@example.com");ReflectionHelpers.setStaticField(TunnelService.class,"snapshot",new TunnelService.Snapshot(TunnelService.Phase.IDLE,"","coc",99));}
    @After public void restore(){ReflectionHelpers.setStaticField(AccountClient.class,"cached",new JSONObject());ReflectionHelpers.setStaticField(ValueAnimator.class,"sDurationScale",1f);}
    private void account(String email)throws Exception{JSONObject membership=new JSONObject().put("tier",2).put("label","SVIP").put("current_until",System.currentTimeMillis()/1000d+86400*50);ReflectionHelpers.setStaticField(AccountClient.class,"cached",new JSONObject().put("account",new JSONObject().put("email",email)).put("account_profile",new JSONObject().put("membership",membership)));}
    private void size(int width,float scale){RuntimeEnvironment.setQualifiers("w"+width+"dp-h852dp-mdpi");Configuration c=context.getResources().getConfiguration();c.fontScale=scale;context.getResources().updateConfiguration(c,null);ThemePalette.reload(context);}
    private void render(View decor,String name,int w,int h)throws Exception{decor.measure(View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(h,View.MeasureSpec.EXACTLY));decor.layout(0,0,w,h);decor.setAlpha(1);String output=System.getProperty("gb.qa.output");if(output!=null){Bitmap image=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);NativeRender.draw(decor,new Canvas(image));try(FileOutputStream out=new FileOutputStream(new File(output,"clean-"+name+".png"))){image.compress(Bitmap.CompressFormat.PNG,100,out);}image.recycle();}}
    @Test public void auxiliaryPagesAndDialogsRenderInBothAppearances()throws Exception{
        for(String mode:new String[]{"light","dark"}){ThemePalette.appearance(context,mode);
            try(var c=Robolectric.buildActivity(MainActivity.class).create().start()){
                Method nav=MainActivity.class.getDeclaredMethod("navigate",int.class,int.class);nav.setAccessible(true);nav.invoke(c.get(),3,2);try(var about=Robolectric.buildActivity(AboutActivity.class).create().start().visible()){render(about.get().getWindow().getDecorView(),mode+"-about",393,852);}
                MotionDialog redeem=RedeemDialog.show(c.get(),()->{});View redeemRoot=redeem.getWindow().getDecorView();redeemRoot.measure(View.MeasureSpec.makeMeasureSpec(393,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(600,View.MeasureSpec.AT_MOST));render(redeemRoot,mode+"-redeem",393,redeemRoot.getMeasuredHeight());EditText input=redeem.getWindow().getDecorView().findViewWithTag("redeem_input");assertFalse(input.isSaveEnabled());redeem.dismissImmediately();
                AppUpdateController update=new AppUpdateController(c.get());update.manual(new JSONObject().put("version_code",100).put("version_name","1.0.0").put("size",20*1048576).put("changelog","更新说明（本地截图夹具）\n1. 全新明暗外观\n2. 优化原生页面布局\n3. 保留现有加速连接"));Dialog dialog=ReflectionHelpers.getField(update,"dialog");render(dialog.getWindow().getDecorView(),mode+"-update",360,530);assertTrue(update.showing());update.close();
            }
            try(var c=Robolectric.buildActivity(SupportChatActivity.class).create().start()){
                TreeMap<Long,JSONObject> rows=ReflectionHelpers.getField(c.get(),"messages");rows.put(1L,new JSONObject().put("id",1).put("sender","staff").put("body","您好，请问您遇到什么问题？"));rows.put(2L,new JSONObject().put("id",2).put("sender","customer").put("body","请帮我查看线路状态"));rows.put(3L,new JSONObject().put("id",3).put("sender","staff").put("body","可点击发送诊断，把当前线路和连接状态发给客服。"));Method draw=SupportChatActivity.class.getDeclaredMethod("draw",boolean.class);draw.setAccessible(true);draw.invoke(c.get(),false);View decor=c.get().getWindow().getDecorView();render(decor,mode+"-support",393,852);View footer=decor.findViewWithTag("fixed_checkout");assertTrue(footer.getBottom()<=852);assertTrue(footer.getHeight()>=64);
            }
        }
    }
    @Test public void profileLastRowCanScrollFullyAboveFloatingBar()throws Exception{
        for(String mode:new String[]{"light","dark"})for(float scale:new float[]{1,2}){size(scale==1?393:320,scale);ThemePalette.appearance(context,mode);try(var c=Robolectric.buildActivity(MainActivity.class).create().start()){View decor=c.get().getWindow().getDecorView();decor.findViewWithTag("nav_3").performClick();int w=scale==1?393:320;render(decor,mode+"-profile-before-scroll-"+w,w,852);ScrollView scroll=decor.findViewWithTag("page_scroll");scroll.scrollTo(0,Math.max(0,scroll.getChildAt(0).getHeight()-scroll.getHeight()));render(decor,mode+"-profile-bottom-"+w,w,852);View row=decor.findViewWithTag("profile_menu_3"),bar=decor.findViewWithTag("bottom_nav");Rect last=new Rect(),nav=new Rect();assertTrue(row.getGlobalVisibleRect(last));assertTrue(bar.getGlobalVisibleRect(nav));assertEquals(row.getHeight(),last.height());assertTrue(last.bottom<nav.top);}}
    }
    @Test public void statusBarsAndProviderChangeWhileConnectionGenerationStaysStable()throws Exception{
        TunnelService.Snapshot connection=new TunnelService.Snapshot(TunnelService.Phase.CONNECTED,"中转护航","coc",99);ReflectionHelpers.setStaticField(TunnelService.class,"snapshot",connection);
        try(var c=Robolectric.buildActivity(MainActivity.class).create().start()){for(String mode:new String[]{"light","dark"}){ThemePalette.appearance(context,mode);ThemeApplication.systemBars(c.get());boolean light=(c.get().getWindow().getDecorView().getSystemUiVisibility()&View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR)!=0;assertEquals(mode.equals("light"),light);Bundle snap=context.getContentResolver().call(android.net.Uri.parse("content://"+context.getPackageName()+".theme"),"palette",null,null);assertEquals(mode.equals("dark"),snap.getBoolean("dark"));assertSame(connection,TunnelService.status());assertNull(shadowOf(RuntimeEnvironment.getApplication()).getNextStartedService());}}
    }
    @Test public void drawerSelectionRejectsChangedAccountAndLockedRoutes()throws Exception{
        JSONObject current=new JSONObject().put("id","selected").put("name","🇮🇩 印度尼西亚").put("usable",true);AccountClient.select(context,current);
        try(var c=Robolectric.buildActivity(MainActivity.class).create().start()){
            RouteSheet sheet=new RouteSheet(c.get(),()->fail("same route cannot be applied"));sheet.render(new JSONArray().put(current));MotionDialog d=ReflectionHelpers.getField(sheet,"dialog");d.getWindow().getDecorView().findViewWithTag("sheet_route:selected").performClick();assertEquals("selected",AccountClient.selected(context));sheet.close();
            RouteSheet stale=new RouteSheet(c.get(),()->fail("stale account cannot select"));stale.render(new JSONArray().put(new JSONObject().put("id","other").put("name","🇯🇵 日本").put("usable",true)));MotionDialog sd=ReflectionHelpers.getField(stale,"dialog");account("changed@example.com");sd.getWindow().getDecorView().findViewWithTag("sheet_route:other").performClick();assertEquals("selected",AccountClient.selected(context));stale.close();
            RouteSheet locked=new RouteSheet(c.get(),()->fail("locked route cannot select"));locked.render(new JSONArray().put(new JSONObject().put("id","locked").put("name","🇭🇰 香港").put("usable",true).put("locked",true)));MotionDialog ld=ReflectionHelpers.getField(locked,"dialog");ld.getWindow().getDecorView().findViewWithTag("sheet_route:locked").performClick();assertEquals(MembershipActivity.class.getName(),shadowOf(c.get()).getNextStartedActivity().getComponent().getClassName());assertEquals("selected",AccountClient.selected(context));locked.close();
        }
    }
}
