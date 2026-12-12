package cn.xiaoduola.gameboost;

import android.animation.ValueAnimator;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.Bundle;
import android.os.Looper;
import android.view.MotionEvent;
import android.view.View;
import android.widget.EditText;
import android.widget.TextView;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import org.json.JSONObject;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.util.ReflectionHelpers;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35,qualifiers="w393dp-h852dp-mdpi",shadows=SupportEmojiUiTest.Paths.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class SupportEmojiUiTest {
    private Context context;
    private static final List<JSONObject> posts=new CopyOnWriteArrayList<>();
    private static boolean fail;
    @Implements(value=NetworkPaths.class,isInAndroidSdk=false) public static class Paths {
        @Implementation public static HttpURLConnection direct(Context c,URL url){return new HttpURLConnection(url){
            final ByteArrayOutputStream body=new ByteArrayOutputStream();
            @Override public OutputStream getOutputStream(){return body;}
            @Override public int getResponseCode(){if(body.size()>0)try{posts.add(new JSONObject(body.toString(StandardCharsets.UTF_8)));}catch(Exception e){throw new AssertionError(e);}return fail?500:200;}
            @Override public InputStream getInputStream(){return new ByteArrayInputStream((url.getPath().endsWith("/support/clear")?"{\"ok\":true,\"cleared_through\":55}":"{\"id\":91,\"items\":[],\"has_more\":false}").getBytes(StandardCharsets.UTF_8));}
            @Override public InputStream getErrorStream(){return new ByteArrayInputStream("{\"error\":\"模拟发送失败\"}".getBytes(StandardCharsets.UTF_8));}
            @Override public void disconnect(){}@Override public boolean usingProxy(){return false;}@Override public void connect(){}
        };}
    }
    @Before public void setup()throws Exception{
        context=RuntimeEnvironment.getApplication();context.getSharedPreferences("support_emoji",0).edit().clear().commit();context.getSharedPreferences("theme_palette",0).edit().clear().commit();context.getSharedPreferences(AppearanceSettings.STORE,0).edit().clear().commit();
        ThemePalette.select(context,"default",false);ThemePalette.appearance(context,"light");ReflectionHelpers.setStaticField(ValueAnimator.class,"sDurationScale",0f);account("emoji-preview@example.com");AccountCache.delete(context.getNoBackupFilesDir(),"emoji-preview@example.com","support");posts.clear();fail=false;
    }
    private void account(String email)throws Exception{ReflectionHelpers.setStaticField(AccountClient.class,"cached",new JSONObject().put("account",new JSONObject().put("email",email).put("access_token","fixture-access")));}
    @After public void restore(){ReflectionHelpers.setStaticField(ValueAnimator.class,"sDurationScale",1f);ReflectionHelpers.setStaticField(AccountClient.class,"cached",new JSONObject());}
    private EditText input(SupportChatActivity a){return a.root.findViewWithTag("support_input");}
    private SupportEmojiPanel panel(SupportChatActivity a){return a.root.findViewWithTag("support_emoji_panel");}
    private void open(SupportChatActivity a){a.root.findViewWithTag("support_emoji_toggle").performClick();}
    private void pick(SupportChatActivity a,String emoji){View cell=a.root.findViewWithTag("support_emoji_all_"+emoji);assertNotNull(cell);cell.performClick();}
    private void layout(View root,int w,int h){root.measure(View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(h,View.MeasureSpec.EXACTLY));root.layout(0,0,w,h);NativeRender.prepare(root);}
    private void flush(SupportChatActivity a)throws Exception{org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();a.worker.submit(()->{}).get(5,TimeUnit.SECONDS);Shadows.shadowOf(Looper.getMainLooper()).idle();}
    private java.util.TreeMap<Long,JSONObject> clearFixture(SupportChatActivity a)throws Exception{
        a.visible=true;java.util.TreeMap<Long,JSONObject> rows=ReflectionHelpers.getField(a,"messages");
        rows.put(44L,new JSONObject().put("sender","admin").put("body","旧客服消息"));rows.put(55L,new JSONObject().put("sender","customer").put("body","旧玩家消息"));
        return rows;
    }
    private android.app.AlertDialog confirmClear(SupportChatActivity a)throws Exception{
        java.lang.reflect.Method method=SupportChatActivity.class.getDeclaredMethod("confirmClear");method.setAccessible(true);method.invoke(a);return ReflectionHelpers.getField(a,"clearDialog");
    }
    @Test public void clearUsesConfirmedBoundaryPreservesNewerMessageAndDraft()throws Exception{
        try(var host=Robolectric.buildActivity(SupportChatActivity.class).create().start()){
            SupportChatActivity a=host.get();var rows=clearFixture(a);input(a).setText("未发送的草稿");var dialog=confirmClear(a);
            rows.put(56L,new JSONObject().put("sender","admin").put("body","确认期间的新消息"));dialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE).performClick();
            for(int i=0;i<3;i++)flush(a);
            assertEquals(55,posts.get(0).getLong("through_id"));assertFalse(rows.containsKey(44L));assertFalse(rows.containsKey(55L));assertTrue(rows.containsKey(56L));assertEquals("未发送的草稿",input(a).getText().toString());
        }
    }
    @Test public void cancellingOrChangingAccountCannotClearOtherAccount()throws Exception{
        try(var host=Robolectric.buildActivity(SupportChatActivity.class).create().start()){
            SupportChatActivity a=host.get();var rows=clearFixture(a);var dialog=confirmClear(a);dialog.getButton(android.app.AlertDialog.BUTTON_NEGATIVE).performClick();assertEquals(2,rows.size());assertTrue(posts.isEmpty());
            dialog=confirmClear(a);account("other-clear@example.com");dialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE).performClick();flush(a);assertEquals(2,rows.size());assertTrue(posts.isEmpty());
        }
    }
    @Test public void failedClearKeepsHistoryUntilServerConfirmsBoundary()throws Exception{
        try(var host=Robolectric.buildActivity(SupportChatActivity.class).create().start()){
            SupportChatActivity a=host.get();var rows=clearFixture(a);fail=true;confirmClear(a).getButton(android.app.AlertDialog.BUTTON_POSITIVE).performClick();flush(a);assertEquals(2,rows.size());assertEquals(0L,(long)ReflectionHelpers.getField(a,"clearedThrough"));assertFalse(a.busy);
        }
    }
    @Test public void toggleInsertSelectionAndBackDoNotSendOrDiscardDraft(){
        try(var host=Robolectric.buildActivity(SupportChatActivity.class).create().start()){
            SupportChatActivity a=host.get();input(a).setText("你好世界");input(a).setSelection(2,4);open(a);assertTrue(panel(a).isOpen());assertFalse(input(a).getShowSoftInputOnFocus());pick(a,"😊");assertEquals("你好😊",input(a).getText().toString());assertEquals(4,input(a).getSelectionStart());assertTrue(posts.isEmpty());
            a.onBackPressed();assertFalse(panel(a).isOpen());assertFalse(a.isFinishing());assertTrue(input(a).getShowSoftInputOnFocus());assertEquals("你好😊",input(a).getText().toString());
            open(a);input(a).performClick();assertFalse(panel(a).isOpen());assertTrue(input(a).getShowSoftInputOnFocus());assertTrue(posts.isEmpty());
        }
    }
    @Test public void deleteTreatsEmojiSequencesAsWholeCharacters(){
        EditText field=new EditText(context);
        for(String emoji:new String[]{"😊","❤️","👍🏽","👨‍👩‍👧‍👦","🇨🇳","✌️"}){field.setText("前"+emoji);field.setSelection(field.length());SupportEmojiPanel.deletePrevious(field);assertEquals(emoji,"前",field.getText().toString());}
        field.setText("a😊b");field.setSelection(1,3);SupportEmojiPanel.deletePrevious(field);assertEquals("ab",field.getText().toString());field.setText("");SupportEmojiPanel.deletePrevious(field);assertEquals("",field.getText().toString());
    }
    @Test public void recentEmojiPersistAndStayIsolatedBetweenAccounts()throws Exception{
        try(var host=Robolectric.buildActivity(SupportChatActivity.class).create().start()){open(host.get());pick(host.get(),"😊");pick(host.get(),"👍");pick(host.get(),"😊");}
        try(var host=Robolectric.buildActivity(SupportChatActivity.class).create().start()){View row=panel(host.get()).findViewWithTag("support_emoji_recent");assertNotNull(row.findViewWithTag("support_emoji_recent_😊"));assertNotNull(row.findViewWithTag("support_emoji_recent_👍"));}
        account("other-emoji@example.com");try(var host=Robolectric.buildActivity(SupportChatActivity.class).create().start()){assertNull(panel(host.get()).findViewWithTag("support_emoji_recent_😊"));}
    }
    @Test public void emojiTextUsesExistingSendApiAndFailureKeepsDraftAndRetryId()throws Exception{
        try(var host=Robolectric.buildActivity(SupportChatActivity.class).create().start()){
            SupportChatActivity a=host.get();input(a).setText("收到，谢谢");input(a).setSelection(input(a).length());open(a);pick(a,"😊");pick(a,"❤️");assertTrue(posts.isEmpty());fail=true;a.root.findViewWithTag("support_send").performClick();flush(a);assertEquals("收到，谢谢😊❤️",posts.get(0).getString("body"));assertEquals("收到，谢谢😊❤️",input(a).getText().toString());
            String retry=posts.get(0).getString("request_id");fail=false;a.root.findViewWithTag("support_send").performClick();flush(a);assertEquals(retry,posts.get(1).getString("request_id"));assertEquals("",input(a).getText().toString());assertTrue(panel(a).isOpen());assertFalse(a.busy);
        }
    }
    @Test public void inputLimitRejectsAnEntireEmojiAndOldAccountCannotInsert()throws Exception{
        try(var host=Robolectric.buildActivity(SupportChatActivity.class).create().start()){
            SupportChatActivity a=host.get();input(a).setText("a".repeat(999));input(a).setSelection(999);open(a);pick(a,"😊");assertEquals(999,input(a).length());assertNull(panel(a).findViewWithTag("support_emoji_recent_😊"));account("changed@example.com");pick(a,"👍");assertTrue(a.isFinishing());assertTrue(posts.isEmpty());
        }
    }
    @Test public void savedDraftAndPanelRestoreOnlyForTheirAccount()throws Exception{
        Bundle state=new Bundle();try(var host=Robolectric.buildActivity(SupportChatActivity.class).create().start()){input(host.get()).setText("你好😊");open(host.get());host.saveInstanceState(state);}
        try(var host=Robolectric.buildActivity(SupportChatActivity.class).create(state).start()){assertTrue(panel(host.get()).isOpen());assertEquals("你好😊",input(host.get()).getText().toString());}
        account("different@example.com");try(var host=Robolectric.buildActivity(SupportChatActivity.class).create(state).start()){assertFalse(panel(host.get()).isOpen());assertEquals("",input(host.get()).getText().toString());}
    }
    @Test public void panelMotionCanReverseAndStopsWhenHostIsDestroyed(){
        ReflectionHelpers.setStaticField(ValueAnimator.class,"sDurationScale",1f);org.robolectric.shadows.ShadowChoreographer.setPaused(true);org.robolectric.shadows.ShadowChoreographer.setFrameDelay(java.time.Duration.ofMillis(16));
        try(var host=Robolectric.buildActivity(SupportChatActivity.class).create().start().visible()){
            SupportChatActivity a=host.get();View decor=a.getWindow().getDecorView();layout(decor,393,852);open(a);
            for(int i=0;i<6;i++){Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(16));layout(decor,393,852);}assertTrue(panel(a).getHeight()>0);assertTrue(panel(a).getHeight()<300);
            open(a);for(int i=0;i<20;i++){Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(16));layout(decor,393,852);}assertFalse(panel(a).isOpen());assertEquals(View.GONE,panel(a).getVisibility());assertFalse(a.isFinishing());
            open(a);ValueAnimator motion=ReflectionHelpers.getField(panel(a),"motion");assertNotNull(motion);host.destroy();assertFalse(motion.isRunning());
        }
    }
    @Test public void compactPickerKeepsTapTargetsStableWhileRecordingRecents(){
        RuntimeEnvironment.setQualifiers("w720dp-h360dp-mdpi");
        try(var host=Robolectric.buildActivity(SupportChatActivity.class).create().start().visible()){
            SupportChatActivity a=host.get();open(a);layout(a.getWindow().getDecorView(),720,360);View cell=a.root.findViewWithTag("support_emoji_all_😂");cell.performClick();assertSame(cell,a.root.findViewWithTag("support_emoji_all_😂"));cell.performClick();assertEquals("😂😂",input(a).getText().toString());assertTrue(posts.isEmpty());
        }
    }
    @Test public void panelRendersInBothThemesNarrowLargeTextAndLandscape()throws Exception{
        for(String mode:new String[]{"light","dark"})for(int[] size:new int[][]{{393,852},{320,560},{720,360}}){
            RuntimeEnvironment.setQualifiers("w"+size[0]+"dp-h"+size[1]+"dp-mdpi");Configuration config=context.getResources().getConfiguration();config.fontScale=size[0]==320?2:1;context.getResources().updateConfiguration(config,null);ThemePalette.appearance(context,mode);
            try(var host=Robolectric.buildActivity(SupportChatActivity.class).create().start().visible()){
                SupportChatActivity a=host.get();java.util.TreeMap<Long,JSONObject> history=ReflectionHelpers.getField(a,"messages");history.put(1L,new JSONObject().put("sender","staff").put("body","您好，请问您遇到什么问题？"));history.put(2L,new JSONObject().put("sender","customer").put("body","游戏已经可以正常连接了"));history.put(3L,new JSONObject().put("sender","staff").put("body","好的，祝您游戏愉快 😊"));ReflectionHelpers.callInstanceMethod(a,"draw",ReflectionHelpers.ClassParameter.from(boolean.class,false));input(a).setText("收到，谢谢");input(a).setSelection(input(a).length());open(a);pick(a,"😊");pick(a,"👍");layout(a.getWindow().getDecorView(),size[0],size[1]);assertTrue("panel height "+panel(a).getHeight()+" width "+size[0],panel(a).getHeight()>60);assertTrue("panel max "+panel(a).getHeight(),panel(a).getHeight()<=size[1]/2);assertTrue("send height "+a.root.findViewWithTag("support_send").getHeight(),a.root.findViewWithTag("support_send").getHeight()>=42);assertTrue(panel(a).getClipChildren());assertTrue(((android.view.ViewGroup)panel(a).findViewWithTag("support_emoji_scroll")).getClipChildren());android.graphics.Rect cellBounds=new android.graphics.Rect();assertTrue("emoji visible at width "+size[0],a.root.findViewWithTag("support_emoji_all_😊").getGlobalVisibleRect(cellBounds));assertTrue("emoji visible height "+cellBounds.height()+" width "+size[0],cellBounds.height()>=40);
                String out=System.getProperty("gb.qa.output");if(out!=null){Bitmap image=Bitmap.createBitmap(size[0],size[1],Bitmap.Config.ARGB_8888);NativeRender.draw(a.getWindow().getDecorView(),new Canvas(image));try(var stream=new FileOutputStream(new File(out,"support-emoji-"+mode+"-"+size[0]+".png"))){image.compress(Bitmap.CompressFormat.PNG,100,stream);}image.recycle();}
            }
        }
    }
}

