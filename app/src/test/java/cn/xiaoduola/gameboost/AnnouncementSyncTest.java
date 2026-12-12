package cn.xiaoduola.gameboost;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.util.ReflectionHelpers;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35,qualifiers="w393dp-h852dp-mdpi",shadows=AnnouncementSyncTest.Paths.class)
public class AnnouncementSyncTest {
    private Context context;
    private static volatile JSONObject response;
    private static final AtomicInteger reads=new AtomicInteger();
    private static volatile boolean fail;
    @Implements(value=NetworkPaths.class,isInAndroidSdk=false) public static class Paths {
        @Implementation public static HttpURLConnection direct(Context c,URL url){return new HttpURLConnection(url){
            @Override public int getResponseCode(){reads.incrementAndGet();return fail?503:200;}
            @Override public InputStream getInputStream(){return new ByteArrayInputStream(response.toString().getBytes(StandardCharsets.UTF_8));}
            @Override public InputStream getErrorStream(){return new ByteArrayInputStream("{\"error\":\"模拟离线\"}".getBytes(StandardCharsets.UTF_8));}
            @Override public void disconnect(){}@Override public boolean usingProxy(){return false;}@Override public void connect(){}
        };}
    }
    private JSONObject notice(long id,boolean popup)throws Exception{return new JSONObject().put("id",id).put("kind","system").put("title","系统公告"+id).put("body","保留消息中心正文"+id).put("enabled",1).put("popup",popup?1:0).put("frequency","once").put("created_at",id).put("updated_at",id);}
    private void setRows(JSONArray rows)throws Exception{response=new JSONObject().put("announcements",rows).put("server_time",System.currentTimeMillis()/1000d);}
    @Before public void setup()throws Exception{
        context=RuntimeEnvironment.getApplication();context.getSharedPreferences("message_hub",0).edit().clear().commit();ReflectionHelpers.setStaticField(AccountClient.class,"cached",new JSONObject());ReflectionHelpers.setStaticField(MessageHub.class,"owner","未登录");ReflectionHelpers.setStaticField(MessageHub.class,"cached",new JSONObject());ReflectionHelpers.setStaticField(AppUpdateController.class,"active",null);ReflectionHelpers.setStaticField(AppUpdateController.class,"activeUpdate",false);ReflectionHelpers.setStaticField(AppUpdateController.class,"consumed",false);ReflectionHelpers.setStaticField(ValueAnimator.class,"sDurationScale",0f);reads.set(0);fail=false;setRows(new JSONArray());ThemePalette.appearance(context,"light");
    }
    @After public void restore(){ReflectionHelpers.setStaticField(ValueAnimator.class,"sDurationScale",1f);ReflectionHelpers.setStaticField(AppUpdateController.class,"active",null);ReflectionHelpers.setStaticField(AppUpdateController.class,"consumed",false);}
    private String copy(View view){String text=view instanceof TextView?((TextView)view).getText().toString():"";if(view instanceof ViewGroup)for(int i=0;i<((ViewGroup)view).getChildCount();i++)text+="\n"+copy(((ViewGroup)view).getChildAt(i));return text;}
    private Dialog dialog(AppUpdateController c){return ReflectionHelpers.getField(c,"dialog");}
    private void flush(ClientActivity host)throws Exception{host.worker.submit(()->{}).get(5,TimeUnit.SECONDS);Shadows.shadowOf(Looper.getMainLooper()).idle();}
    @Test public void pinnedOrderAndScheduleUseServerClockAndExpireLocally()throws Exception{
        JSONObject pinned=notice(1,true).put("pinned",1).put("ends_at",120),future=notice(3,true).put("starts_at",110),normal=notice(2,false);
        JSONObject data=new JSONObject().put("announcements",new JSONArray().put(normal).put(future).put(pinned)).put("server_time",100).put("_received_elapsed_ms",android.os.SystemClock.elapsedRealtime());ReflectionHelpers.setStaticField(MessageHub.class,"cached",data);
        assertEquals(2,MessageHub.announcements(context).length());assertEquals(1,MessageHub.announcements(context).getJSONObject(0).getLong("id"));
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(11));assertEquals(3,MessageHub.announcements(context).length());
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(10));assertEquals(2,MessageHub.announcements(context).length());assertEquals(3,MessageHub.announcements(context).getJSONObject(0).getLong("id"));
    }
    @Test public void closingPopupKeepsArchivedTextAndFirstTimePolicy()throws Exception{
        setRows(new JSONArray().put(notice(1,true)));MessageHub.fetch(context);
        try(var host=Robolectric.buildActivity(Activity.class).setup()){
            AppUpdateController c=new AppUpdateController(host.get());c.startup();assertTrue(c.showing());dialog(c).getWindow().getDecorView().findViewWithTag("popup_acknowledge").performClick();Shadows.shadowOf(Looper.getMainLooper()).idle();assertFalse(c.showing());assertEquals(1,MessageHub.announcements(context).length());assertNull(MessageHub.popup(context));c.close();
        }
    }
    @Test public void silentAnnouncementStaysInMessageCenterWithoutPopup()throws Exception{
        setRows(new JSONArray().put(notice(1,false)));MessageHub.fetch(context);assertEquals(1,MessageHub.announcements(context).length());assertNull(MessageHub.popup(context));
        try(var host=Robolectric.buildActivity(Activity.class).setup()){AppUpdateController c=new AppUpdateController(host.get());c.startup();assertFalse(c.showing());c.close();}
    }
    @Test public void deleteRetractsExistingPopupWithoutMarkingItClosed()throws Exception{
        setRows(new JSONArray().put(notice(1,true)));MessageHub.fetch(context);
        try(var host=Robolectric.buildActivity(Activity.class).setup()){
            AppUpdateController c=new AppUpdateController(host.get());c.startup();assertTrue(c.showing());setRows(new JSONArray());MessageHub.fetch(context);c.reconcileAnnouncements();assertFalse(c.showing());assertEquals(0,MessageHub.unread(context));assertFalse(context.getSharedPreferences("message_hub",0).getBoolean("closed_1",false));c.close();
        }
    }
    @Test public void scheduleArrivingAfterEmptyStartupCanStillShow()throws Exception{
        MessageHub.fetch(context);try(var host=Robolectric.buildActivity(Activity.class).setup()){
            AppUpdateController c=new AppUpdateController(host.get());c.startup();assertFalse(c.showing());setRows(new JSONArray().put(notice(2,true)));MessageHub.fetch(context);c.startup();assertTrue(c.showing());c.close();
        }
    }
    @Test public void pinningAnActiveAnnouncementDoesNotInterruptItsPopup()throws Exception{
        setRows(new JSONArray().put(notice(1,true)));MessageHub.fetch(context);
        try(var host=Robolectric.buildActivity(Activity.class).setup()){
            AppUpdateController c=new AppUpdateController(host.get());c.startup();Dialog original=dialog(c);assertTrue(c.showing());setRows(new JSONArray().put(notice(1,true).put("pinned",1).put("updated_at",2)));MessageHub.fetch(context);c.reconcileAnnouncements();assertTrue(c.showing());assertSame(original,dialog(c));
            setRows(new JSONArray().put(notice(1,false)));MessageHub.fetch(context);c.reconcileAnnouncements();assertFalse(c.showing());c.close();
        }
    }
    @Test public void foregroundPollingRemovesDeletedCardsAndDoesNotRedrawUnchangedCards()throws Exception{
        setRows(new JSONArray().put(notice(1,true)));MessageHub.fetch(context);
        try(var host=Robolectric.buildActivity(AnnouncementsActivity.class).create().start().resume().visible()){
            AnnouncementsActivity a=host.get();flush(a);android.widget.LinearLayout rows=ReflectionHelpers.getField(a,"rows");View card=rows.getChildAt(0);assertTrue(copy(a.root).contains("保留消息中心正文1"));
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(5));flush(a);assertSame(card,rows.getChildAt(0));
            setRows(new JSONArray());Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(5));flush(a);assertFalse(copy(a.root).contains("保留消息中心正文1"));assertTrue(copy(a.root).contains("暂无生效公告"));
            host.pause();int count=reads.get();Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(15));flush(a);assertEquals(count,reads.get());
        }
    }
    @Test public void messageCenterRefreshesDeletionAndBadge()throws Exception{
        setRows(new JSONArray().put(notice(1,false)));MessageHub.fetch(context);
        try(var host=Robolectric.buildActivity(MessageCenterActivity.class).create().start().resume().visible()){
            MessageCenterActivity a=host.get();flush(a);assertNotNull(a.root.findViewWithTag("message_unread_system"));setRows(new JSONArray());Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(5));flush(a);assertNull(a.root.findViewWithTag("message_unread_system"));assertTrue(copy(a.root).contains("暂无系统公告"));
        }
    }
    @Test public void offlineAndMalformedSnapshotsDoNotEraseKnownAnnouncements()throws Exception{
        setRows(new JSONArray().put(notice(1,true)));MessageHub.fetch(context);fail=true;try{MessageHub.fetch(context);fail();}catch(Exception expected){}assertEquals(1,MessageHub.announcements(context).length());fail=false;response=new JSONObject();try{MessageHub.fetch(context);fail();}catch(IOException expected){}assertEquals(1,MessageHub.announcements(context).length());
    }
}
