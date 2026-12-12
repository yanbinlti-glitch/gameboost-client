package cn.xiaoduola.gameboost;
import android.animation.ValueAnimator;
import android.content.*;
import android.content.res.Configuration;
import android.graphics.*;
import android.os.Looper;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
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
@Config(sdk=35,qualifiers="w393dp-h852dp-mdpi",shadows=MessageCenterUiTest.Paths.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class MessageCenterUiTest {
 private Context context;private static JSONObject bootstrap;
 @Implements(value=NetworkPaths.class,isInAndroidSdk=false) public static class Paths {
  @Implementation public static HttpURLConnection direct(Context c,URL url){return new HttpURLConnection(url){
   @Override public OutputStream getOutputStream(){return new ByteArrayOutputStream();}@Override public int getResponseCode(){return 200;}@Override public InputStream getInputStream(){return new ByteArrayInputStream(bootstrap.toString().getBytes(StandardCharsets.UTF_8));}@Override public void disconnect(){}@Override public boolean usingProxy(){return false;}@Override public void connect(){}
  };}
 }
 private JSONObject notice(long id,String kind,String body,double at)throws Exception{return new JSONObject().put("id",id).put("kind",kind).put("title",kind.equals("update")?"版本发布":"系统通知").put("body",body).put("created_at",at).put("updated_at",at);}
 @Before public void reset()throws Exception{
  context=RuntimeEnvironment.getApplication();context.getSharedPreferences("message_hub",0).edit().clear().commit();size(393,1);ThemePalette.select(context,"default",false);ThemePalette.appearance(context,"light");ReflectionHelpers.setStaticField(ValueAnimator.class,"sDurationScale",0f);ReflectionHelpers.setStaticField(AccountClient.class,"cached",new JSONObject().put("account",new JSONObject().put("email","message-ui@example.com").put("access_token","fixture-token")));
  double now=System.currentTimeMillis()/1000d;bootstrap=new JSONObject().put("announcements",new JSONArray().put(notice(101,"system","小哆啦系统公告：部分节点集群升级完成，感谢您的支持。",now-300)).put(notice(102,"system","线路维护已完成。",now-600)).put(notice(201,"update","v1.0.0 正式版现已发布，优化已知问题与界面体验。",now-86400))).put("support_latest",new JSONObject().put("body","您好，已为您核实线路，可尝试切换其他线路。这里还有一段用于核验省略号的较长摘要。").put("created_at",now-10)).put("support_unread",1);
  ReflectionHelpers.setStaticField(MessageHub.class,"cached",bootstrap);ReflectionHelpers.setStaticField(MessageHub.class,"owner",AccountClient.email(context));
 }
 @After public void restore(){ReflectionHelpers.setStaticField(ValueAnimator.class,"sDurationScale",1f);ReflectionHelpers.setStaticField(AccountClient.class,"cached",new JSONObject());ReflectionHelpers.setStaticField(MessageHub.class,"cached",new JSONObject());ReflectionHelpers.setStaticField(MessageHub.class,"owner","");}
 private void size(int width,float font){RuntimeEnvironment.setQualifiers("w"+width+"dp-h852dp-mdpi");Configuration c=RuntimeEnvironment.getApplication().getResources().getConfiguration();c.fontScale=font;RuntimeEnvironment.getApplication().getResources().updateConfiguration(c,null);}
 private void layout(View v,int width){v.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(852,View.MeasureSpec.EXACTLY));v.layout(0,0,width,852);NativeRender.prepare(v);}
 private String copy(View v){String s=v instanceof TextView t?t.getText().toString():"";if(v instanceof ViewGroup g)for(int i=0;i<g.getChildCount();i++)s+="\n"+copy(g.getChildAt(i));return s;}
 private Rect at(View v){int[] p=new int[2];v.getLocationOnScreen(p);return new Rect(p[0],p[1],p[0]+v.getWidth(),p[1]+v.getHeight());}
 private void capture(View v,String name,int width)throws Exception{layout(v,width);String dir=System.getProperty("gb.qa.output");if(dir==null)return;Bitmap b=Bitmap.createBitmap(width,852,Bitmap.Config.ARGB_8888);NativeRender.draw(v,new Canvas(b));try(FileOutputStream out=new FileOutputStream(new File(dir,name+".png"))){b.compress(Bitmap.CompressFormat.PNG,100,out);}b.recycle();}
 @Test public void twoCardsUseLargerProportionalIconsTwoLineSummariesAndRealUnreadCounts(){
  try(var c=Robolectric.buildActivity(MessageCenterActivity.class).create().start().visible()){
   View root=c.get().getWindow().getDecorView();layout(root,393);for(String key:new String[]{"system","support"}){
    ViewGroup row=root.findViewWithTag("message_category_"+key),badge=root.findViewWithTag("message_icon_"+key);assertNotNull(row);assertTrue(row.getHeight()>=104);assertEquals(48,badge.getWidth());assertEquals(48,badge.getHeight());assertEquals(26,badge.getChildAt(0).getWidth());assertEquals(at(row).centerY(),at(badge).centerY(),1);TextView preview=root.findViewWithTag("message_preview_"+key),title=root.findViewWithTag("message_title_"+key),clock=root.findViewWithTag("message_time_"+key);assertEquals(2,preview.getMaxLines());assertFalse(preview.getIncludeFontPadding());assertTrue(at(title).right<=at(clock).left);assertTrue(preview.getLineCount()<=2);
   }
   assertEquals("2",((TextView)root.findViewWithTag("message_unread_system")).getText().toString());assertEquals("1",((TextView)root.findViewWithTag("message_unread_support")).getText().toString());assertNull(root.findViewWithTag("message_category_update"));assertEquals("5分钟前",((TextView)root.findViewWithTag("message_time_system")).getText().toString());
  }
 }
 @Test public void categoryCardsOpenTheirOwnNativeDestinations(){
  try(var c=Robolectric.buildActivity(MessageCenterActivity.class).create().start().visible()){
   View root=c.get().root;for(String key:new String[]{"system","support"}){
    root.findViewWithTag("message_category_"+key).performClick();Intent next=shadowOf(c.get()).getNextStartedActivity();assertEquals("support".equals(key)?SupportChatActivity.class.getName():AnnouncementsActivity.class.getName(),next.getComponent().getClassName());if(!"support".equals(key))assertEquals(key,next.getStringExtra("category"));
   }
   assertEquals(-1,shadowOf(c.get()).getPendingTransitionEnterAnimationResourceId());
  }
 }
 @Test public void readingOneCategoryDoesNotClearTheOtherCategoryOrSupport()throws Exception{
  assertEquals(3,MessageHub.unread(context));
  try(var update=Robolectric.buildActivity(AnnouncementsActivity.class,new Intent(context,AnnouncementsActivity.class).putExtra("category","update")).create().start().visible()){
   assertTrue(copy(update.get().root).contains("v1.0.0"));assertFalse(copy(update.get().root).contains("节点集群"));assertEquals(0,MessageHub.announcementUnread(context,"update"));assertEquals(2,MessageHub.announcementUnread(context,"system"));assertEquals(3,MessageHub.unread(context));
  }
  try(var system=Robolectric.buildActivity(AnnouncementsActivity.class,new Intent(context,AnnouncementsActivity.class).putExtra("category","system")).create().start().visible()){
   assertTrue(copy(system.get().root).contains("节点集群"));assertFalse(copy(system.get().root).contains("v1.0.0"));assertEquals(1,MessageHub.unread(context));assertEquals(1,MessageHub.snapshot(context).optInt("support_unread"));
  }
 }
 @Test public void returningFromReadAnnouncementsImmediatelyRefreshesTheBadge()throws Exception{
  try(var c=Robolectric.buildActivity(MessageCenterActivity.class).create().start().visible()){
   MessageHub.read(context,MessageHub.announcements(context,"system"));c.resume();c.get().worker.submit(()->{}).get(5,TimeUnit.SECONDS);shadowOf(Looper.getMainLooper()).idle();assertNull(c.get().root.findViewWithTag("message_unread_system"));assertNull(c.get().root.findViewWithTag("message_unread_update"));assertNotNull(c.get().root.findViewWithTag("message_unread_support"));
  }
 }
 @Test public void legacyAllAnnouncementsAndAccountIsolationRemainCompatible()throws Exception{
  JSONObject cached=new JSONObject(bootstrap.toString());cached.getJSONArray("announcements").put(new JSONObject().put("id",301).put("updated_at",1).put("title","兼容旧通知"));ReflectionHelpers.setStaticField(MessageHub.class,"cached",cached);assertEquals(3,MessageHub.announcements(context,"system").length());assertEquals(4,MessageHub.announcements(context).length());assertEquals(4,MessageHub.announcements(context,"unknown").length());
  ReflectionHelpers.setStaticField(AccountClient.class,"cached",new JSONObject().put("account",new JSONObject().put("email","other@example.com")));assertEquals(0,MessageHub.announcements(context,"system").length());assertEquals(0,MessageHub.announcements(context,"update").length());assertEquals(0,MessageHub.unread(context));
 }
 @Test public void lightDarkAndLargeFontsRenderWithoutTitleBadgeOrSummaryOverlap()throws Exception{
  MessageHub.read(context,MessageHub.announcements(context,"update"));
  for(String mode:new String[]{"light","dark"})for(int width:new int[]{393,320}){
   size(width,width==320?2:1);ThemePalette.appearance(context,mode);if(width==320){bootstrap.put("support_unread",120);ReflectionHelpers.setStaticField(MessageHub.class,"cached",bootstrap);}else{bootstrap.put("support_unread",1);ReflectionHelpers.setStaticField(MessageHub.class,"cached",bootstrap);}
   try(var c=Robolectric.buildActivity(MessageCenterActivity.class).create().start().visible()){
    View root=c.get().getWindow().getDecorView();layout(root,width);for(String key:new String[]{"system","support"}){ViewGroup row=root.findViewWithTag("message_category_"+key),badge=root.findViewWithTag("message_icon_"+key);TextView title=root.findViewWithTag("message_title_"+key),preview=root.findViewWithTag("message_preview_"+key);assertTrue(at(badge).right<at(title).left);assertEquals(0,title.getLayout().getEllipsisCount(title.getLineCount()-1));assertTrue(at(preview).bottom<=at(row).bottom-12);if(width==320){assertEquals(52,badge.getWidth());View unread=root.findViewWithTag("message_unread_"+key);if(unread!=null)assertTrue(at(title).right<=at(unread).left);}}
    capture(root,"messages-"+mode+(width==320?"-large":""),width);
   }
  }
 }
}
