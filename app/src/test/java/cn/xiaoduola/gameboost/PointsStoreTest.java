package cn.xiaoduola.gameboost;

import android.animation.ValueAnimator;
import android.app.Dialog;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.TextView;
import android.webkit.WebView;
import java.io.File;
import java.io.FileOutputStream;
import java.time.Duration;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.shadows.ShadowDialog;
import org.robolectric.shadows.ShadowNetwork;
import org.robolectric.util.ReflectionHelpers;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35,qualifiers="w393dp-h852dp-mdpi",shadows={PointsStoreTest.StoreStatus.class,ScStorePresentationTest.Worker.class})
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class PointsStoreTest {
    private Context context;
    private static TunnelService.StoreConnection connection;
    @Implements(value=TunnelService.class,isInAndroidSdk=false)
    public static class StoreStatus {
        @Implementation protected static TunnelService.StoreConnection storeConnection(Context c){return connection;}
    }
    @Before public void setup(){
        context=RuntimeEnvironment.getApplication();AppearanceSettings.reset(context);ThemePalette.appearance(context,"light");
        ReflectionHelpers.setStaticField(ValueAnimator.class,"sDurationScale",0f);
        connection=new TunnelService.StoreConnection(ShadowNetwork.newInstance(157),"测试线路",157);
    }
    @After public void cleanup(){connection=null;ReflectionHelpers.setStaticField(ValueAnimator.class,"sDurationScale",1f);}
    private Intent tools(){return new Intent(context,MainActivity.class).putExtra("tab",2);}
    private Intent points(){return ScStoreActivity.open(context,connection,ScStorePage.Destination.POINTS);}
    private void settle(long ms){Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms));}
    private String texts(View view){StringBuilder out=new StringBuilder();if(view instanceof TextView t)out.append(t.getText());if(view instanceof android.view.ViewGroup g)for(int i=0;i<g.getChildCount();i++)out.append(texts(g.getChildAt(i)));return out.toString();}
    private WebView load(ScStoreActivity a){((Handler)ReflectionHelpers.getField(a,"handler")).removeCallbacksAndMessages(null);ReflectionHelpers.setField(a,"ready",true);ReflectionHelpers.callInstanceMethod(a,"loadStore");return ReflectionHelpers.getField(a,"browser");}
    private void capture(View root,String name)throws Exception{
        root.measure(View.MeasureSpec.makeMeasureSpec(393,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(852,View.MeasureSpec.EXACTLY));root.layout(0,0,393,852);root.setAlpha(1);NativeRender.prepare(root);
        String out=System.getProperty("gb.qa.output");if(out==null)return;Bitmap bitmap=Bitmap.createBitmap(393,852,Bitmap.Config.ARGB_8888);NativeRender.draw(root,new Canvas(bitmap));try(var stream=new FileOutputStream(new File(out,name+".png"))){bitmap.compress(Bitmap.CompressFormat.PNG,100,stream);}bitmap.recycle();
    }
    @Test public void pointsEntryUsesSameConnectionCheckAndStartsFixedDestination()throws Exception{
        try(var host=Robolectric.buildActivity(MainActivity.class,tools()).setup()){
            MainActivity a=host.get();View root=a.getWindow().getDecorView();assertNotNull(root.findViewWithTag("sc_store_card"));assertNotNull(root.findViewWithTag("functional_icon_badge_supercell_id"));root.findViewWithTag("points_store_card").performClick();
            Dialog dialog=ShadowDialog.getLatestDialog();assertTrue(texts(dialog.getWindow().getDecorView()).contains("检查网络中"));settle(230);assertTrue(texts(dialog.getWindow().getDecorView()).contains("正在进入 Supercell ID奖励…"));settle(900);
            Intent next=Shadows.shadowOf(a).getNextStartedActivity();assertNotNull(next);assertEquals(ScStoreActivity.class.getName(),next.getComponent().getClassName());assertEquals("points",next.getStringExtra(ScStorePage.DESTINATION_EXTRA));assertEquals(157,next.getLongExtra("generation",-1));
        }
    }
    @Test public void disconnectedToolsEntriesDoNotOpenBrowser(){
        connection=null;for(String tag:new String[]{"points_store_card","player_support_card","ip_purity_card"})try(var host=Robolectric.buildActivity(MainActivity.class,tools()).setup()){
            MainActivity a=host.get();a.getWindow().getDecorView().findViewWithTag(tag).performClick();settle(1000);Dialog dialog=ShadowDialog.getLatestDialog();assertTrue(texts(dialog.getWindow().getDecorView()).contains("尚未连接到节点"));assertNull(Shadows.shadowOf(a).getNextStartedActivity());dialog.dismiss();
        }
    }
    @Test public void supportEntryChecksConnectionAndOpensOfficialIdSupport(){
        try(var host=Robolectric.buildActivity(MainActivity.class,tools()).setup()){
            MainActivity a=host.get();a.getWindow().getDecorView().findViewWithTag("player_support_card").performClick();settle(230);Dialog dialog=ShadowDialog.getLatestDialog();assertTrue(texts(dialog.getWindow().getDecorView()).contains("正在进入 Supercell玩家支持中心…"));settle(900);
            Intent next=Shadows.shadowOf(a).getNextStartedActivity();assertNotNull(next);assertEquals("support",next.getStringExtra(ScStorePage.DESTINATION_EXTRA));assertEquals(ScStoreActivity.class.getName(),next.getComponent().getClassName());
        }
    }
    @Test public void ipPurityEntryUsesCurrentConnectionAndLoadsFixedHttpsSite(){
        try(var host=Robolectric.buildActivity(MainActivity.class,tools()).setup()){
            MainActivity activity=host.get();
            View card=activity.getWindow().getDecorView().findViewWithTag("ip_purity_card");
            assertNotNull(card.findViewWithTag("functional_icon_badge_ippure_leaf"));
            card.performClick();
            settle(230);
            Dialog dialog=ShadowDialog.getLatestDialog();
            assertTrue(texts(dialog.getWindow().getDecorView()).contains("正在进入 IP 纯净度查询"));
            settle(900);
            Intent next=Shadows.shadowOf(activity).getNextStartedActivity();
            assertNotNull(next);
            assertEquals("ip_purity",next.getStringExtra(ScStorePage.DESTINATION_EXTRA));
            assertEquals(157,next.getLongExtra("generation",-1));
            context.getSharedPreferences("sc_store",0).edit().putBoolean("reset_offered",true).commit();
            try(var viewer=Robolectric.buildActivity(ScStoreActivity.class,next).create().start()){
                ScStoreActivity page=viewer.get();
                WebView web=load(page);
                assertEquals("https://ippure.com/",Shadows.shadowOf(web).getLastLoadedUrl());
                assertEquals(android.webkit.WebSettings.LOAD_NO_CACHE,web.getSettings().getCacheMode());
                assertEquals(View.GONE,((View)ReflectionHelpers.getField(page,"manualReset")).getVisibility());
            }finally{
                context.getSharedPreferences("sc_store",0).edit().remove("reset_offered").commit();
            }
        }
    }
    @Test public void toolDestinationsKeepExistingCookiesAcrossClosingAndReopening(){
        android.webkit.CookieManager cookies=android.webkit.CookieManager.getInstance();cookies.setAcceptCookie(true);cookies.setCookie("https://accounts.supercell.com/","shared_fixture=yes; Path=/; Secure");
        try{
            for(ScStorePage.Destination target:ScStorePage.Destination.values()){
                cookies.setAcceptCookie(false);
                Intent intent=ScStoreActivity.open(context,connection,target);
                try(var host=Robolectric.buildActivity(ScStoreActivity.class,intent).create().start()){
                    WebView web=load(host.get());assertTrue(cookies.acceptCookie());assertEquals(target.home,Shadows.shadowOf(web).getLastLoadedUrl());assertTrue(cookies.getCookie("https://accounts.supercell.com/").contains("shared_fixture=yes"));
                    host.get().getSharedPreferences("sc_store",Context.MODE_PRIVATE).edit().putBoolean("profile_fixture",true).commit();
                }
                assertTrue(cookies.getCookie("https://accounts.supercell.com/").contains("shared_fixture=yes"));assertTrue(context.getSharedPreferences("sc_store",0).getBoolean("profile_fixture",false));
            }
        }finally{cookies.removeAllCookies(null);cookies.setAcceptCookie(true);context.getSharedPreferences("sc_store",0).edit().remove("profile_fixture").commit();}
    }
    @Test public void supportReloadAndSingleTopSwitchKeepSelectedDestination()throws Exception{
        Intent intent=ScStoreActivity.open(context,connection,ScStorePage.Destination.SUPPORT);
        try(var host=Robolectric.buildActivity(ScStoreActivity.class,intent).create().start()){
            ScStoreActivity a=host.get();WebView first=load(a);assertEquals("https://support.supercell.com/supercell-id/zh_cn/index.html",Shadows.shadowOf(first).getLastLoadedUrl());assertEquals("Supercell玩家支持中心",((TextView)a.getWindow().getDecorView().findViewWithTag("page_title")).getText().toString());capture(a.getWindow().getDecorView(),"player-support159-loading");
            ReflectionHelpers.callInstanceMethod(a,"connectionLost");assertNull(ReflectionHelpers.getField(a,"browser"));WebView retry=load(a);assertEquals(ScStorePage.Destination.SUPPORT.home,Shadows.shadowOf(retry).getLastLoadedUrl());
            host.newIntent(points());assertNull(ReflectionHelpers.getField(a,"browser"));assertEquals(ScStorePage.Destination.POINTS.home,Shadows.shadowOf(load(a)).getLastLoadedUrl());
            host.newIntent(intent);assertEquals(ScStorePage.Destination.SUPPORT.home,Shadows.shadowOf(load(a)).getLastLoadedUrl());
        }
    }
    @Test public void pointsLoadsExactUrlAndRetainsExistingWebSafetyFullscreenAndDisconnect(){
        try(var host=Robolectric.buildActivity(ScStoreActivity.class,points()).create().start()){
            ScStoreActivity a=host.get();WebView web=load(a);View root=a.getWindow().getDecorView();assertEquals("https://id.supercell.com/zh-CN/clashofclans/?gamecontext=clashofclans",Shadows.shadowOf(web).getLastLoadedUrl());assertEquals("Supercell ID奖励",((TextView)root.findViewWithTag("page_title")).getText().toString());
            assertTrue(web.getSettings().getJavaScriptEnabled());assertTrue(web.getSettings().getDomStorageEnabled());assertFalse(web.getSettings().getAllowFileAccess());assertFalse(web.getSettings().getAllowContentAccess());assertEquals(android.webkit.WebSettings.MIXED_CONTENT_NEVER_ALLOW,web.getSettings().getMixedContentMode());
            root.findViewWithTag("sc_store_fullscreen").performClick();assertEquals("退出全屏",root.findViewWithTag("sc_store_fullscreen").getContentDescription());assertSame(web,ReflectionHelpers.getField(a,"browser"));
            ReflectionHelpers.callInstanceMethod(a,"connectionLost");assertNull(ReflectionHelpers.getField(a,"browser"));assertTrue(texts(root).contains("加速连接已断开"));
        }
    }
    @Test public void singleTopSwitchAndRetryRetainSelectedStoreWithoutChangingOriginalHome(){
        try(var host=Robolectric.buildActivity(ScStoreActivity.class).create().start()){
            ScStoreActivity a=host.get();WebView original=load(a);assertEquals(ScStorePage.HOME,Shadows.shadowOf(original).getLastLoadedUrl());
            host.newIntent(points());assertNull(ReflectionHelpers.getField(a,"browser"));WebView points=load(a);assertEquals(ScStorePage.Destination.POINTS.home,Shadows.shadowOf(points).getLastLoadedUrl());assertNotSame(original,points);
            ReflectionHelpers.callInstanceMethod(a,"connectionLost");WebView retry=load(a);assertEquals(ScStorePage.Destination.POINTS.home,Shadows.shadowOf(retry).getLastLoadedUrl());
            host.newIntent(ScStoreActivity.open(context,connection));WebView back=load(a);assertEquals(ScStorePage.HOME,Shadows.shadowOf(back).getLastLoadedUrl());assertEquals("Supercell商城",((TextView)a.getWindow().getDecorView().findViewWithTag("page_title")).getText().toString());
        }
    }
    @Test public void destinationOnlyAcceptsKnownKeysAndKeepsOfficialHttpsAllowlist(){
        var official=ScStorePage.Destination.OFFICIAL;
        var ipPurity=ScStorePage.Destination.IP_PURITY;
        assertEquals(official,ScStorePage.Destination.fromKey(null));assertEquals(official,ScStorePage.Destination.fromKey("https://example.com"));assertTrue(ScStorePage.isAllowed(ScStorePage.Destination.POINTS.home,official));
        assertFalse(ScStorePage.isAllowed("http://id.supercell.com/",official));assertFalse(ScStorePage.isAllowed("https://id.supercell.com.example.com/",official));assertFalse(ScStorePage.isAllowed("https://id.supercell.com@evil.example/",official));
        assertTrue(ScStorePage.isAllowed(ipPurity.home,ipPurity));
        assertFalse(ScStorePage.isAllowed(ipPurity.home,official));
        assertFalse(ScStorePage.isAllowed("https://accounts.supercell.com/",ipPurity));
        assertFalse(ScStorePage.isAllowed("https://ippure.com.example.com/",ipPurity));
        assertFalse(ScStorePage.isAllowed("http://ippure.com/",ipPurity));
        assertTrue(ScStorePage.isStore(ScStorePage.Destination.POINTS.home,ScStorePage.Destination.POINTS));assertFalse(ScStorePage.isStore(ScStorePage.HOME,ScStorePage.Destination.POINTS));
        assertEquals(ScStorePage.Destination.SUPPORT,ScStorePage.Destination.fromKey("support"));assertTrue(ScStorePage.isAllowed(ScStorePage.Destination.SUPPORT.home,official));assertFalse(ScStorePage.isAllowed("https://support.supercell.com.evil.example/",official));
    }
    @Test public void fourCardsAndPointsShellRenderInBothAppearances()throws Exception{
        for(String mode:new String[]{"light","dark"}){
            ThemePalette.appearance(context,mode);try(var host=Robolectric.buildActivity(MainActivity.class,tools()).setup()){
                View root=host.get().getWindow().getDecorView();
                capture(root,"ip-purity-tools-"+mode);
                String[] tags={"sc_store_card","points_store_card","player_support_card","ip_purity_card"};
                View previous=root.findViewWithTag(tags[0]);
                for(int index=1;index<tags.length;index++){
                    View row=root.findViewWithTag(tags[index]);
                    assertEquals(previous.getWidth(),row.getWidth());
                    assertEquals(previous.getHeight(),row.getHeight());
                    assertTrue(row.getTop()>=previous.getBottom());
                    previous=row;
                }
            }
            try(var host=Robolectric.buildActivity(ScStoreActivity.class,points()).create().start()){
                ScStoreActivity a=host.get();WebView web=load(a);capture(a.getWindow().getDecorView(),"points157-loading-"+mode);ThemePalette.appearance(context,mode.equals("light")?"dark":"light");a.applyPalette();assertSame(web,ReflectionHelpers.getField(a,"browser"));assertEquals(ScStorePage.Destination.POINTS.home,Shadows.shadowOf(web).getLastLoadedUrl());
            }
        }
    }
}
