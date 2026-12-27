package cn.xiaoduola.gameboost;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.net.Uri;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.util.ReflectionHelpers;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35,qualifiers="w393dp-h852dp-mdpi",shadows=SupportComposerTest.Paths.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class SupportComposerTest {
    private final MembershipVisualTest fixture=new MembershipVisualTest();private Context c;
    private static final List<JSONObject> posts=new CopyOnWriteArrayList<>();
    @Implements(value=NetworkPaths.class,isInAndroidSdk=false) public static class Paths {
        @Implementation public static HttpURLConnection direct(Context c,URL url){return new HttpURLConnection(url){
            final ByteArrayOutputStream body=new ByteArrayOutputStream();
            @Override public OutputStream getOutputStream(){return body;}
            @Override public int getResponseCode(){if(body.size()>0)try{posts.add(new JSONObject(body.toString(StandardCharsets.UTF_8)));}catch(Exception e){throw new AssertionError(e);}return 200;}
            @Override public InputStream getInputStream(){return new ByteArrayInputStream("{\"id\":99,\"items\":[],\"has_more\":false,\"announcements\":[]}".getBytes(StandardCharsets.UTF_8));}
            @Override public void disconnect(){}@Override public boolean usingProxy(){return false;}@Override public void connect(){}
        };}
    }
    @Before public void setup()throws Exception{fixture.reset();c=RuntimeEnvironment.getApplication();java.lang.reflect.Field paths=androidx.core.content.FileProvider.class.getDeclaredField("sCache");paths.setAccessible(true);((java.util.Map<?,?>)paths.get(null)).clear();JSONObject state=AccountClient.state(c);state.getJSONObject("account").put("access_token","fixture-access");ReflectionHelpers.setStaticField(AccountClient.class,"cached",state);AccountCache.delete(c.getNoBackupFilesDir(),AccountClient.email(c),"support");posts.clear();}
    @After public void cleanup(){fixture.restore();}
    private org.robolectric.android.controller.ActivityController<SupportChatActivity> open(){return Robolectric.buildActivity(SupportChatActivity.class).create().start();}
    private EditText input(SupportChatActivity a){return a.root.findViewWithTag("support_input");}
    private SupportEmojiPanel emojis(SupportChatActivity a){return a.root.findViewWithTag("support_emoji_panel");}
    private SupportToolsPanel tools(SupportChatActivity a){return a.root.findViewWithTag("support_tools_panel");}
    private void more(SupportChatActivity a){a.root.findViewWithTag("support_more").performClick();}
    private void face(SupportChatActivity a){a.root.findViewWithTag("support_emoji_toggle").performClick();}
    private void action(SupportChatActivity a,String tag){more(a);a.root.findViewWithTag(tag).performClick();}
    private void flush(SupportChatActivity a)throws Exception{org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();a.worker.submit(()->{}).get(3,TimeUnit.SECONDS);Shadows.shadowOf(Looper.getMainLooper()).idle();}
    private String text(View v){String value=v instanceof TextView t?t.getText().toString():"";if(v instanceof ViewGroup g)for(int i=0;i<g.getChildCount();i++)value+="\n"+text(g.getChildAt(i));return value;}
    private void writePhoto(File file)throws Exception{Bitmap bitmap=Bitmap.createBitmap(72,48,Bitmap.Config.ARGB_8888);new Canvas(bitmap).drawColor(0xFF1683FF);try(FileOutputStream out=new FileOutputStream(file)){bitmap.compress(Bitmap.CompressFormat.JPEG,90,out);}bitmap.recycle();}
    @Test public void emojiAndToolsAreIndependentMutuallyExclusiveAndPreserveDraftSelection(){
        try(var host=open()){SupportChatActivity a=host.get();input(a).setText("你好世界");input(a).setSelection(2);face(a);assertTrue(emojis(a).isOpen());assertFalse(tools(a).isOpen());more(a);assertFalse(emojis(a).isOpen());assertTrue(tools(a).isOpen());assertEquals("收起更多功能",a.root.findViewWithTag("support_more").getContentDescription());assertFalse(input(a).getShowSoftInputOnFocus());face(a);assertTrue(emojis(a).isOpen());assertFalse(tools(a).isOpen());a.root.findViewWithTag("support_emoji_all_😊").performClick();assertEquals("你好😊世界",input(a).getText().toString());assertTrue(posts.isEmpty());}
    }
    @Test public void backClosesToolsAndTappingDraftReturnsToKeyboardWithoutSending(){
        try(var host=open()){SupportChatActivity a=host.get();more(a);a.onBackPressed();assertFalse(tools(a).isOpen());assertFalse(a.isFinishing());more(a);input(a).performClick();assertFalse(tools(a).isOpen());assertFalse(emojis(a).isOpen());assertTrue(input(a).getShowSoftInputOnFocus());assertTrue(posts.isEmpty());}
    }
    @Test public void sendButtonAppearsOnlyForContentAndToolsContainWorkingSupportActions(){
        try(var host=open()){SupportChatActivity a=host.get();assertEquals(View.GONE,a.root.findViewWithTag("support_send").getVisibility());input(a).setText("说明文字");assertEquals(View.VISIBLE,a.root.findViewWithTag("support_send").getVisibility());input(a).setText(" ");assertEquals(View.GONE,a.root.findViewWithTag("support_send").getVisibility());more(a);String labels=text(tools(a));for(String label:new String[]{"照片","拍摄","文件","发送诊断"})assertTrue(labels.contains(label));for(String label:new String[]{"戳一戳","收藏","位置"})assertFalse(labels.contains(label));}
    }
    @Test public void photoAndFileUseDifferentSystemPickerFiltersAndKeepDraft(){
        try(var host=open()){SupportChatActivity a=host.get();input(a).setText("未发送的描述");action(a,"support_photo");Intent photo=Shadows.shadowOf(a).getNextStartedActivityForResult().intent;assertEquals(Intent.ACTION_OPEN_DOCUMENT,photo.getAction());assertEquals("image/*",photo.getType());assertFalse(tools(a).isOpen());assertTrue(posts.isEmpty());action(a,"support_attach");Intent file=Shadows.shadowOf(a).getNextStartedActivityForResult().intent;assertEquals("*/*",file.getType());assertTrue(Arrays.asList(file.getStringArrayExtra(Intent.EXTRA_MIME_TYPES)).contains("application/pdf"));assertEquals("未发送的描述",input(a).getText().toString());}
    }
    @Test public void cameraUsesBoundedFileProviderGrantAndCancelledCaptureIsRemoved()throws Exception{
        try(var host=open()){SupportChatActivity a=host.get();action(a,"support_camera");var started=Shadows.shadowOf(a).getNextStartedActivityForResult();assertEquals(android.provider.MediaStore.ACTION_IMAGE_CAPTURE,started.intent.getAction());Uri uri=started.intent.getParcelableExtra(android.provider.MediaStore.EXTRA_OUTPUT,Uri.class);assertNotNull(uri);assertEquals("content",uri.getScheme());assertTrue((started.intent.getFlags()&Intent.FLAG_GRANT_WRITE_URI_PERMISSION)!=0);assertEquals(uri,started.intent.getClipData().getItemAt(0).getUri());String name=ReflectionHelpers.getField(a,"captureName");File file=SupportCapture.file(a,name);assertTrue(file.exists());a.onActivityResult(started.requestCode,Activity.RESULT_CANCELED,null);assertFalse(file.exists());assertNull(ReflectionHelpers.getField(a,"pendingFile"));assertTrue(posts.isEmpty());}
    }
    @Test public void fullSizeCameraResultWithNullIntentRequiresConfirmationAndCancelCleansIt()throws Exception{
        try(var host=open()){SupportChatActivity a=host.get();input(a).setText("拍摄前的草稿");action(a,"support_camera");var started=Shadows.shadowOf(a).getNextStartedActivityForResult();String name=ReflectionHelpers.getField(a,"captureName");File file=SupportCapture.file(a,name);writePhoto(file);a.onActivityResult(started.requestCode,Activity.RESULT_OK,null);assertNotNull(ReflectionHelpers.getField(a,"pendingFile"));assertFalse(((String)ReflectionHelpers.getField(a,"pendingRequest")).isEmpty());assertEquals("拍摄前的草稿",input(a).getText().toString());assertTrue(posts.isEmpty());AlertDialog dialog=ReflectionHelpers.getField(a,"mediaDialog");assertTrue(dialog.isShowing());dialog.getButton(DialogInterface.BUTTON_NEGATIVE).performClick();Shadows.shadowOf(Looper.getMainLooper()).idle();assertNull(ReflectionHelpers.getField(a,"pendingFile"));assertFalse(file.exists());}
    }
    @Test public void captureResultFromOldAccountCannotEnterCurrentAccount()throws Exception{
        try(var host=open()){SupportChatActivity a=host.get();action(a,"support_camera");var started=Shadows.shadowOf(a).getNextStartedActivityForResult();String name=ReflectionHelpers.getField(a,"captureName");File file=SupportCapture.file(a,name);writePhoto(file);ReflectionHelpers.setStaticField(AccountClient.class,"cached",new JSONObject().put("account",new JSONObject().put("email","different@example.com")));a.onActivityResult(started.requestCode,Activity.RESULT_OK,null);assertNull(ReflectionHelpers.getField(a,"pendingFile"));assertFalse(file.exists());assertTrue(posts.isEmpty());}
    }
    @Test public void inFlightCameraAndToolsStateSurviveRotationAndPendingPhotoKeepsItsRequestId()throws Exception{
        Bundle saved=new Bundle();String name;try(var host=open()){SupportChatActivity a=host.get();input(a).setText("保留草稿");action(a,"support_camera");name=ReflectionHelpers.getField(a,"captureName");a.onSaveInstanceState(saved);}
        Bundle pending=new Bundle();String id;try(var host=Robolectric.buildActivity(SupportChatActivity.class).create(saved).start()){SupportChatActivity a=host.get();assertEquals(name,ReflectionHelpers.getField(a,"captureName"));writePhoto(SupportCapture.file(a,name));a.onActivityResult(73,Activity.RESULT_OK,null);id=ReflectionHelpers.getField(a,"pendingRequest");a.onSaveInstanceState(pending);}
        try(var host=Robolectric.buildActivity(SupportChatActivity.class).create(pending).start()){SupportChatActivity a=host.get();assertEquals(id,ReflectionHelpers.getField(a,"pendingRequest"));assertEquals("保留草稿",input(a).getText().toString());Uri uri=ReflectionHelpers.getField(a,"pendingFile");assertNotNull(uri);SupportMedia.Upload upload=SupportMedia.prepare(a,uri);assertTrue(upload.bytes.length>0);java.lang.reflect.Method discard=SupportChatActivity.class.getDeclaredMethod("discardAttachment");discard.setAccessible(true);discard.invoke(a);}
        Bundle panelState=new Bundle();try(var host=open()){more(host.get());host.get().onSaveInstanceState(panelState);}try(var host=Robolectric.buildActivity(SupportChatActivity.class).create(panelState).start()){assertTrue(tools(host.get()).isOpen());assertFalse(emojis(host.get()).isOpen());}
    }
    @Test public void cameraJpegOrientationIsAppliedBeforeReencodingAndPrivatePathsStayPrivate()throws Exception{
        File file=SupportCapture.create(c);try{writePhoto(file);android.media.ExifInterface exif=new android.media.ExifInterface(file.getPath());exif.setAttribute(android.media.ExifInterface.TAG_ORIENTATION,"6");exif.saveAttributes();assertEquals(6,new android.media.ExifInterface(new ByteArrayInputStream(java.nio.file.Files.readAllBytes(file.toPath()))).getAttributeInt(android.media.ExifInterface.TAG_ORIENTATION,1));SupportMedia.Upload upload=SupportMedia.prepare(c,SupportCapture.uri(c,file.getName()));Bitmap image=BitmapFactory.decodeByteArray(upload.bytes,0,upload.bytes.length);assertNotNull(image);assertEquals(48,image.getWidth());assertEquals(72,image.getHeight());image.recycle();}finally{SupportCapture.discard(c,file.getName());}
        try{SupportCapture.file(c,"../device.enc");fail("invalid path accepted");}catch(IOException expected){}
        android.content.pm.PackageInfo info=c.getPackageManager().getPackageInfo(c.getPackageName(),android.content.pm.PackageManager.GET_PERMISSIONS);List<String> permissions=info.requestedPermissions==null?Collections.emptyList():Arrays.asList(info.requestedPermissions);assertFalse(permissions.contains(android.Manifest.permission.CAMERA));assertFalse(permissions.contains(android.Manifest.permission.RECORD_AUDIO));
    }
    private String device()throws Exception{
        String id="b".repeat(32);
        ReflectionHelpers.setStaticField(AccountClient.class,"cached",AccountClient.state(c).put("account_device_id",id));
        LocalOperationLog.initialize(c);LocalOperationLog.clear();
        return id;
    }
    private android.app.AlertDialog dialog(){
        var popup=org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog();
        assertNotNull(popup);assertTrue(popup.isShowing());return popup;
    }
    @Test public void diagnosticEmptySkipsNormalOperationsOtherDevicesAndAllAutomaticPosts()throws Exception{
        device();LocalOperationLog.record("选择游戏：原始正常日志");
        LocalOperationLog.failure(System.currentTimeMillis(),"a".repeat(32),"GB-"+"5".repeat(24),false,"entry_timeout");
        try(var host=open()){
            var a=host.get();action(a,"support_diagnostic");flush(a);
            assertTrue(posts.isEmpty());
            String body=text(dialog().getWindow().getDecorView());
            assertTrue(body,body.contains("没有可发送的异常"));
            assertFalse(body.contains("原始正常日志"));assertFalse(body.contains("GB-"));
        }finally{LocalOperationLog.clear();}
    }
    @Test public void diagnosticActionRequiresSelectionAndConfirmationAndPreservesTypedMessage()throws Exception{
        String device=device(),code="GB-"+"3".repeat(24);
        LocalOperationLog.record("正常操作不外发");
        LocalOperationLog.failure(System.currentTimeMillis(),device,code,false,"probe_no_reply");
        try(var host=open()){
            var a=host.get();input(a).setText("我的问题描述");action(a,"support_diagnostic");flush(a);
            assertTrue(posts.isEmpty());assertFalse(tools(a).isOpen());
            View row=dialog().getWindow().getDecorView().findViewWithTag("diagnostic_error_0");
            assertNotNull(row);assertTrue(text(row).contains("未收到探测回包"));
            row.performClick();flush(a);assertTrue(posts.isEmpty());
            String body=text(dialog().getWindow().getDecorView());
            assertTrue(body.contains(code));assertFalse(body.contains("正常操作不外发"));
            dialog().getButton(-1).performClick();flush(a);
            assertEquals(1,posts.size());var post=posts.get(0);
            assertEquals(3,post.length());assertEquals(code,post.getString("diagnostic_code"));
            assertEquals(0,post.getInt("event_seq"));assertTrue(post.getString("request_id").length()>=8);
            assertEquals("我的问题描述",input(a).getText().toString());
        }finally{LocalOperationLog.clear();}
    }
    @Test public void sendOnlyTheSelectedEventFromTheSameConnectionInBothThemes()throws Exception{
        String device=device(),code="GB-"+"c".repeat(24);
        long now=System.currentTimeMillis();
        LocalOperationLog.incident(now-8*86400000L,device,code,1,"failback_exit","exit");
        LocalOperationLog.record("正常加速日志");
        LocalOperationLog.failure(now-500000,device,code,false,"probe_no_reply",9);
        LocalOperationLog.incident(now-120000,device,code,12,"game_fault","no_downlink");
        LocalOperationLog.incident(now-10000,device,code,16,"game_report","manual");
        for(String theme:new String[]{"dark","light"}){
            ThemePalette.appearance(c,theme);
            try(var host=open()){
                var a=host.get();posts.clear();action(a,"support_diagnostic");flush(a);
                View list=dialog().getWindow().getDecorView();
                assertNotNull(list.findViewWithTag("diagnostic_error_2"));
                assertNull(list.findViewWithTag("diagnostic_error_3"));
                assertFalse(text(list).contains("正常加速日志"));
                assertFalse(text(list).contains("退出中转"));
                renderView(list,360,600,"diagnostic-list-"+theme);
                list.findViewWithTag("diagnostic_error_1").performClick();flush(a);
                View preview=dialog().getWindow().getDecorView();
                assertTrue(text(preview).contains("游戏回包持续中断"));
                assertTrue(text(preview).contains("#12"));
                assertFalse(text(preview).contains("未收到探测回包"));
                assertTrue(posts.isEmpty());
                renderView(preview,360,440,"diagnostic-confirm-"+theme);
                dialog().getButton(-1).performClick();flush(a);
                assertEquals(1,posts.size());
                JSONObject payload=posts.get(0);
                assertEquals(12,payload.getInt("event_seq"));assertEquals(code,payload.getString("diagnostic_code"));
                assertEquals(3,payload.length());
            }
        }
        LocalOperationLog.clear();
    }
    @Test public void diagnosticPaginationAndAChangedOwnerCannotSendThePreviousSelection()throws Exception{
        String device=device(),code="GB-"+"d".repeat(24);
        for(int i=0;i<14;i++)LocalOperationLog.incident(System.currentTimeMillis(),device,code,30+i,"game_fault","reset_in");
        try(var host=open()){
            var a=host.get();action(a,"support_diagnostic");flush(a);
            View list=dialog().getWindow().getDecorView();
            assertNotNull(list.findViewWithTag("diagnostic_error_11"));assertNull(list.findViewWithTag("diagnostic_error_12"));
            var more=new java.util.ArrayList<View>();list.findViewsWithText(more,"加载更早的异常",View.FIND_VIEWS_WITH_TEXT);
            assertEquals(1,more.size());more.get(0).performClick();flush(a);
            list.findViewWithTag("diagnostic_error_13").performClick();flush(a);
            ReflectionHelpers.setStaticField(AccountClient.class,"cached",AccountClient.state(c).put("account_device_id","0".repeat(32)));
            dialog().getButton(-1).performClick();flush(a);
            assertTrue(posts.isEmpty());
        }finally{LocalOperationLog.clear();}
    }
    private void render(SupportChatActivity a,int width,int height,String name)throws Exception{
        renderView(a.getWindow().getDecorView(),width,height,name);
    }
    private void renderView(View root,int width,int height,String name)throws Exception{root.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(height,View.MeasureSpec.EXACTLY));root.layout(0,0,width,height);NativeRender.prepare(root);String dir=System.getProperty("gb.qa.output");if(dir==null)return;Bitmap image=Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888);NativeRender.draw(root,new Canvas(image));try(FileOutputStream out=new FileOutputStream(new File(dir,name+".png"))){image.compress(Bitmap.CompressFormat.PNG,100,out);}image.recycle();}
    @Test public void previewsKeepTheComposerVisibleInBothThemesAndSmallLargeTextWindows()throws Exception{
        for(String theme:new String[]{"light","dark"}){ThemePalette.appearance(c,theme);AccountCache.write(c,AccountClient.email(c),"support",new JSONObject().put("items",new JSONArray().put(new JSONObject().put("id",1).put("sender","admin").put("body","您好，请发送问题截图或诊断信息，我来帮您核对。").put("created_at",System.currentTimeMillis()/1000d))));
            try(var host=open()){SupportChatActivity a=host.get();render(a,393,852,"composer165-closed-"+theme);more(a);render(a,393,852,"composer165-tools-"+theme);assertTrue(tools(a).getHeight()>100);input(a).setText("你好，我想咨询一下线路问题");face(a);render(a,393,852,"composer165-emoji-"+theme);assertTrue(emojis(a).getHeight()>100);assertFalse(tools(a).isOpen());}
        }
        RuntimeEnvironment.setQualifiers("w320dp-h560dp-mdpi");android.content.res.Configuration config=c.getResources().getConfiguration();config.fontScale=2;c.getResources().updateConfiguration(config,null);
        try(var host=open()){SupportChatActivity a=host.get();input(a).setText("四行草稿\n第二行\n第三行\n第四行");more(a);render(a,320,560,"composer165-tools-large");View bar=a.root.findViewWithTag("support_composer");assertTrue(bar.getHeight()>40);assertTrue(tools(a).getHeight()>40);assertTrue(tools(a).getHeight()<=280);assertFalse(input(a).getText().toString().isEmpty());}
    }
}

