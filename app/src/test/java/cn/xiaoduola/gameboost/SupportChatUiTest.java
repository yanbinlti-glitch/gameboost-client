package cn.xiaoduola.gameboost;

import android.animation.ValueAnimator;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Rect;
import android.view.View;
import android.widget.EditText;
import android.widget.TextView;
import java.io.File;
import java.io.FileOutputStream;
import java.lang.reflect.Method;
import java.util.TreeMap;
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
public class SupportChatUiTest {
    private Context context;
    @Before public void reset()throws Exception{
        context=RuntimeEnvironment.getApplication();context.getSharedPreferences("theme_palette",0).edit().clear().commit();AccountCache.delete(context.getNoBackupFilesDir(),"chat-preview@example.com","support");
        ReflectionHelpers.setStaticField(AccountClient.class,"cached",new JSONObject().put("account",new JSONObject().put("email","chat-preview@example.com")));
        ReflectionHelpers.setStaticField(ValueAnimator.class,"sDurationScale",0f);ThemePalette.appearance(context,"light");
    }
    @After public void restore(){ReflectionHelpers.setStaticField(AccountClient.class,"cached",new JSONObject());ReflectionHelpers.setStaticField(ValueAnimator.class,"sDurationScale",1f);}
    private void size(int width,float scale){RuntimeEnvironment.setQualifiers("w"+width+"dp-h852dp-mdpi");Configuration c=context.getResources().getConfiguration();c.fontScale=scale;context.getResources().updateConfiguration(c,null);}
    private void draw(SupportChatActivity activity)throws Exception{Method draw=SupportChatActivity.class.getDeclaredMethod("draw",boolean.class);draw.setAccessible(true);draw.invoke(activity,false);}
    private void fixtures(SupportChatActivity activity,String diagnostic)throws Exception{
        double now=System.currentTimeMillis()/1000.0;
        TreeMap<Long,JSONObject> rows=ReflectionHelpers.getField(activity,"messages");rows.put(1L,new JSONObject().put("created_at",now-600).put("sender","staff").put("body","您好，请问您遇到什么问题？"));rows.put(2L,new JSONObject().put("created_at",now-580).put("sender","customer").put("body","印尼中转怎么看状态？"));rows.put(3L,new JSONObject().put("created_at",now).put("sender","staff").put("body",diagnostic));draw(activity);
    }
    @Test public void timeBarsUseBeijingCalendarAndFiveMinuteGaps()throws Exception{
        long now=java.time.Instant.parse("2026-12-04T06:30:00Z").toEpochMilli();
        assertEquals("14:30",SupportChatActivity.timeLabel(now/1000.0,now));
        assertEquals("昨天 14:30",SupportChatActivity.timeLabel(now/1000.0-86400,now));
        assertEquals("12-02 14:30",SupportChatActivity.timeLabel(now/1000.0-172800,now));
        assertEquals("2025-12-04 14:30",SupportChatActivity.timeLabel(java.time.Instant.parse("2025-12-04T06:30:00Z").toEpochMilli()/1000.0,now));
        assertFalse(SupportChatActivity.needsTime(now/1000.0,now/1000.0+299));assertTrue(SupportChatActivity.needsTime(now/1000.0,now/1000.0+300));
        double midnight=java.time.Instant.parse("2026-12-03T16:00:00Z").toEpochMilli()/1000.0;assertTrue(SupportChatActivity.needsTime(midnight-1,midnight));
        try(var host=Robolectric.buildActivity(SupportChatActivity.class).create().start()){
            SupportChatActivity a=host.get();fixtures(a,"诊断信息：等待检测");View root=a.getWindow().getDecorView();render(root,393,852,"support-timeline");
            assertNotNull(root.findViewWithTag("support_time_1"));assertNull(root.findViewWithTag("support_time_2"));assertNotNull(root.findViewWithTag("support_time_3"));
        }
    }
    private void render(View root,int w,int h,String name)throws Exception{
        root.measure(View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(h,View.MeasureSpec.EXACTLY));root.layout(0,0,w,h);NativeRender.prepare(root);
        String output=System.getProperty("gb.qa.output");if(output==null)return;Bitmap b=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);NativeRender.draw(root,new Canvas(b));try(FileOutputStream out=new FileOutputStream(new File(output,name+".png"))){b.compress(Bitmap.CompressFormat.PNG,100,out);}b.recycle();
    }
    private Rect at(View v){Rect box=new Rect(0,0,v.getWidth(),v.getHeight());View current=v;while(current.getParent() instanceof View parent){box.offset(current.getLeft()-parent.getScrollX(),current.getTop()-parent.getScrollY());current=parent;}return box;}
    @Test public void bothAppearancesUseIncomingAvatarsRightAlignedRepliesAndIndependentEmoji()throws Exception{
        for(String mode:new String[]{"light","dark"}){ThemePalette.appearance(context,mode);try(var host=Robolectric.buildActivity(SupportChatActivity.class).create().start()){
            SupportChatActivity a=host.get();String diagnostic="诊断信息：\n线路：印度尼西亚（示例）\n状态：等待检测";fixtures(a,diagnostic);View root=a.getWindow().getDecorView();render(root,393,852,"support-"+mode);
            View incoming=root.findViewWithTag("support_bubble_1"),avatar=root.findViewWithTag("support_avatar_1"),outgoing=root.findViewWithTag("support_bubble_2"),row=root.findViewWithTag("support_message_2");
            assertTrue(at(incoming).left>at(avatar).right);assertEquals(row.getWidth(),outgoing.getRight());assertNull(root.findViewWithTag("support_avatar_2"));
            assertEquals(diagnostic,((TextView)root.findViewWithTag("support_bubble_3")).getText().toString());
            assertNotNull(root.findViewWithTag("support_diagnostic"));assertTrue(at(root.findViewWithTag("support_input")).right<=at(root.findViewWithTag("support_emoji_toggle")).left);
            assertEquals(View.GONE,root.findViewWithTag("support_send").getVisibility());
        }}
    }
    @Test public void narrowLargeTextAndReducedWindowKeepComposerAndLongMessagesVisible()throws Exception{
        size(320,2);for(String mode:new String[]{"light","dark"}){ThemePalette.appearance(context,mode);try(var host=Robolectric.buildActivity(SupportChatActivity.class).create().start()){
            SupportChatActivity a=host.get();fixtures(a,"诊断信息：\n"+"此为较长线路描述，用于核对多行换行和完整可读性。".repeat(3));View root=a.getWindow().getDecorView();
            EditText input=root.findViewWithTag("support_input");input.setText("多行草稿\n第二行\n第三行\n第四行");render(root,320,560,"support-"+mode+"-narrow-reduced-window");
            Rect plus=at(root.findViewWithTag("support_more")),field=at(input),send=at(root.findViewWithTag("support_send"));assertTrue(field.right<=plus.left);assertTrue(field.right<send.left);assertTrue(field.width()>60);assertTrue(send.right<=320);assertTrue(send.bottom<=560);assertFalse(input.isSaveEnabled());assertEquals(4,input.getMaxLines());
            TextView bubble=root.findViewWithTag("support_bubble_3");assertTrue(bubble.getLineCount()>3);assertTrue(at(bubble).right<=320-18);
        }}
    }
    @Test public void actualDiagnosticBodyIsPreservedAndEmojiPanelCanBeDismissedWithoutSending()throws Exception{
        try(var host=Robolectric.buildActivity(SupportChatActivity.class).create().start()){
            SupportChatActivity a=host.get();String body=MessageHub.diagnostic(a);TreeMap<Long,JSONObject> rows=ReflectionHelpers.getField(a,"messages");rows.put(8L,new JSONObject().put("sender","customer").put("body",body));draw(a);View root=a.getWindow().getDecorView();render(root,393,852,"support-diagnostic-details");assertEquals(body,((TextView)root.findViewWithTag("support_bubble_8")).getText().toString());
            root.findViewWithTag("support_emoji_toggle").performClick();SupportEmojiPanel panel=root.findViewWithTag("support_emoji_panel");assertTrue(panel.isOpen());a.onBackPressed();assertFalse(panel.isOpen());assertFalse(a.isFinishing());assertFalse(a.busy);assertNull(ReflectionHelpers.getField(a,"retryId"));
        }
    }
}
