package cn.xiaoduola.gameboost;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import java.io.*;
import java.lang.reflect.Field;
import java.net.*;
import java.security.MessageDigest;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import org.robolectric.android.controller.ActivityController;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35)
public class MessageHubTest {
    private Context context;
    private static void set(Class<?> type,String key,Object value)throws Exception{Field f=type.getDeclaredField(key);f.setAccessible(true);f.set(null,value);}
    private static Dialog dialog(AppUpdateController c)throws Exception{Field f=AppUpdateController.class.getDeclaredField("dialog");f.setAccessible(true);return (Dialog)f.get(c);}
    private static String copy(View v){String result=v instanceof TextView?((TextView)v).getText().toString():"";if(v instanceof ViewGroup)for(int i=0;i<((ViewGroup)v).getChildCount();i++)result+="\n"+copy(((ViewGroup)v).getChildAt(i));return result;}
    @Before public void reset()throws Exception{context=RuntimeEnvironment.getApplication();context.getSharedPreferences("message_hub",0).edit().clear().commit();context.getSharedPreferences("app_updates",0).edit().clear().commit();set(AccountClient.class,"cached",new JSONObject());set(MessageHub.class,"owner","未登录");set(MessageHub.class,"cached",new JSONObject());set(AppUpdateController.class,"consumed",false);set(AppUpdateController.class,"active",null);set(AppUpdateController.class,"installPending",false);Field paths=androidx.core.content.FileProvider.class.getDeclaredField("sCache");paths.setAccessible(true);((java.util.Map<?,?>)paths.get(null)).clear();}
    private JSONObject announcement(int id,String frequency)throws Exception{return new JSONObject().put("id",id).put("title","维护公告").put("body","线路维护，请稍后重试").put("kind","system").put("popup",1).put("frequency",frequency).put("updated_at",10).put("created_at",System.currentTimeMillis()/1000-300);}
    private JSONObject release(boolean force)throws Exception{return new JSONObject().put("version_code",BuildConfig.VERSION_CODE+1).put("version_name","0.7.7").put("force_update",force).put("size",32*1024*1024).put("sha256","a".repeat(64)).put("url","https://example.com/update.apk").put("changelog","修复连接体验");}
    @Test public void startupUpdateWinsAndRotationReattachesWithoutSecondAnnouncement()throws Exception{
        set(MessageHub.class,"cached",new JSONObject().put("release",release(false)).put("announcements",new JSONArray().put(announcement(1,"always"))));
        try(ActivityController<Activity> host=Robolectric.buildActivity(Activity.class).setup()){
            AppUpdateController c=new AppUpdateController(host.get());c.startup();assertTrue(c.showing());assertTrue(copy(dialog(c).getWindow().getDecorView()).contains("发现新版本"));c.close();
            AppUpdateController next=new AppUpdateController(host.get());next.startup();assertTrue(next.showing());dialog(next).cancel();org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();next.startup();assertFalse(next.showing());next.close();
        }
    }
    @Test public void forcedUpdateCannotBeClosedByBackAndHasNoLaterAction()throws Exception{
        set(MessageHub.class,"cached",new JSONObject().put("release",release(true)));
        try(ActivityController<Activity> host=Robolectric.buildActivity(Activity.class).setup()){
            AppUpdateController c=new AppUpdateController(host.get());c.startup();assertTrue(c.forced());assertFalse(copy(dialog(c).getWindow().getDecorView()).contains("暂不更新"));assertFalse(copy(dialog(c).getWindow().getDecorView()).contains("稍后更新"));dialog(c).onBackPressed();assertTrue(c.showing());c.close();
        }
    }
    @Test public void laterSurvivesColdStartExpiresAtOneDayAndManualUpdateBypassesIt()throws Exception{
        JSONObject r=release(false).put("popup",1).put("frequency","always").put("title","本次软件更新");
        JSONObject data=new JSONObject().put("release",r).put("server_time",2000000).put("_received_elapsed_ms",android.os.SystemClock.elapsedRealtime());set(MessageHub.class,"cached",data);
        try(var host=Robolectric.buildActivity(Activity.class).setup()){
            AppUpdateController c=new AppUpdateController(host.get());c.startup();assertTrue(c.showing());assertTrue(copy(dialog(c).getWindow().getDecorView()).contains("本次软件更新"));dialog(c).getWindow().getDecorView().findViewWithTag("popup_later").performClick();c.close();
            assertFalse(MessageHub.updatePopup(context,r));set(AppUpdateController.class,"consumed",false);set(AppUpdateController.class,"active",null);
            AppUpdateController cold=new AppUpdateController(host.get());cold.startup();assertFalse(cold.showing());cold.manual(r);assertTrue(cold.showing());cold.close();
            JSONObject next=new JSONObject(r.toString()).put("version_code",BuildConfig.VERSION_CODE+2);assertTrue(MessageHub.updatePopup(context,next));
            data.put("server_time",2000000+86400-1);set(MessageHub.class,"cached",data);assertFalse(MessageHub.updatePopup(context,r));
            data.put("server_time",2000000+86400);set(MessageHub.class,"cached",data);assertTrue(MessageHub.updatePopup(context,r));
        }
    }
    @Test public void silentAndOncePoliciesDoNotBlockManualUpdateOrConsumeAnnouncementSlot()throws Exception{
        JSONObject r=release(false).put("popup",0),a=announcement(21,"always");set(MessageHub.class,"cached",new JSONObject().put("release",r).put("announcements",new JSONArray().put(a)));
        try(var host=Robolectric.buildActivity(Activity.class).setup()){
            AppUpdateController c=new AppUpdateController(host.get());c.startup();assertTrue(c.showing());assertTrue(copy(dialog(c).getWindow().getDecorView()).contains("维护公告"));c.close();
            AppUpdateController manual=new AppUpdateController(host.get());manual.manual(r);assertTrue(manual.showing());manual.close();
        }
        r.put("popup",1).put("frequency","once");context.getSharedPreferences("app_updates",0).edit().clear().commit();assertTrue(MessageHub.updatePopup(context,r));MessageHub.updateShown(context,r);assertFalse(MessageHub.updatePopup(context,r));
        r.put("frequency","always");assertTrue(MessageHub.updatePopup(context,r));r.put("version_code",BuildConfig.VERSION_CODE);assertFalse(MessageHub.updatePopup(context,r));
    }
    @Test public void unreadAndPopupClosureAreSeparateAndAccountChangesHideSupport()throws Exception{
        JSONObject a=announcement(1,"once");JSONArray rows=new JSONArray().put(a);set(MessageHub.class,"cached",new JSONObject().put("announcements",rows).put("support_unread",2));
        assertEquals(3,MessageHub.unread(context));MessageHub.read(context,rows);assertEquals(2,MessageHub.unread(context));assertNotNull(MessageHub.popup(context));context.getSharedPreferences("message_hub",0).edit().putBoolean("closed_1",true).commit();assertNull(MessageHub.popup(context));
        set(AccountClient.class,"cached",new JSONObject().put("account",new JSONObject().put("email","other@example.com")));assertEquals(0,MessageHub.unread(context));
    }
    @Test public void diagnosticContainsUsefulStateWithoutStoredSecrets()throws Exception{
        set(AccountClient.class,"cached",new JSONObject().put("access_token","SECRET_TOKEN").put("password","SECRET_PASSWORD").put("device_key","SECRET_KEY"));String text=MessageHub.diagnostic(context);assertTrue(text.contains(BuildConfig.VERSION_NAME));assertTrue(text.contains("出口"));assertTrue(text.contains("Android"));assertFalse(text.contains("SECRET"));
    }
    @Test public void rangeValidationRejectsWrongOffsetsTotalsAndTruncatedRanges()throws Exception{
        ApkDownload.validateRange("bytes 2-5/6",2,6);for(String value:new String[]{"bytes 0-5/6","bytes 2-4/6","bytes 2-5/9","bytes */6",null}){try{ApkDownload.validateRange(value,2,6);fail("invalid range accepted");}catch(IOException expected){}}
    }
    static final class Response extends HttpURLConnection {
        final byte[] bytes;final String range;final int code;String requested;
        Response(byte[] b,int code,String range)throws Exception{super(new URL("https://example.com/update.apk"));bytes=b;this.code=code;this.range=range;}
        @Override public void setRequestProperty(String key,String value){if("Range".equals(key))requested=value;}
        @Override public int getResponseCode(){return code;}
        @Override public String getHeaderField(String key){return "Content-Range".equals(key)?range:null;}
        @Override public long getContentLengthLong(){return bytes.length;}
        @Override public InputStream getInputStream(){return new ByteArrayInputStream(bytes);}
        @Override public void connect(){} @Override public void disconnect(){} @Override public boolean usingProxy(){return false;}
    }
    private JSONObject packageInfo(byte[] bytes)throws Exception{File tmp=File.createTempFile("apk-test",".tmp",context.getCacheDir());try(FileOutputStream out=new FileOutputStream(tmp)){out.write(bytes);}String sha=ApkDownload.sha256(tmp);assertTrue(tmp.delete());return release(false).put("sha256",sha).put("size",bytes.length);}
    @Test public void resumesPartialFileAndRestartsWhenRangeIsIgnored()throws Exception{
        byte[] bytes="complete-apk-fixture".getBytes(java.nio.charset.StandardCharsets.UTF_8);JSONObject info=packageInfo(bytes);File file=ApkDownload.file(context,info);try(FileOutputStream out=new FileOutputStream(file)){out.write(bytes,0,4);}Response partial=new Response(java.util.Arrays.copyOfRange(bytes,4,bytes.length),206,"bytes 4-"+(bytes.length-1)+"/"+bytes.length);
        assertEquals(file,new ApkDownload(context,url->partial).run(info,(b,t,s)->{}));assertEquals("bytes=4-",partial.requested);assertArrayEquals(bytes,java.nio.file.Files.readAllBytes(file.toPath()));assertTrue(file.delete());
        try(FileOutputStream out=new FileOutputStream(file)){out.write(bytes,0,2);}Response full=new Response(bytes,200,null);new ApkDownload(context,url->full).run(info,(b,t,s)->{});assertArrayEquals(bytes,java.nio.file.Files.readAllBytes(file.toPath()));assertTrue(file.delete());
    }
    @Test public void hashFailureDeletesCorruptPackageAndCancellationKeepsPartial()throws Exception{
        byte[] bytes="apk".getBytes(java.nio.charset.StandardCharsets.UTF_8);JSONObject info=packageInfo(bytes).put("sha256","0".repeat(64));File file=ApkDownload.file(context,info);try{new ApkDownload(context,url->new Response(bytes,200,null)).run(info,(b,t,s)->{});fail();}catch(IOException expected){assertTrue(expected.getMessage().contains("SHA-256"));}assertFalse(file.exists());
        try(FileOutputStream out=new FileOutputStream(file)){out.write(bytes,0,1);}ApkDownload task=new ApkDownload(context,url->{throw new AssertionError("cancel must not open a network connection");});task.close();try{task.run(info,(b,t,s)->{});fail();}catch(IOException expected){}assertEquals(1,file.length());assertTrue(file.delete());
    }
    @Test public void badReleaseCannotCreateDownloadOutsideCache()throws Exception{JSONObject r=release(false).put("sha256","../../invalid");try{ApkDownload.validate(r);fail();}catch(IOException expected){}r=release(false).put("url","http://example.com/x.apk");try{ApkDownload.validate(r);fail();}catch(IOException expected){}}
    @Test public void manifestRegistersPrivatePagesAndProviderSharesOnlyUpdateCache()throws Exception{
        android.content.pm.PackageManager pm=context.getPackageManager();
        for(Class<?> type:new Class<?>[]{MessageCenterActivity.class,AnnouncementsActivity.class,SupportChatActivity.class})assertFalse(pm.getActivityInfo(new android.content.ComponentName(context,type),0).exported);
        File file=new File(ApkDownload.directory(context),"fixture.apk");try(FileOutputStream out=new FileOutputStream(file)){out.write(1);}
        android.net.Uri uri=androidx.core.content.FileProvider.getUriForFile(context,context.getPackageName()+".updates",file);assertEquals("content",uri.getScheme());
        try{androidx.core.content.FileProvider.getUriForFile(context,context.getPackageName()+".updates",new File(context.getFilesDir(),"private-token"));fail("private files must not be shared");}catch(IllegalArgumentException expected){}assertTrue(file.delete());
    }
    @Test public void homeNotificationAndAboutUpdateEntryAreWired()throws Exception{
        try(ActivityController<MainActivity> host=Robolectric.buildActivity(MainActivity.class).create().start()){
            String home=copy(host.get().getWindow().getDecorView());assertFalse(home.contains("测试版"));
            java.lang.reflect.Method about=MainActivity.class.getDeclaredMethod("about",android.widget.LinearLayout.class);about.setAccessible(true);android.widget.LinearLayout container=new android.widget.LinearLayout(host.get());about.invoke(host.get(),container);assertTrue(copy(container).contains("检查更新"));
        }
    }
    @Test public void packageSignatureMismatchIsRejectedBeforeInstaller()throws Exception{
        try(ActivityController<Activity> host=Robolectric.buildActivity(Activity.class).setup()){
            AppUpdateController c=new AppUpdateController(host.get());android.content.pm.PackageManager pm=host.get().getPackageManager();android.content.pm.PackageInfo installed=pm.getPackageInfo(context.getPackageName(),android.content.pm.PackageManager.GET_SIGNATURES);installed.signatures=new android.content.pm.Signature[]{new android.content.pm.Signature(new byte[]{1,2,3})};org.robolectric.Shadows.shadowOf(pm).installPackage(installed);
            JSONObject r=release(false);File file=ApkDownload.file(context,r);try(FileOutputStream out=new FileOutputStream(file)){out.write(1);}
            android.content.pm.PackageInfo archive=new android.content.pm.PackageInfo();archive.packageName=context.getPackageName();archive.versionCode=r.getInt("version_code");archive.versionName=r.getString("version_name");archive.signatures=installed.signatures;org.robolectric.Shadows.shadowOf(pm).setPackageArchiveInfo(file.getPath(),archive);
            java.lang.reflect.Method verify=AppUpdateController.class.getDeclaredMethod("verifyPackage",File.class,JSONObject.class);verify.setAccessible(true);verify.invoke(c,file,r);
            archive.signatures=new android.content.pm.Signature[]{new android.content.pm.Signature(new byte[]{9,9,9})};org.robolectric.Shadows.shadowOf(pm).setPackageArchiveInfo(file.getPath(),archive);
            try{verify.invoke(c,file,r);fail("foreign signature accepted");}catch(java.lang.reflect.InvocationTargetException expected){assertTrue(expected.getCause() instanceof IOException);}assertFalse(file.exists());c.close();
        }
    }
    @Test public void unknownSourceSettingsReturnContinuesWithPrivateContentUri()throws Exception{
        try(ActivityController<Activity> host=Robolectric.buildActivity(Activity.class).setup()){
            AppUpdateController c=new AppUpdateController(host.get());c.manual(release(false));File file=new File(ApkDownload.directory(context),"install-fixture.apk");try(FileOutputStream out=new FileOutputStream(file)){out.write(1);}
            Field verified=AppUpdateController.class.getDeclaredField("verified");verified.setAccessible(true);verified.set(c,file);java.lang.reflect.Method install=AppUpdateController.class.getDeclaredMethod("install");install.setAccessible(true);org.robolectric.Shadows.shadowOf(host.get().getPackageManager()).setCanRequestPackageInstalls(false);install.invoke(c);
            assertEquals(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,org.robolectric.Shadows.shadowOf(host.get()).getNextStartedActivity().getAction());org.robolectric.Shadows.shadowOf(host.get().getPackageManager()).setCanRequestPackageInstalls(true);android.net.Uri installUri=androidx.core.content.FileProvider.getUriForFile(host.get(),host.get().getPackageName()+".updates",file);android.content.Intent installer=new android.content.Intent(android.content.Intent.ACTION_VIEW).setDataAndType(installUri,"application/vnd.android.package-archive");android.content.pm.ResolveInfo resolved=new android.content.pm.ResolveInfo();resolved.activityInfo=new android.content.pm.ActivityInfo();resolved.activityInfo.packageName="com.android.packageinstaller";resolved.activityInfo.name="Installer";resolved.activityInfo.exported=true;org.robolectric.Shadows.shadowOf(host.get().getPackageManager()).addResolveInfoForIntent(installer,resolved);c.resume();android.content.Intent intent=org.robolectric.Shadows.shadowOf(host.get()).getNextStartedActivity();assertNotNull(copy(dialog(c).getWindow().getDecorView())+" package="+host.get().getPackageName()+" allowed="+host.get().getPackageManager().canRequestPackageInstalls(),intent);assertEquals(android.content.Intent.ACTION_VIEW,intent.getAction());assertEquals("content",intent.getData().getScheme());assertTrue((intent.getFlags()&android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)!=0);assertTrue(file.delete());c.close();
        }
    }
    private String bounds(View v){String result=v.getClass().getSimpleName()+" "+v.getX()+","+v.getY()+" "+v.getWidth()+"x"+v.getHeight()+" "+(v instanceof TextView?((TextView)v).getText():"")+"\n";if(v instanceof ViewGroup)for(int i=0;i<((ViewGroup)v).getChildCount();i++)result+=bounds(((ViewGroup)v).getChildAt(i));return result;}
    private void render(View decor,String name)throws Exception{String path=System.getProperty("gb.qa.output");if(path==null)return;int width=393,height=852;decor.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(height,View.MeasureSpec.EXACTLY));decor.layout(0,0,width,height);android.graphics.Bitmap bitmap=android.graphics.Bitmap.createBitmap(width,height,android.graphics.Bitmap.Config.ARGB_8888);NativeRender.draw(decor,new android.graphics.Canvas(bitmap));java.nio.file.Files.write(new File(path,name+"-layout.txt").toPath(),bounds(decor).getBytes(java.nio.charset.StandardCharsets.UTF_8));try(FileOutputStream out=new FileOutputStream(new File(path,name+".png"))){bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG,100,out);}bitmap.recycle();}
    @Test @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    public void messageAndAnnouncementScreensRenderFromFixtures()throws Exception{
        RuntimeEnvironment.setQualifiers("w393dp-h852dp-mdpi");set(MessageHub.class,"cached",new JSONObject().put("announcements",new JSONArray().put(announcement(1,"once"))).put("support_unread",2));
        try(ActivityController<MessageCenterActivity> host=Robolectric.buildActivity(MessageCenterActivity.class).create().start()){assertTrue(copy(host.get().getWindow().getDecorView()).contains("在线客服"));render(host.get().getWindow().getDecorView(),"message-center");}
        try(ActivityController<AnnouncementsActivity> host=Robolectric.buildActivity(AnnouncementsActivity.class).create().start()){assertTrue(copy(host.get().getWindow().getDecorView()).contains("线路维护"));render(host.get().getWindow().getDecorView(),"announcements");}
        set(AccountClient.class,"cached",new JSONObject().put("account",new JSONObject().put("email","fixture@example.com")));
        try(ActivityController<SupportChatActivity> host=Robolectric.buildActivity(SupportChatActivity.class).create().start()){
            Field messages=SupportChatActivity.class.getDeclaredField("messages");messages.setAccessible(true);java.util.Map<Long,JSONObject> rows=(java.util.Map<Long,JSONObject>)messages.get(host.get());
            rows.put(1L,new JSONObject().put("sender","customer").put("body","你好，连接线路时遇到问题。").put("created_at",System.currentTimeMillis()/1000-60));
            rows.put(2L,new JSONObject().put("sender","admin").put("body","你好，请点击输入框旁的诊断按钮，我来帮你查看。").put("created_at",System.currentTimeMillis()/1000));
            java.lang.reflect.Method draw=SupportChatActivity.class.getDeclaredMethod("draw",boolean.class);draw.setAccessible(true);draw.invoke(host.get(),false);render(host.get().getWindow().getDecorView(),"support-chat");
            View decor=host.get().getWindow().getDecorView();View self=decor.findViewWithTag("support_message_1"),bubble=decor.findViewWithTag("support_bubble_1");assertTrue("player bubble must align on the right",bubble.getX()>0);assertEquals(self.getWidth(),bubble.getRight());
        }
        try(ActivityController<Activity> host=Robolectric.buildActivity(Activity.class).setup()){AppUpdateController c=new AppUpdateController(host.get());c.manual(release(false));render(dialog(c).getWindow().getDecorView(),"update-dialog");c.close();}
    }
}
