package cn.xiaoduola.gameboost;

import android.animation.ValueAnimator;
import android.content.Context;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Rect;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.TimeUnit;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.util.ReflectionHelpers;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35,qualifiers="w393dp-h852dp-mdpi",shadows=AnnouncementLayoutTest.Paths.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class AnnouncementLayoutTest {
    private Context context;
    private static JSONObject bootstrap;
    private static int reads;
    private static boolean offline;
    @Implements(value=NetworkPaths.class,isInAndroidSdk=false) public static class Paths {
        @Implementation public static HttpURLConnection direct(Context c,URL url){return new HttpURLConnection(url){
            @Override public int getResponseCode(){reads++;return offline?503:200;}
            @Override public InputStream getInputStream(){return new ByteArrayInputStream(bootstrap.toString().getBytes(StandardCharsets.UTF_8));}
            @Override public InputStream getErrorStream(){return new ByteArrayInputStream("{\"error\":\"模拟离线\"}".getBytes(StandardCharsets.UTF_8));}
            @Override public void disconnect(){}@Override public boolean usingProxy(){return false;}@Override public void connect(){}
        };}
    }
    private JSONObject notice(long id,String title,String body,boolean pinned)throws Exception{
        return new JSONObject().put("id",id).put("kind","system").put("title",title).put("body",body).put("pinned",pinned?1:0).put("enabled",1).put("popup",0).put("created_at",1796256000+id).put("updated_at",id);
    }
    private void publish(JSONArray items)throws Exception{
        bootstrap=new JSONObject().put("announcements",items).put("server_time",1796342400);
        ReflectionHelpers.setStaticField(MessageHub.class,"cached",new JSONObject(bootstrap.toString()));
        ReflectionHelpers.setStaticField(MessageHub.class,"owner",AccountClient.email(context));
    }
    @Before public void setup()throws Exception{
        context=RuntimeEnvironment.getApplication();AppearanceSettings.reset(context);ThemePalette.appearance(context,"light");
        ReflectionHelpers.setStaticField(AccountClient.class,"cached",new JSONObject());context.getSharedPreferences("message_hub",0).edit().clear().commit();
        ReflectionHelpers.setStaticField(ValueAnimator.class,"sDurationScale",0f);reads=0;offline=false;
        publish(new JSONArray()
                .put(notice(1,"线路升级完成，服务已恢复","节点升级已完成，连接体验持续优化。感谢您的耐心等待与支持。\n\n如遇连接问题，请尝试重新连接，或通过在线客服反馈，我们会及时协助处理。",true))
                .put(notice(2,"欢迎使用小哆啦","这里会同步发布服务消息与维护公告。",false))
                .put(notice(3,"关于线路维护与服务安排的说明，这是一条较长标题的公告","这是一条很长的公告摘要，用于验证列表仅显示两行，超出的文字使用省略号。".repeat(5),false))
                .put(notice(4,"账号安全提醒","请妥善保管账号信息，勿向他人透露验证码。",false)));
    }
    @After public void cleanup(){ReflectionHelpers.setStaticField(ValueAnimator.class,"sDurationScale",1f);ReflectionHelpers.setStaticField(MessageHub.class,"cached",new JSONObject());ReflectionHelpers.setStaticField(MessageHub.class,"owner","");AppearanceSettings.reset(context);}
    private Intent listIntent(){return new Intent(context,AnnouncementsActivity.class).putExtra("category","system");}
    private Intent detailIntent(long id){return new Intent(context,AnnouncementDetailActivity.class).putExtra("announcement_id",id);}
    private void size(int width,int height,float scale){RuntimeEnvironment.setQualifiers("w"+width+"dp-h"+height+"dp-mdpi");Configuration c=context.getResources().getConfiguration();c.fontScale=scale;context.getResources().updateConfiguration(c,null);}
    private void layout(View view,int width,int height){view.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(height,View.MeasureSpec.EXACTLY));view.layout(0,0,width,height);NativeRender.prepare(view);}
    private Rect at(View view){int[] xy=new int[2];view.getLocationOnScreen(xy);return new Rect(xy[0],xy[1],xy[0]+view.getWidth(),xy[1]+view.getHeight());}
    private void flush(ClientActivity host)throws Exception{host.worker.submit(()->{}).get(5,TimeUnit.SECONDS);shadowOf(Looper.getMainLooper()).idle();}
    private void capture(View view,String name,int width,int height)throws Exception{
        layout(view,width,height);String dir=System.getProperty("gb.qa.output");if(dir==null)return;
        Bitmap image=Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888);NativeRender.draw(view,new Canvas(image));
        try(FileOutputStream file=new FileOutputStream(new File(dir,name+".png"))){image.compress(Bitmap.CompressFormat.PNG,100,file);}image.recycle();
    }
    @Test public void summariesStayEqualHeightAndOpenTheSelectedCompleteArticle()throws Exception{
        try(var controller=Robolectric.buildActivity(AnnouncementsActivity.class,listIntent()).create().start().visible()){
            AnnouncementsActivity host=controller.get();layout(host.root,393,852);
            LinearLayout rows=ReflectionHelpers.getField(host,"rows");View first=rows.findViewWithTag("announcement_card_1");int height=first.getHeight();
            for(int id=1;id<=4;id++){View card=rows.findViewWithTag("announcement_card_"+id);assertEquals(height,card.getHeight());assertTrue(card.getElevation()>0);assertTrue(card.isClickable());}
            TextView preview=rows.findViewWithTag("announcement_card_3").findViewWithTag("announcement_preview");assertEquals(2,preview.getLineCount());assertTrue(preview.getLayout().getEllipsisCount(1)>0);
            first.performClick();Intent next=shadowOf(host).getNextStartedActivity();assertEquals(AnnouncementDetailActivity.class.getName(),next.getComponent().getClassName());assertEquals(1,next.getLongExtra("announcement_id",0));
            try(var detail=Robolectric.buildActivity(AnnouncementDetailActivity.class,next).create().start().visible()){
                TextView body=detail.get().root.findViewWithTag("announcement_detail_body");assertEquals(bootstrap.getJSONArray("announcements").getJSONObject(0).getString("body"),body.getText().toString());assertTrue(body.isTextSelectable());assertNull(body.getEllipsize());
                assertNotNull(detail.get().root.findViewWithTag("floating_back"));detail.get().root.findViewWithTag("floating_back").performClick();assertTrue(detail.get().isFinishing());
            }
        }
    }
    @Test public void largeFontsAndLandscapeKeepTheDateAndPinnedBadgeInsideEachCard()throws Exception{
        for(int[] viewport:new int[][]{{320,852},{852,393}}){
            size(viewport[0],viewport[1],viewport[0]==320?2f:1f);
            try(var controller=Robolectric.buildActivity(AnnouncementsActivity.class,listIntent()).create().start().visible()){
                View root=controller.get().root;layout(root,viewport[0],viewport[1]);View card=root.findViewWithTag("announcement_card_1");
                TextView title=card.findViewWithTag("announcement_title"),pin=card.findViewWithTag("announcement_pinned"),preview=card.findViewWithTag("announcement_preview"),date=card.findViewWithTag("announcement_date");
                assertTrue(at(title).right<=at(pin).left);assertEquals(0,pin.getLayout().getEllipsisCount(0));assertTrue(at(pin).right<=at(card).right-18);
                capture(root,"announcements-"+(viewport[0]==320?"large":"landscape"),viewport[0],viewport[1]);
                String bounds="card="+at(card)+", title="+at(title)+", preview="+at(preview)+", date="+at(date)+", lines="+preview.getLineHeight()+", titleLine="+title.getLineHeight();
                assertTrue(bounds,at(preview).top>=at(title).bottom);assertTrue(bounds,at(preview).bottom<=at(date).top);assertTrue(bounds,at(date).bottom<=at(card).bottom-16);
                for(int id=2;id<=4;id++)assertEquals(card.getHeight(),root.findViewWithTag("announcement_card_"+id).getHeight());
            }
        }
    }
    @Test public void pinnedBadgeFollowsLightDarkAndCustomThemesAndExportsNativePreviews()throws Exception{
        for(String mode:new String[]{"light","dark"})for(boolean custom:new boolean[]{false,true}){
            size(393,852,1);AppearanceSettings.reset(context);if(custom){AppearanceSettings.selectColors(context,0xFF934BE6,0xFFE34D9B,60,true,"fixture");AppearanceSettings.put(context,"keep_icons",true);}ThemePalette.appearance(context,mode);
            String suffix=mode+(custom?"-gradient":"");
            try(var list=Robolectric.buildActivity(AnnouncementsActivity.class,listIntent()).create().start().visible()){
                View root=list.get().root;TextView pin=root.findViewWithTag("announcement_pinned");assertEquals(ThemePalette.current().accent,pin.getCurrentTextColor());assertNull(root.findViewWithTag("announcement_card_2").findViewWithTag("announcement_pinned"));
                assertEquals(SoftUi.BACK_TITLE,((TextView)root.findViewWithTag("page_title")).getTextSize(),.01);capture(list.get().getWindow().getDecorView(),"announcements-"+suffix,393,852);
            }
            try(var detail=Robolectric.buildActivity(AnnouncementDetailActivity.class,detailIntent(1)).create().start().visible()){
                capture(detail.get().getWindow().getDecorView(),"announcement-detail-"+suffix,393,852);
            }
        }
    }
    @Test public void detailPollingReplacesEditedTextRetractsDeletedTextAndStopsWhenPaused()throws Exception{
        try(var controller=Robolectric.buildActivity(AnnouncementDetailActivity.class,detailIntent(1)).create().start().resume().visible()){
            AnnouncementDetailActivity host=controller.get();flush(host);View original=host.root.findViewWithTag("announcement_detail_body");
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(5));flush(host);assertSame(original,host.root.findViewWithTag("announcement_detail_body"));
            publish(new JSONArray().put(notice(1,"修订公告","这是修订后的完整内容",true).put("updated_at",9)));shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(5));flush(host);assertEquals("这是修订后的完整内容",((TextView)host.root.findViewWithTag("announcement_detail_body")).getText().toString());
            offline=true;shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(5));flush(host);assertNotNull(host.root.findViewWithTag("announcement_detail_body"));
            offline=false;publish(new JSONArray());shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(5));flush(host);assertNull(host.root.findViewWithTag("announcement_detail_body"));assertEquals("这条公告已下架或暂不可用",((TextView)((LinearLayout)host.root.findViewWithTag("announcement_article")).getChildAt(0)).getText().toString());
            controller.pause();int previous=reads;shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(15));flush(host);assertEquals(previous,reads);
        }
    }
    @Test public void recreatedDetailResolvesByIdWithoutAnyCachedBodyAndUnavailableIdsDoNotOpenOtherItems()throws Exception{
        ReflectionHelpers.setStaticField(MessageHub.class,"cached",new JSONObject());
        try(var controller=Robolectric.buildActivity(AnnouncementDetailActivity.class,detailIntent(1)).create().start().resume().visible()){
            flush(controller.get());assertEquals("线路升级完成，服务已恢复",((TextView)controller.get().root.findViewWithTag("announcement_detail_title")).getText().toString());
        }
        try(var controller=Robolectric.buildActivity(AnnouncementDetailActivity.class,detailIntent(999)).create().start().visible()){assertNull(controller.get().root.findViewWithTag("announcement_detail_body"));}
    }
    @Test public void returningToListKeepsScrollAndUpdatesPinnedOrderUsingExistingNativeScroll()throws Exception{
        try(var controller=Robolectric.buildActivity(AnnouncementsActivity.class,listIntent()).create().start().resume().visible()){
            AnnouncementsActivity host=controller.get();flush(host);layout(host.root,393,450);
            ScrollView scroll=findScroll(host.root);assertTrue(scroll instanceof ElasticScrollView);scroll.scrollTo(0,100);controller.pause();controller.resume();flush(host);assertEquals(100,scroll.getScrollY());
            JSONObject pinned=bootstrap.getJSONArray("announcements").getJSONObject(1).put("pinned",1).put("updated_at",8);publish(new JSONArray().put(pinned).put(bootstrap.getJSONArray("announcements").getJSONObject(0).put("pinned",0)));
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(5));flush(host);LinearLayout rows=ReflectionHelpers.getField(host,"rows");assertEquals("announcement_card_2",rows.getChildAt(0).getTag());assertNotNull(rows.getChildAt(0).findViewWithTag("announcement_pinned"));
        }
    }
    private ScrollView findScroll(View view){if(view instanceof ScrollView scroll)return scroll;if(view instanceof ViewGroup group)for(int i=0;i<group.getChildCount();i++){ScrollView found=findScroll(group.getChildAt(i));if(found!=null)return found;}return null;}
}
