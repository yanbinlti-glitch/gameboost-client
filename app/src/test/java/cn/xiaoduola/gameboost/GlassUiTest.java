package cn.xiaoduola.gameboost;

import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ScrollView;
import android.widget.TextView;
import java.io.File;
import java.io.FileOutputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

/** Native rendering of the six approved surfaces; fixtures never contact a platform. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=35)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class GlassUiTest {
    @Before public void reset() throws Exception {
        RuntimeEnvironment.getApplication().getSharedPreferences("prototype",0).edit().clear().commit();
        setStatic(AccountClient.class,"cached",new JSONObject());
        setStatic(TunnelService.class,"snapshot",new TunnelService.Snapshot(TunnelService.Phase.IDLE,"",null,1));
        setStatic(ProbeRunner.class,"snapshot",new ProbeRunner.Snapshot(new ProbeStats.Result("—","—","—","未连接"),"未检测"));
        size(393,1f);
        PackageInfo installed=new PackageInfo();installed.packageName=GameCatalog.ALL[0].packageName;
        installed.applicationInfo=new ApplicationInfo();installed.applicationInfo.packageName=installed.packageName;installed.applicationInfo.enabled=true;
        shadowOf(RuntimeEnvironment.getApplication().getPackageManager()).installPackage(installed);
    }
    private static void setStatic(Class<?> owner,String name,Object value)throws Exception{Field field=owner.getDeclaredField(name);field.setAccessible(true);field.set(null,value);}
    private void size(int width,float scale){RuntimeEnvironment.setQualifiers("w"+width+"dp-h852dp-mdpi");Configuration config=RuntimeEnvironment.getApplication().getResources().getConfiguration();config.fontScale=scale;RuntimeEnvironment.getApplication().getResources().updateConfiguration(config,null);}
    private JSONObject fixtures() throws Exception {
        JSONObject local=new JSONObject().put("id","local").put("name","Android 客户端").put("enabled",1).put("last_seen",1793952000);
        JSONObject remote=new JSONObject().put("id","remote").put("name","Android 客户端").put("enabled",1).put("last_seen",1793951900);
        JSONObject profile=new JSONObject().put("profile",new JSONObject().put("nickname","小哆啦").put("avatar","bell"))
                .put("membership",new JSONObject().put("label","SVIP").put("tier",2)).put("devices",new JSONArray().put(local).put(remote)).put("max_devices",3);
        JSONObject state=new JSONObject().put("account",new JSONObject().put("email","ui-fixture@example.com")).put("account_device_id","local").put("account_profile",profile);
        setStatic(AccountClient.class,"cached",state);return profile;
    }
    private JSONObject node(String id,String name,int tier)throws Exception{return new JSONObject().put("id",id).put("name",name).put("tier",tier).put("usable",true).put("locked",false);}
    private void draw(View decor,String name,int width)throws Exception{
        int height=Math.round(852f*width/decor.getResources().getConfiguration().screenWidthDp);
        decor.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(height,View.MeasureSpec.EXACTLY));decor.layout(0,0,width,height);
        String output=System.getProperty("gb.qa.output");if(output==null)return;
        Bitmap image=Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888);NativeRender.draw(decor,new Canvas(image));
        try(FileOutputStream stream=new FileOutputStream(new File(output,name+".png"))){image.compress(Bitmap.CompressFormat.PNG,100,stream);}finally{image.recycle();}
    }
    private String copy(View view){String result=view instanceof TextView?((TextView)view).getText()+"\n":"";if(view instanceof ViewGroup)for(int i=0;i<((ViewGroup)view).getChildCount();i++)result+=copy(((ViewGroup)view).getChildAt(i));return result;}
    private void navigate(MainActivity activity, int tab) {
        activity.getWindow().getDecorView().findViewWithTag("nav_" + tab).performClick();
    }
    @Test public void sixReferencePagesRenderAndHomeHasOneNetworkContainer() throws Exception {
        fixtures();
        try(ActivityController<MainActivity> controller=Robolectric.buildActivity(MainActivity.class).create().start()){
            MainActivity activity=controller.get();AccountClient.select(activity,node("vip","🇮🇩 印尼直连",1));
            Method update=MainActivity.class.getDeclaredMethod("updateHomeState");update.setAccessible(true);update.invoke(activity);
            View decor=activity.getWindow().getDecorView();draw(decor,"reference-home",393);
            assertNotNull(decor.findViewWithTag("home_route_selector"));assertFalse(decor.findViewWithTag("selected_game_card").isClickable());
            assertSame(decor.findViewWithTag("network_panel"),decor.findViewWithTag("metrics_card").getParent());
            assertFalse(copy(decor).contains("103.111"));
            for(int tab=1;tab<=3;tab++){
                navigate(activity,tab);draw(decor,new String[]{"","reference-games","reference-tools","reference-profile"}[tab],393);
                if(tab==3){View member=decor.findViewWithTag("membership_card");assertTrue("texture must not impose its pixel height",member.getMeasuredHeight()<=200);assertTrue(member.getMeasuredHeight()>=90);}
            }
        }
        try(ActivityController<RoutesActivity> controller=Robolectric.buildActivity(RoutesActivity.class).create().start()){
            RoutesActivity activity=controller.get();
            activity.renderNodes(new JSONArray().put(node("free","🇺🇸 美国直连",0).put("latency_host","us.example.com"))
                    .put(node("vip","🇮🇩 印尼直连",1).put("latency_host","id.example.com")));
            long now=SystemClock.elapsedRealtime();
            activity.applyLatency("us.example.com",55,now);
            activity.applyLatency("id.example.com",42,now);
            View decor=activity.getWindow().getDecorView();draw(decor,"reference-routes",393);
            assertFalse(copy(decor).lines().anyMatch("刷新"::equals));
            View flag=decor.findViewWithTag("route_flag:free");
            TextView title=decor.findViewWithTag("route_title:free");
            View latency=decor.findViewWithTag("route_latency:free");
            assertEquals("美国直连",title.getText().toString());
            assertTrue(((View)title.getParent()).getLeft()>flag.getRight());
            assertEquals(title.getLeft(),latency.getLeft());
            assertTrue(latency.getTop()>title.getBottom());
        }
        Intent devices=new Intent(RuntimeEnvironment.getApplication(),AccountActivity.class).putExtra("page","devices");
        try(ActivityController<AccountActivity> controller=Robolectric.buildActivity(AccountActivity.class,devices).create().start()){
            AccountActivity activity=controller.get();
            View decor=activity.getWindow().getDecorView();draw(decor,"reference-devices",393);
            assertTrue(copy(decor).contains("2 / 3"));assertFalse(copy(decor).contains("点击设备查看详情"));
            assertFalse(copy(decor).lines().anyMatch("刷新"::equals));
            ScrollView scroll=(ScrollView)activity.content.getParent();
            PullRefreshLayout layout=(PullRefreshLayout)scroll.getParent();
            assertTrue(layout.createAccessibilityNodeInfo().getActionList().stream()
                    .anyMatch(action -> "刷新".contentEquals(action.getLabel()==null?"":action.getLabel())));
        }
    }
    @Test public void routeRowsUseOnlyTheirOwnFreshIngressSampleBeforeConnecting()throws Exception{
        fixtures();
        try(ActivityController<RoutesActivity> controller=Robolectric.buildActivity(RoutesActivity.class).create()){
            RoutesActivity activity=controller.get();
            activity.renderNodes(new JSONArray().put(node("free","美国直连",0).put("latency_host","us.example.com"))
                    .put(node("vip","印尼直连",1).put("latency_host","id.example.com"))
                    .put(node("same","共用印尼入口",1).put("latency_host","id.example.com"))
                    .put(node("locked","锁定线路",2).put("latency_host","id.example.com").put("locked",true))
                    .put(node("legacy","旧版接口线路",0)));
            View decor=activity.getWindow().getDecorView();
            TextView vip=decor.findViewWithTag("route_latency:vip");
            TextView free=decor.findViewWithTag("route_latency:free");
            TextView shared=decor.findViewWithTag("route_latency:same");
            TextView locked=decor.findViewWithTag("route_latency:locked");
            TextView legacy=decor.findViewWithTag("route_latency:legacy");
            View original=decor.findViewWithTag("route:vip");
            long now=SystemClock.elapsedRealtime();
            activity.applyLatency("id.example.com",42,now);
            assertEquals("42 ms",vip.getText().toString());
            assertEquals("42 ms",shared.getText().toString());
            assertEquals("等待网络",free.getText().toString());
            assertEquals("—",locked.getText().toString());
            assertEquals("暂无测速",legacy.getText().toString());
            activity.applyLatency("us.example.com",-1,now);
            assertEquals("无响应",free.getText().toString());
            activity.applyLatency("id.example.com",42,now-16000);
            assertEquals("等待网络",vip.getText().toString());
            assertSame(original,decor.findViewWithTag("route:vip"));
        }
    }
    @Test public void secondaryNavigationReturnsToRequestedMainTab()throws Exception{
        Intent intent=new Intent(RuntimeEnvironment.getApplication(),MainActivity.class).putExtra("tab",2);
        try(ActivityController<MainActivity> controller=Robolectric.buildActivity(MainActivity.class,intent).create()){
            assertTrue(copy(controller.get().getWindow().getDecorView()).contains("Supercell商城"));
            assertFalse(copy(controller.get().getWindow().getDecorView()).contains("在线客服"));assertFalse(copy(controller.get().getWindow().getDecorView()).contains("连接诊断"));
            assertTrue(controller.get().getWindow().getDecorView().findViewWithTag("nav_2").isSelected());
        }
    }
    @Test public void savedPageWinsOverTheInitialTabIntent()throws Exception{
        Intent intent=new Intent(RuntimeEnvironment.getApplication(),MainActivity.class).putExtra("tab",2);
        android.os.Bundle saved=new android.os.Bundle();
        try(ActivityController<MainActivity> controller=Robolectric.buildActivity(MainActivity.class,intent).create()){
            navigate(controller.get(),0);controller.get().onSaveInstanceState(saved);
        }
        try(ActivityController<MainActivity> controller=Robolectric.buildActivity(MainActivity.class,intent).create(saved)){
            assertTrue(controller.get().getWindow().getDecorView().findViewWithTag("nav_0").isSelected());
        }
    }
    @Test public void largeFontMenusAndMetricsKeepTheirTouchTargets()throws Exception{
        size(320,2f);fixtures();
        try(ActivityController<MainActivity> controller=Robolectric.buildActivity(MainActivity.class).create().start()){
            MainActivity activity=controller.get();View decor=activity.getWindow().getDecorView();draw(decor,"reference-home-large",320);
            assertTrue(decor.findViewWithTag("home_route_selector").getMeasuredHeight()>=32);
            for(int i=0;i<3;i++){TextView metric=decor.findViewWithTag("metric_"+i);assertEquals(1,metric.getLayout().getLineCount());}
            for(int tab=1;tab<=3;tab++){navigate(activity,tab);draw(decor,new String[]{"","reference-games-large","reference-tools-large","reference-profile-large"}[tab],320);}
            assertTrue(decor.findViewWithTag("account_entry").getMeasuredHeight()>=48);
        }
    }
    @Test public void exitWaitsForRealAddressThenReplacesSpinnerWithReadyLabel()throws Exception{
        fixtures();setStatic(TunnelService.class,"snapshot",new TunnelService.Snapshot(TunnelService.Phase.CONNECTED,"中转护航","coc",1));
        try(ActivityController<MainActivity> c=Robolectric.buildActivity(MainActivity.class).create().start()){Method update=MainActivity.class.getDeclaredMethod("updateHomeState");update.setAccessible(true);View d=c.get().getWindow().getDecorView();for(String exit:new String[]{"检测中","203.0.113.24","检测失败"}){setStatic(ProbeRunner.class,"snapshot",new ProbeRunner.Snapshot(new ProbeStats.Result("38","2","0","就绪"),exit));update.invoke(c.get());draw(d,"clean-exit-"+exit.hashCode(),393);assertTrue(d.findViewWithTag("metrics_status").getContentDescription().toString().contains(exit));assertNotNull(d.findViewWithTag("dashboard_exit"));} }
    }
    @Test public void enlargedRouteKeepsDotNextToNameAtMultipleDensities()throws Exception{
        for(String density:new String[]{"mdpi","xhdpi"}){RuntimeEnvironment.setQualifiers("w393dp-h852dp-"+density);try(ActivityController<MainActivity> c=Robolectric.buildActivity(MainActivity.class).create().start()){View d=c.get().getWindow().getDecorView();float scale=d.getResources().getDisplayMetrics().density;draw(d,"clean-selector-"+density,Math.round(393*scale));View selector=d.findViewWithTag("home_route_selector");assertTrue(selector.getMeasuredHeight()>=32*scale);assertTrue(((ViewGroup)selector).getChildAt(0) instanceof FlagView);assertTrue(selector.isClickable());}}
    }
    @Test public void correctedHomeRendersConnectedAndLoadingStates()throws Exception{
        fixtures();setStatic(TunnelService.class,"snapshot",new TunnelService.Snapshot(TunnelService.Phase.CONNECTED,"", "coc",1));
        setStatic(ProbeRunner.class,"snapshot",new ProbeRunner.Snapshot(new ProbeStats.Result("38","2","0.0","最近5分钟"),"检测中"));
        try(ActivityController<MainActivity> controller=Robolectric.buildActivity(MainActivity.class).create().start()){
            MainActivity activity=controller.get();AccountClient.select(activity,node("vip","🇮🇩 印尼直连",1));Method update=MainActivity.class.getDeclaredMethod("updateHomeState");update.setAccessible(true);update.invoke(activity);
            View decor=activity.getWindow().getDecorView();draw(decor,"home-connected-loading",393);
            assertTrue(copy(decor).contains("打开游戏"));assertTrue(copy(decor).contains("停止加速"));
            View power=decor.findViewWithTag("home_power");assertTrue("swords keep their designed portrait canvas",power.getMeasuredWidth()>=280&&power.getMeasuredHeight()==340);
            setStatic(ProbeRunner.class,"snapshot",new ProbeRunner.Snapshot(new ProbeStats.Result("38","2","0.0","最近5分钟"),"203.0.113.24"));update.invoke(activity);
            draw(decor,"home-connected-ready",393);assertTrue(decor.findViewWithTag("metrics_status").getContentDescription().toString().contains("203.0.113.24"));
        }
    }
    @Test public void waveKeepsQuietBreathWhenIdleAndUsesActiveTraffic()throws Exception{
        fixtures();try(ActivityController<MainActivity> c=Robolectric.buildActivity(MainActivity.class).create().start()){View d=c.get().getWindow().getDecorView();Method update=MainActivity.class.getDeclaredMethod("updateHomeState");update.setAccessible(true);for(TunnelService.Phase state:TunnelService.Phase.values()){setStatic(TunnelService.class,"snapshot",new TunnelService.Snapshot(state,"","coc",1));update.invoke(c.get());assertEquals(View.GONE,d.findViewWithTag("network_wave").getVisibility());assertNotNull(d.findViewWithTag("traffic_rates"));}}
    }
    @Test public void warmingGateRendersFullStatusAndCancelAtNarrowAndLargeTextSizes() throws Exception {
        for (int width:new int[]{393,320}) {
            size(width,width==320?2f:1f);
            setStatic(TunnelService.class,"snapshot",new TunnelService.Snapshot(TunnelService.Phase.WARMING_UP,
                    "正在检测出口 IP 与通道稳定度...","coc",1));
            try (ActivityController<MainActivity> controller=Robolectric.buildActivity(MainActivity.class).create().start()) {
                View decor=controller.get().getWindow().getDecorView();
                draw(decor,"home-warming-"+width,width);
                TextView status=decor.findViewWithTag("home_status");
                assertEquals("正在检测出口 IP 与通道稳定度...",status.getText().toString());
                assertEquals(status.length(),status.getLayout().getLineEnd(status.getLineCount()-1));
                assertEquals("连接中...",((TextView)decor.findViewWithTag("game_action")).getText().toString());
                assertTrue(decor.findViewWithTag("home_power").getContentDescription().toString().contains("取消"));
            }
        }
    }
    @Test public void mainStatusRendersOptimizationRelayAndRealPhoenixFallback() throws Exception {
        for (int width:new int[]{393,320}) {
            size(width,width==320?2f:1f);
            try (ActivityController<MainActivity> controller=Robolectric.buildActivity(MainActivity.class).create().start()) {
                MainActivity activity=controller.get(); View decor=activity.getWindow().getDecorView();
                Method update=MainActivity.class.getDeclaredMethod("updateHomeState");update.setAccessible(true);
                for (String[] sample:new String[][]{{"direct","加速稳定 · 通道优化中"},
                        {"relay","加速稳定 · 中转护航"},{"dual","加速稳定 · 中转护航 · 双通道"},
                        {"phoenix","不死鸟护航 · 已直连落地"}}) {
                    setStatic(TunnelService.class,"snapshot",new TunnelService.Snapshot(TunnelService.Phase.CONNECTED,sample[1],"coc",1));
                    update.invoke(activity);draw(decor,"home-"+sample[0]+"-"+width,width);
                    TextView status=decor.findViewWithTag("metrics_status");assertTrue(status.getContentDescription().toString().contains(sample[1]));assertEquals(status.length(),status.getLayout().getLineEnd(status.getLineCount()-1));
                }
            }
        }
    }
    @Test public void routePreservesOriginalFlagNameAndTightensExitSpacing()throws Exception{
        fixtures();try(ActivityController<MainActivity> c=Robolectric.buildActivity(MainActivity.class).create().start()){AccountClient.select(c.get(),node("vip","🇮🇩印尼直连",1));Method update=MainActivity.class.getDeclaredMethod("updateHomeState");update.setAccessible(true);update.invoke(c.get());View d=c.get().getWindow().getDecorView();draw(d,"clean-route-spacing",393);View selector=d.findViewWithTag("home_route_selector");assertTrue(copy(selector).contains("印尼直连"));assertEquals("🇮🇩印尼直连",c.get().getSharedPreferences("prototype",0).getString("forwarding_route_name",""));assertTrue(((ViewGroup)selector).getChildAt(0) instanceof FlagView);assertNotNull(d.findViewWithTag("metrics_card"));assertNull(d.findViewWithTag("network_separator"));}
    }
    private int relativeTop(View child,View ancestor){int result=0;while(child!=ancestor){result+=child.getTop();child=(View)child.getParent();}return result;}
    private void phase(View view,float value)throws Exception{Field phase=view.getClass().getDeclaredField("phase");phase.setAccessible(true);phase.setFloat(view,value);view.invalidate();}
    private int imageHash(View view){
        Bitmap bitmap=Bitmap.createBitmap(view.getWidth(),view.getHeight(),Bitmap.Config.ARGB_8888);NativeRender.draw(view,new Canvas(bitmap));
        int[] pixels=new int[bitmap.getWidth()*bitmap.getHeight()];bitmap.getPixels(pixels,0,bitmap.getWidth(),0,0,bitmap.getWidth(),bitmap.getHeight());bitmap.recycle();return java.util.Arrays.hashCode(pixels);
    }
    @Test public void orbitWaveAndConnectionLampRenderDifferentAnimationFrames()throws Exception{
        fixtures();try(ActivityController<MainActivity> c=Robolectric.buildActivity(MainActivity.class).create().start()){View d=c.get().getWindow().getDecorView();AccelerationButtonView power=d.findViewWithTag("home_power");power.setState(DemoConnection.State.CONNECTING);draw(d,"clean-motion-a",393);phase(power,.2f);int before=imageHash(power);phase(power,.5f);assertNotEquals("swords collide with a new particle frame",before,imageHash(power));draw(d,"clean-motion-b",393);}

    }
}
