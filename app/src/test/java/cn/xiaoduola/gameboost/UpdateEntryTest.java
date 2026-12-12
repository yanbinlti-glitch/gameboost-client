package cn.xiaoduola.gameboost;

import android.animation.ValueAnimator;
import android.app.*;
import android.content.*;
import android.os.Bundle;
import android.view.View;
import android.widget.TextView;
import java.lang.reflect.Constructor;
import org.json.JSONObject;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.util.ReflectionHelpers;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35,qualifiers="w393dp-h852dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class UpdateEntryTest {
    private Context context;
    private JSONObject release;
    private Object task;
    @Before public void reset()throws Exception{
        context=RuntimeEnvironment.getApplication();
        ReflectionHelpers.setStaticField(ValueAnimator.class,"sDurationScale",0f);
        ReflectionHelpers.setStaticField(AccountClient.class,"cached",new JSONObject());
        ReflectionHelpers.setStaticField(MessageHub.class,"owner","未登录");
        ReflectionHelpers.setStaticField(MessageHub.class,"cached",new JSONObject());
        ReflectionHelpers.setStaticField(AppUpdateController.class,"active",null);
        ReflectionHelpers.setStaticField(AppUpdateController.class,"consumed",true);
        ReflectionHelpers.setStaticField(AppUpdateController.class,"installPending",false);
        release=new JSONObject().put("version_code",BuildConfig.VERSION_CODE+1).put("version_name","1.6.7").put("sha256","b".repeat(64)).put("url","https://example.com/update.apk").put("size",1000).put("changelog","演示更新说明");
        Constructor<?> constructor=Class.forName(UpdateDownloadService.class.getName()+"$Task").getDeclaredConstructor(JSONObject.class);constructor.setAccessible(true);task=constructor.newInstance(release);
        ReflectionHelpers.setField(task,"bytes",680L);ReflectionHelpers.setField(task,"total",1000L);ReflectionHelpers.setField(task,"speed",2048L);ReflectionHelpers.setField(task,"text","下载中 2.0 KiB/s");
        ReflectionHelpers.setStaticField(UpdateDownloadService.class,"current",task);
    }
    @After public void restore(){
        ReflectionHelpers.setStaticField(UpdateDownloadService.class,"current",null);
        ReflectionHelpers.setStaticField(AppUpdateController.class,"active",null);
        ReflectionHelpers.setStaticField(AppUpdateController.class,"consumed",false);
        ReflectionHelpers.setStaticField(ValueAnimator.class,"sDurationScale",1f);
    }
    private Dialog dialog(AppUpdateController controller){return ReflectionHelpers.getField(controller,"dialog");}
    private void process(MainActivity main){
        ReflectionHelpers.setField(main,"resumed",true);
        ((Runnable)ReflectionHelpers.getField(main,"refreshConnection")).run();
    }
    @Test public void notificationTargetsMainAndDedicatedActivityIsRemoved()throws Exception{
        var service=Robolectric.buildService(UpdateDownloadService.class).create();try{
            Notification notice=ReflectionHelpers.callInstanceMethod(service.get(),"notification",ReflectionHelpers.ClassParameter.from(String.class,"下载中"),ReflectionHelpers.ClassParameter.from(long.class,680L),ReflectionHelpers.ClassParameter.from(long.class,1000L));
            Intent intent=Shadows.shadowOf(notice.contentIntent).getSavedIntent();
            assertEquals(MainActivity.class.getName(),intent.getComponent().getClassName());
            assertTrue(intent.getBooleanExtra("show_update_download",false));
            assertEquals(Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP,intent.getFlags());
            try{context.getPackageManager().getActivityInfo(new ComponentName(context.getPackageName(),context.getPackageName()+".DownloadProgressActivity"),0);fail("dedicated update activity must be unregistered");}catch(android.content.pm.PackageManager.NameNotFoundException expected){}
        }finally{service.destroy();}
    }
    @Test public void coldNotificationShowsExistingDialogWithProgressWithoutWaitingForNetwork()throws Exception{
        Intent intent=new Intent(context,MainActivity.class).putExtra("show_update_download",true);
        try(var host=Robolectric.buildActivity(MainActivity.class,intent).create().start().visible()){
            host.windowFocusChanged(true);MainActivity main=host.get();process(main);
            AppUpdateController updates=ReflectionHelpers.getField(main,"appUpdates");
            assertTrue(updates.showing());View root=dialog(updates).getWindow().getDecorView();
            assertEquals("68%",((TextView)root.findViewWithTag("popup_download_percent")).getText().toString());
            assertEquals("暂停下载",((TextView)root.findViewWithTag("popup_later")).getText().toString());
            assertFalse((boolean)ReflectionHelpers.getField(main,"hubLoading"));
            assertFalse(main.getIntent().hasExtra("show_update_download"));
            Bundle saved=new Bundle();ReflectionHelpers.callInstanceMethod(main,"onSaveInstanceState",ReflectionHelpers.ClassParameter.from(Bundle.class,saved));assertFalse(saved.getBoolean("downloadProgressPending"));
            assertNull(Shadows.shadowOf(main).getNextStartedActivity());
        }
    }
    @Test public void warmNotificationRestoresPausedTaskAndDoesNotDuplicateDialog()throws Exception{
        ReflectionHelpers.setField(task,"state",AppUpdateController.DownloadState.PAUSED);ReflectionHelpers.setField(task,"text","已暂停，可继续下载");
        try(var host=Robolectric.buildActivity(MainActivity.class).create().start().visible()){
            host.windowFocusChanged(true);MainActivity main=host.get();
            Intent intent=new Intent(context,MainActivity.class).putExtra("show_update_download",true);
            ReflectionHelpers.callInstanceMethod(main,"onNewIntent",ReflectionHelpers.ClassParameter.from(Intent.class,intent));process(main);
            AppUpdateController updates=ReflectionHelpers.getField(main,"appUpdates");Dialog original=dialog(updates);assertTrue(original.isShowing());
            assertEquals("继续下载",((TextView)original.getWindow().getDecorView().findViewWithTag("popup_later")).getText().toString());
            host.windowFocusChanged(false);
            Intent repeated=new Intent(context,MainActivity.class).putExtra("show_update_download",true);
            ReflectionHelpers.callInstanceMethod(main,"onNewIntent",ReflectionHelpers.ClassParameter.from(Intent.class,repeated));process(main);
            assertSame(original,dialog(updates));assertFalse((boolean)ReflectionHelpers.getField(main,"downloadProgressPending"));
            assertTrue(updates.showDownloadProgress());assertSame(original,dialog(updates));
            assertFalse(intent.hasExtra("show_update_download"));
        }
    }
    @Test public void downloadEntryReplacesNoticeWithoutMarkingItReadAndPreservesForcedUpdate()throws Exception{
        try(var host=Robolectric.buildActivity(Activity.class).setup()){
            AppUpdateController updates=new AppUpdateController(host.get());
            JSONObject notice=new JSONObject().put("id",-166).put("title","测试公告").put("body","公告正文");
            ReflectionHelpers.callInstanceMethod(updates,"showAnnouncement",ReflectionHelpers.ClassParameter.from(JSONObject.class,notice));Dialog old=dialog(updates);
            assertTrue(updates.showDownloadProgress());assertFalse(old.isShowing());assertTrue(updates.showing());assertFalse(context.getSharedPreferences("message_hub",0).getBoolean("closed_-166",false));updates.close();
            AppUpdateController forced=new AppUpdateController(host.get());forced.manual(new JSONObject(release.toString()).put("force_update",true).put("version_code",BuildConfig.VERSION_CODE+2));Dialog mandatory=dialog(forced);
            assertTrue(forced.showDownloadProgress());assertSame(mandatory,dialog(forced));assertTrue(forced.forced());forced.close();
        }
    }
}
