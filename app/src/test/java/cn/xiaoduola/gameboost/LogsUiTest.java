package cn.xiaoduola.gameboost;

import android.app.AlertDialog;
import android.content.*;
import android.content.res.Configuration;
import android.graphics.*;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.util.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35,qualifiers="w393dp-h852dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class LogsUiTest {
    private final MembershipVisualTest fixture=new MembershipVisualTest();private Context context;
    @Before public void reset()throws Exception{fixture.reset();LocalOperationLog.clear();context=RuntimeEnvironment.getApplication();}
    @After public void restore(){LocalOperationLog.clear();fixture.restore();}
    private void examples(){for(String operation:new String[]{"打开个人测试客户端；连接状态由后台服务提供","选择游戏：部落冲突 / 国际服","启动部落冲突国际服连接","停止游戏连接"})LocalOperationLog.record(operation);}
    private void render(View root,int width,int height,String name)throws Exception{root.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(height,View.MeasureSpec.EXACTLY));root.layout(0,0,width,height);NativeRender.prepare(root);String dir=System.getProperty("gb.qa.output");if(dir==null)return;Bitmap b=Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888);NativeRender.draw(root,new Canvas(b));try(FileOutputStream out=new FileOutputStream(new File(dir,name+".png"))){b.compress(Bitmap.CompressFormat.PNG,100,out);}b.recycle();}
    private Rect at(View v){Rect r=new Rect(0,0,v.getWidth(),v.getHeight());View item=v;while(item.getParent() instanceof View parent){r.offset(item.getLeft()-parent.getScrollX(),item.getTop()-parent.getScrollY());item=parent;}return r;}
    private String text(View v){String s=v instanceof TextView t?t.getText().toString():"";if(v instanceof ViewGroup g)for(int i=0;i<g.getChildCount();i++)s+="\n"+text(g.getChildAt(i));return s;}
    private View described(View root,String description){if(description.contentEquals(root.getContentDescription()==null?"":root.getContentDescription()))return root;if(root instanceof ViewGroup group)for(int i=0;i<group.getChildCount();i++){View found=described(group.getChildAt(i),description);if(found!=null)return found;}return null;}
    @Test public void historyIsBoundedNewestFirstAndNotifiesOnlyRegisteredListeners(){
        int[] updates={0};Runnable listener=()->updates[0]++;LocalOperationLog.listen(listener);LocalOperationLog.listen(listener);try{for(int i=0;i<600;i++)LocalOperationLog.record("操作 "+i);assertEquals(600,updates[0]);List<LocalOperationLog.Entry> rows=LocalOperationLog.snapshot();assertEquals(500,rows.size());assertEquals("操作 599",rows.get(0).message);assertEquals("操作 100",rows.get(499).message);rows.clear();assertEquals(500,LocalOperationLog.snapshot().size());LocalOperationLog.clear();assertEquals(601,updates[0]);assertTrue(LocalOperationLog.snapshot().isEmpty());}finally{LocalOperationLog.remove(listener);}LocalOperationLog.record("已移除监听");assertEquals(601,updates[0]);
    }
    @Test public void bothAppearancesHavePinnedSearchNativeCardsAndNonDestructiveFiltering()throws Exception{
        examples();for(String mode:new String[]{"light","dark"}){ThemePalette.appearance(context,mode);try(var host=Robolectric.buildActivity(LogsActivity.class).create().start()){
            LogsActivity a=host.get();View root=a.getWindow().getDecorView();render(root,393,852,"logs-"+mode);View bar=root.findViewWithTag("logs_search_bar"),toolbar=root.findViewWithTag("pinned_toolbar"),clear=root.findViewWithTag("logs_clear");assertTrue(at(bar).bottom<=852-10);assertTrue(at(root.findViewWithTag("logs_rows")).top>=at(toolbar).bottom);assertNull(root.findViewWithTag("bottom_nav"));assertTrue(at(clear).top>at(toolbar).bottom);assertEquals(at(bar).right,at(clear).right);assertTrue(at(clear).bottom<at(bar).top);assertTrue(at((View)a.content.getParent()).bottom>=at(bar).bottom);
            EditText search=root.findViewWithTag("logs_search");assertFalse(search.isSaveEnabled());search.setText("部落冲突");assertFalse(text(root.findViewWithTag("logs_rows")).contains("停止游戏连接"));assertEquals(4,LocalOperationLog.snapshot().size());Bundle state=new Bundle();a.onSaveInstanceState(state);assertEquals("部落冲突",state.getString("log_query"));assertFalse(state.containsKey("logs"));
            try(var rotated=Robolectric.buildActivity(LogsActivity.class).create(state).start()){assertEquals("部落冲突",((EditText)rotated.get().getWindow().getDecorView().findViewWithTag("logs_search")).getText().toString());}
            search.setText("没有这个关键词");assertNotNull(root.findViewWithTag("logs_empty"));assertTrue(root.findViewWithTag("logs_clear").isEnabled());search.setText("");assertNull(root.findViewWithTag("logs_empty"));
        }}
    }
    @Test public void clearNeedsConfirmationAndOldSavedActivityLogsCannotResurrect()throws Exception{
        examples();try(var host=Robolectric.buildActivity(LogsActivity.class).create().start().resume()){
            View root=host.get().getWindow().getDecorView();root.findViewWithTag("logs_clear").performClick();AlertDialog confirmation=org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog();assertTrue(confirmation.isShowing());confirmation.getButton(DialogInterface.BUTTON_NEGATIVE).performClick();shadowOf(Looper.getMainLooper()).idle();assertEquals(4,LocalOperationLog.snapshot().size());
            root.findViewWithTag("logs_clear").performClick();confirmation=org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog();confirmation.getButton(DialogInterface.BUTTON_POSITIVE).performClick();shadowOf(Looper.getMainLooper()).idle();assertTrue(LocalOperationLog.snapshot().isEmpty());assertNotNull(root.findViewWithTag("logs_empty"));assertFalse(root.findViewWithTag("logs_clear").isEnabled());
            LocalOperationLog.record("选择游戏：皇室战争 / 国际服");assertNull(root.findViewWithTag("logs_empty"));assertTrue(text(root).contains("皇室战争"));
        }
        LocalOperationLog.clear();Bundle legacy=new Bundle();legacy.putString("uiRevision","games-v1");legacy.putStringArrayList("logs",new ArrayList<>(Arrays.asList("OLD_LOG_MUST_STAY_CLEARED")));try(var main=Robolectric.buildActivity(MainActivity.class).create(legacy).start()){assertEquals(1,LocalOperationLog.snapshot().size());assertFalse(LocalOperationLog.snapshot().get(0).message.contains("OLD_LOG"));Bundle saved=new Bundle();main.get().onSaveInstanceState(saved);assertFalse(saved.containsKey("logs"));}
    }
    @Test public void settingsAndLegacyLinksOpenPrivateActivityWithoutLogDialog()throws Exception{
        assertFalse(context.getPackageManager().getActivityInfo(new ComponentName(context,LogsActivity.class),0).exported);
        try(var host=Robolectric.buildActivity(AccountActivity.class,new Intent(context,AccountActivity.class).putExtra("page","settings")).create().start()){
            View row=described(host.get().getWindow().getDecorView(),"日志与诊断");assertNotNull(row);row.performClick();Intent intent=shadowOf(host.get()).getNextStartedActivity();assertEquals(LogsActivity.class.getName(),intent.getComponent().getClassName());
        }
        try(var main=Robolectric.buildActivity(MainActivity.class,new Intent(context,MainActivity.class).putExtra("page","logs")).create().start()){assertEquals(LogsActivity.class.getName(),shadowOf(main.get()).getNextStartedActivity().getComponent().getClassName());}
    }
    @Test public void narrowLargeTextAndReducedWindowKeepSearchAboveContentAndAllowLastCardToScroll()throws Exception{
        RuntimeEnvironment.setQualifiers("w320dp-h852dp-mdpi");Configuration config=context.getResources().getConfiguration();config.fontScale=2;context.getResources().updateConfiguration(config,null);examples();
        for(String mode:new String[]{"light","dark"}){ThemePalette.appearance(context,mode);try(var host=Robolectric.buildActivity(LogsActivity.class).create().start()){
            LogsActivity a=host.get();View root=a.getWindow().getDecorView();render(root,320,560,"logs-"+mode+"-large-reduced-window");Rect search=at(root.findViewWithTag("logs_search_bar")),clear=at(root.findViewWithTag("logs_clear"));assertTrue(search.bottom<=560-10);assertTrue(clear.right<=320);assertTrue(clear.bottom<search.top);ScrollView scroll=(ScrollView)a.content.getParent();scroll.scrollTo(0,scroll.getChildAt(0).getHeight());render(root,320,560,"logs-"+mode+"-large-bottom");LocalOperationLog.Entry last=LocalOperationLog.snapshot().get(3);View lastCard=root.findViewWithTag("log_card_"+last.id);assertTrue(at(lastCard).bottom<clear.top);assertEquals(search,at(root.findViewWithTag("logs_search_bar")));assertEquals(clear,at(root.findViewWithTag("logs_clear")));
        }}
    }
}
