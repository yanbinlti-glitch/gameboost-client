package cn.xiaoduola.gameboost;

import android.app.*;
import android.app.job.*;
import android.content.*;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.lang.reflect.*;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35,qualifiers="w393dp-h852dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class AppCompletionTest {
    private android.content.Context c;
    private static void set(Class<?> type,String name,Object value)throws Exception{Field f=type.getDeclaredField(name);f.setAccessible(true);f.set(null,value);}
    private static void field(Object owner,String name,Object value)throws Exception{Field f=owner.getClass().getDeclaredField(name);f.setAccessible(true);f.set(owner,value);}
    @Before public void setup()throws Exception{c=RuntimeEnvironment.getApplication();set(AccountClient.class,"cached",new JSONObject().put("account",new JSONObject().put("email","completion@example.com")));set(MessageHub.class,"cached",new JSONObject());set(MessageHub.class,"owner","");set(UpdateDownloadService.class,"current",null);}
    @After public void reset()throws Exception{MessageCheckJob.configure(c,false);set(UpdateDownloadService.class,"current",null);set(AccountClient.class,"cached",new JSONObject());set(MessageHub.class,"cached",new JSONObject());set(MessageHub.class,"owner","");}
    @Test public void offlineCacheIsAccountIsolatedAtomicBoundedAndOutsideSharedProviders()throws Exception{
        AccountCache.write(c,"alpha@example.com","support",new JSONObject().put("text","账号甲的记录"));
        assertEquals("账号甲的记录",AccountCache.read(c,"ALPHA@example.com","support").getString("text"));assertFalse(AccountCache.read(c,"beta@example.com","support").has("text"));
        try{AccountCache.write(c,"alpha@example.com","support",new JSONObject().put("huge","x".repeat(4*1024*1024)));fail();}catch(IOException expected){}
        assertEquals("账号甲的记录",AccountCache.read(c,"alpha@example.com","support").getString("text"));
        AccountCache.write(c,"alpha@example.com","support",new JSONObject().put("text","更新后的记录"));assertEquals("更新后的记录",AccountCache.read(c,"alpha@example.com","support").getString("text"));
        try{AccountCache.write(c,"alpha@example.com","../bad",new JSONObject());fail();}catch(IllegalArgumentException expected){}
        File file=new File(new File(c.getNoBackupFilesDir(),"offline"),AccountCache.key("alpha@example.com")+"-support.json");try(FileOutputStream out=new FileOutputStream(file)){out.write("broken".getBytes(java.nio.charset.StandardCharsets.UTF_8));}assertEquals(0,AccountCache.read(c,"alpha@example.com","support").length());
        File backup=new File(file.getPath()+".bak");if(file.exists())assertTrue(file.delete());try(FileOutputStream out=new FileOutputStream(backup)){out.write("{\"recovered\":true}".getBytes(java.nio.charset.StandardCharsets.UTF_8));}assertTrue(AccountCache.read(c,"alpha@example.com","support").getBoolean("recovered"));
    }
    @Test public void bootstrapSurvivesProcessStateResetAndStillExpiresAnnouncements()throws Exception{
        long now=System.currentTimeMillis()/1000;JSONArray rows=new JSONArray().put(new JSONObject().put("id",1).put("ends_at",now-1)).put(new JSONObject().put("id",2).put("ends_at",now+600));
        AccountCache.write(c,AccountClient.email(c),"bootstrap",new JSONObject().put("announcements",rows).put("_received_elapsed_ms",99999999999L));
        assertEquals(1,MessageHub.announcements(c).length());assertEquals(2,MessageHub.announcements(c).getJSONObject(0).getInt("id"));assertFalse(MessageHub.snapshot(c).has("_received_elapsed_ms"));
        set(AccountClient.class,"cached",new JSONObject().put("account",new JSONObject().put("email","other@example.com")));assertEquals(0,MessageHub.announcements(c).length());
    }
    @Test public void supportCacheKeepsDraftAndClearWatermarkAcrossPageRecreation()throws Exception{
        JSONArray items=new JSONArray().put(new JSONObject().put("id",1).put("sender","admin").put("body","旧消息")).put(new JSONObject().put("id",2).put("sender","admin").put("body","保留消息"));
        AccountCache.write(c,AccountClient.email(c),"support",new JSONObject().put("items",items).put("cleared_through",1).put("draft","草稿文字"));
        try(var host=Robolectric.buildActivity(SupportChatActivity.class).create().start()){
            View root=host.get().getWindow().getDecorView();assertNull(root.findViewWithTag("support_message_1"));assertNotNull(root.findViewWithTag("support_message_2"));assertEquals("草稿文字",((EditText)root.findViewWithTag("support_input")).getText().toString());assertNotNull(root.findViewWithTag("support_attach"));
        }
    }
    @Test public void periodicChecksArePersistedNetworkBoundAndOptIn()throws Exception{
        assertFalse(MessageCheckJob.enabled(c));Shadows.shadowOf((Application)c).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS);
        assertTrue(MessageCheckJob.configure(c,true));JobInfo job=c.getSystemService(JobScheduler.class).getAllPendingJobs().stream().filter(j->j.getService().getClassName().endsWith("MessageCheckJob")).findFirst().orElseThrow();
        assertTrue(job.isPeriodic());assertTrue(job.isPersisted());assertTrue(job.getIntervalMillis()>=15*60*1000L);assertEquals(JobInfo.NETWORK_TYPE_ANY,job.getNetworkType());
        assertTrue(MessageCheckJob.configure(c,false));assertFalse(MessageCheckJob.enabled(c));assertFalse(c.getSystemService(JobScheduler.class).getAllPendingJobs().contains(job));
    }
    @Test public void notificationsDoNotRepeatWhenOtherAnnouncementsAreReadOrRemoved()throws Exception{
        Shadows.shadowOf((Application)c).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS);assertTrue(MessageCheckJob.configure(c,true));
        JSONObject one=new JSONObject().put("id",901).put("updated_at",10).put("kind","system"),two=new JSONObject().put("id",902).put("updated_at",10).put("kind","system");
        JSONObject data=new JSONObject().put("announcements",new JSONArray().put(one).put(two));set(MessageHub.class,"owner",AccountClient.email(c));set(MessageHub.class,"cached",data);
        var service=Robolectric.buildService(MessageCheckJob.class).create();try{
            Method notify=MessageCheckJob.class.getDeclaredMethod("notifyUnread",String.class,JSONObject.class);notify.setAccessible(true);notify.invoke(service.get(),AccountClient.email(c),data);
            android.app.NotificationManager manager=c.getSystemService(android.app.NotificationManager.class);assertEquals(1,Shadows.shadowOf(manager).getAllNotifications().size());manager.cancelAll();
            data.put("announcements",new JSONArray().put(two));notify.invoke(service.get(),AccountClient.email(c),data);assertTrue(Shadows.shadowOf(manager).getAllNotifications().isEmpty());
            two.put("updated_at",11);notify.invoke(service.get(),AccountClient.email(c),data);assertEquals(1,Shadows.shadowOf(manager).getAllNotifications().size());
        }finally{service.destroy();}
    }
    @Test public void persistedLogsRecoverAndClearCannotResurrectOldRecords()throws Exception{
        LocalOperationLog.initialize(c);LocalOperationLog.clear();LocalOperationLog.record("停止游戏连接");Field pending=LocalOperationLog.class.getDeclaredField("disk");pending.setAccessible(true);java.util.concurrent.ExecutorService disk=(java.util.concurrent.ExecutorService)pending.get(null);disk.submit(()->{}).get();
        set(LocalOperationLog.class,"directory",null);LocalOperationLog.initialize(c);assertEquals("停止游戏连接",LocalOperationLog.snapshot().get(0).message);
        LocalOperationLog.clear();disk.submit(()->{}).get();set(LocalOperationLog.class,"directory",null);LocalOperationLog.initialize(c);assertTrue(LocalOperationLog.snapshot().isEmpty());
    }
    @Test public void downloadedAttachmentsAreAvailableOfflineAndIsolatedByAccount()throws Exception{
        byte[] bytes="diagnostic content".getBytes(java.nio.charset.StandardCharsets.UTF_8);SupportMedia.save(c,"account-a",44,"test.txt",bytes);
        assertArrayEquals(bytes,SupportMedia.cached(c,"account-a",44,"test.txt"));assertNull(SupportMedia.cached(c,"account-b",44,"test.txt"));
    }
    private JSONObject release()throws Exception{return new JSONObject().put("version_code",BuildConfig.VERSION_CODE+1).put("version_name","1.6.4").put("sha256","a".repeat(64)).put("size",4096).put("url","https://example.invalid/app.apk").put("changelog","更新说明");}
    @Test public void destroyingUpdateUiDetachesWithoutCancellingSharedDownload()throws Exception{
        JSONObject release=release();Class<?> type=Class.forName(UpdateDownloadService.class.getName()+"$Task");Constructor<?> ctor=type.getDeclaredConstructor(JSONObject.class);ctor.setAccessible(true);Object task=ctor.newInstance(release);ApkDownload download=new ApkDownload(c);field(task,"download",download);set(UpdateDownloadService.class,"current",task);
        try(var activity=Robolectric.buildActivity(Activity.class).setup()){
            AppUpdateController first=new AppUpdateController(activity.get());first.manual(release);first.close();assertFalse(download.isCancelled());
            AppUpdateController next=new AppUpdateController(activity.get());next.manual(release);assertTrue(next.showing());UpdateDownloadService.pause();assertTrue(download.isCancelled());Shadows.shadowOf(Looper.getMainLooper()).idle();next.close();
        }
    }
    @Test public void failedTaskPersistenceDoesNotLeaveAnUnstartedDownloadRunning()throws Exception{
        File blocked=File.createTempFile("blocked-cache-",".tmp",c.getCacheDir());android.content.Context wrapped=new ContextWrapper(c){@Override public File getNoBackupFilesDir(){return blocked;}};
        try{UpdateDownloadService.start(wrapped,release());fail("metadata write should fail");}catch(IllegalStateException expected){}
        Field task=UpdateDownloadService.class.getDeclaredField("current");task.setAccessible(true);assertNull(task.get(null));assertTrue(blocked.delete());
    }
    @Test public void unfinishedUpdateMetadataRestoresAsResumableAfterProcessLoss()throws Exception{
        AccountCache.write(c,"application","download",release());UpdateDownloadService.Snapshot saved=UpdateDownloadService.snapshot(c);assertNotNull(saved);assertEquals(AppUpdateController.DownloadState.PAUSED,saved.state);assertNull(saved.file);
    }
    @Test public void closureProgressUsesExistingCardsAndHasWithdrawalAction()throws Exception{
        AccountCache.write(c,AccountClient.email(c),"closure",new JSONObject().put("items",new JSONArray().put(new JSONObject().put("id","request-a").put("status","requested").put("created_at",1700000000))));
        for(String mode:new String[]{"light","dark"}){ThemePalette.appearance(c,mode);try(var activity=Robolectric.buildActivity(ClosureActivity.class).create().start()){View root=activity.get().getWindow().getDecorView();assertTrue(text(root).contains("等待审核"));assertTrue(text(root).contains("撤回申请"));render(root,"closure-"+mode);}}
    }
    @Test public void diagnosticExportContainsOperationsWithoutAccountCredentials()throws Exception{
        LocalOperationLog.clear();LocalOperationLog.record("选择游戏：部落冲突");File file=DiagnosticExport.create(c);String body=new String(java.nio.file.Files.readAllBytes(file.toPath()),java.nio.charset.StandardCharsets.UTF_8);assertTrue(body.contains("选择游戏"));assertFalse(body.contains("completion@example.com"));assertFalse(body.contains("access_token"));
        assertNotNull(androidx.core.content.FileProvider.getUriForFile(c,c.getPackageName()+".support",file));
    }
    private String text(View v){String s=v instanceof TextView t?t.getText().toString():"";if(v instanceof ViewGroup g)for(int i=0;i<g.getChildCount();i++)s+="\n"+text(g.getChildAt(i));return s;}
    private void render(View root,String name)throws Exception{root.measure(View.MeasureSpec.makeMeasureSpec(393,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(852,View.MeasureSpec.EXACTLY));root.layout(0,0,393,852);NativeRender.prepare(root);String dir=System.getProperty("gb.qa.output");if(dir==null)return;android.graphics.Bitmap image=android.graphics.Bitmap.createBitmap(393,852,android.graphics.Bitmap.Config.ARGB_8888);NativeRender.draw(root,new android.graphics.Canvas(image));try(FileOutputStream out=new FileOutputStream(new File(dir,name+".png"))){image.compress(android.graphics.Bitmap.CompressFormat.PNG,100,out);}image.recycle();}
}
