package cn.xiaoduola.gameboost;

import android.content.*;
import android.content.res.Configuration;
import android.graphics.*;
import android.os.Looper;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.lang.reflect.Method;
import java.time.*;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.util.ReflectionHelpers;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35,qualifiers="w393dp-h852dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class OrdersVisualTest {
    private final MembershipVisualTest fixture=new MembershipVisualTest();private Context context;
    @Before public void reset()throws Exception{fixture.reset();context=RuntimeEnvironment.getApplication();context.getSharedPreferences("order_visibility",0).edit().clear().commit();}
    @After public void restore(){fixture.restore();}
    private JSONObject order(String id,String status,int issued,int days,int amount)throws Exception{return new JSONObject().put("id",id).put("tier",2).put("seconds",days*86400L).put("amount",amount).put("status",status).put("issued",issued).put("channel","alipay").put("created_at",LocalDateTime.of(2026,11,26,14,20).toEpochSecond(ZoneOffset.ofHours(8)));}
    private JSONArray examples()throws Exception{return new JSONArray().put(order("DEMO-001","paid",1,90,1800)).put(order("DEMO-002","ready",0,30,660));}
    private org.robolectric.android.controller.ActivityController<AccountActivity> open(){return Robolectric.buildActivity(AccountActivity.class,new Intent(context,AccountActivity.class).putExtra("page","orders")).create().start();}
    private void populate(AccountActivity a,JSONArray orders)throws Exception{Method m=AccountActivity.class.getDeclaredMethod("renderOrders",LinearLayout.class,String.class,JSONArray.class);m.setAccessible(true);m.invoke(a,ReflectionHelpers.getField(a,"currentList"),ReflectionHelpers.getField(a,"listOwner"),orders);}
    private Rect at(View v){Rect r=new Rect(0,0,v.getWidth(),v.getHeight());View current=v;while(current.getParent() instanceof View parent){r.offset(current.getLeft()-parent.getScrollX(),current.getTop()-parent.getScrollY());current=parent;}return r;}
    private void render(View root,int width,int height,String name)throws Exception{root.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(height,View.MeasureSpec.EXACTLY));root.layout(0,0,width,height);NativeRender.prepare(root);String dir=System.getProperty("gb.qa.output");if(dir==null)return;Bitmap b=Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888);NativeRender.draw(root,new Canvas(b));try(FileOutputStream out=new FileOutputStream(new File(dir,name+".png"))){b.compress(Bitmap.CompressFormat.PNG,100,out);}b.recycle();}
    private String text(View root){String s=root instanceof TextView t?t.getText().toString():"";if(root instanceof ViewGroup g)for(int i=0;i<g.getChildCount();i++)s+="\n"+text(g.getChildAt(i));return s;}
    @Test public void activationAndHistoricalOrdersUseExistingCardsWithReadOnlyDetails()throws Exception{
        for(String mode:new String[]{"light","dark"}){ThemePalette.appearance(context,mode);try(var host=open()){
            AccountActivity a=host.get();JSONObject code=order("CARD-001","redeemed",1,7,0).put("type","activation").put("channel","activation");populate(a,new JSONArray().put(code).put(order("OLD-001","paid",1,90,1800)));
            View root=a.getWindow().getDecorView();render(root,393,852,"orders-card-"+mode);
            assertEquals("兑换成功",((TextView)root.findViewWithTag("order_status_CARD-001")).getText().toString());assertEquals("卡密兑换",((TextView)root.findViewWithTag("order_amount_CARD-001")).getText().toString());assertEquals("· 7天",((TextView)root.findViewWithTag("order_duration_CARD-001")).getText().toString());
            root.findViewWithTag("order_card_CARD-001").performClick();android.app.AlertDialog dialog=org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog();assertTrue(text(dialog.getWindow().getDecorView()).contains("CARD-001"));assertFalse(text(dialog.getWindow().getDecorView()).contains("实付"));assertFalse(text(dialog.getWindow().getDecorView()).contains("申请退款"));assertFalse(text(dialog.getWindow().getDecorView()).contains("查询支付结果"));dialog.dismiss();
        }}
    }
    @Test public void unknownRefundAndMissingDataNeverAppearAsActivatedAndCloseStillRequiresConfirmation()throws Exception{
        try(var host=open()){
            AccountActivity a=host.get();JSONArray rows=new JSONArray().put(order("opening","paid",0,30,660)).put(order("verify","unknown",0,30,660)).put(order("refund","paid",1,90,1800).put("refund_status","requested")).put(order("missing","closed",0,0,660).put("created_at",0).put("channel",""));populate(a,rows);View root=a.getWindow().getDecorView();render(root,393,852,"orders-states");
            assertEquals("开通中",((TextView)root.findViewWithTag("order_status_opening")).getText().toString());assertEquals("待核实",((TextView)root.findViewWithTag("order_status_verify")).getText().toString());assertEquals("退款待审核",((TextView)root.findViewWithTag("order_status_refund")).getText().toString());assertEquals("· 时长待同步",((TextView)root.findViewWithTag("order_duration_missing")).getText().toString());assertEquals("时间待同步 · 支付方式待同步",((TextView)root.findViewWithTag("order_metadata_missing")).getText().toString());
            assertNull(root.findViewWithTag("order_close_verify"));assertNull(root.findViewWithTag("order_pay_verify"));
            JSONObject other=new JSONObject().put("account",new JSONObject().put("email","other-fixture@example.com"));ReflectionHelpers.setStaticField(AccountClient.class,"cached",other);root.findViewWithTag("order_card_opening").performClick();assertFalse(a.busy);
        }
    }
    @Test public void narrowLargeTextKeepsTitleBadgeAndActionsSeparateAndEmptyOrdersRemainEmpty()throws Exception{
        RuntimeEnvironment.setQualifiers("w320dp-h852dp-mdpi");Configuration config=context.getResources().getConfiguration();config.fontScale=2;context.getResources().updateConfiguration(config,null);
        for(String mode:new String[]{"light","dark"}){ThemePalette.appearance(context,mode);try(var host=open()){
            AccountActivity a=host.get();populate(a,examples());View root=a.getWindow().getDecorView();render(root,320,852,"orders-"+mode+"-large");assertTrue(at(root.findViewWithTag("order_title_DEMO-001")).bottom<=at(root.findViewWithTag("order_status_DEMO-001")).top);assertNull(root.findViewWithTag("order_close_DEMO-002"));assertNull(root.findViewWithTag("order_pay_DEMO-002"));
            populate(a,new JSONArray());render(root,320,852,"orders-"+mode+"-empty");assertTrue(text(root).contains("暂无订单"));assertNull(root.findViewWithTag("order_card_DEMO-001"));
        }}
    }
    private android.app.AlertDialog deleteDialog(AccountActivity a,String id){assertTrue(a.getWindow().getDecorView().findViewWithTag("order_card_"+id).performLongClick());return org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog();}
    private void awaitDelete(AccountActivity a)throws Exception{long until=System.nanoTime()+java.util.concurrent.TimeUnit.SECONDS.toNanos(3);while(System.nanoTime()<until){Shadows.shadowOf(Looper.getMainLooper()).idle();if(!a.busy)return;Thread.sleep(5);}fail("local deletion did not finish");}
    @Test public void longPressRequiresConfirmationAndCancelKeepsTheOrder()throws Exception{
        try(var host=open()){
            AccountActivity a=host.get();JSONArray rows=examples();populate(a,rows);android.app.AlertDialog dialog=deleteDialog(a,"DEMO-001");assertTrue(text(dialog.getWindow().getDecorView()).contains("删除订单？"));assertTrue(text(dialog.getWindow().getDecorView()).contains("本机当前账号"));assertTrue(text(dialog.getWindow().getDecorView()).contains("会员权益与后台记录保留"));
            View popup=dialog.getWindow().getDecorView();int width=dialog.getWindow().getAttributes().width;popup.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(650,View.MeasureSpec.AT_MOST));popup.layout(0,0,width,popup.getMeasuredHeight());render(popup,width,popup.getMeasuredHeight(),"orders155-delete-confirm");
            dialog.getButton(android.app.AlertDialog.BUTTON_NEGATIVE).performClick();Shadows.shadowOf(Looper.getMainLooper()).idle();populate(a,rows);assertNotNull(a.getWindow().getDecorView().findViewWithTag("order_card_DEMO-001"));assertTrue(context.getSharedPreferences("order_visibility",0).getAll().isEmpty());
            a.getWindow().getDecorView().findViewWithTag("order_card_DEMO-001").performClick();assertTrue(text(org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog().getWindow().getDecorView()).contains("订单详情"));org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog().dismiss();
        }
    }
    @Test public void deletionSurvivesRefreshAndReopenAndLeavesMembershipAndOtherAccountsUnchanged()throws Exception{
        JSONArray rows=examples();String originalRows=rows.toString();JSONObject original=AccountClient.state(context);String membership=original.getJSONObject("account_profile").toString();
        try(var host=open()){
            AccountActivity a=host.get();populate(a,rows);deleteDialog(a,"DEMO-001").getButton(android.app.AlertDialog.BUTTON_POSITIVE).performClick();awaitDelete(a);assertNull(a.getWindow().getDecorView().findViewWithTag("order_card_DEMO-001"));assertNotNull(a.getWindow().getDecorView().findViewWithTag("order_card_DEMO-002"));populate(a,new JSONArray(originalRows));assertNull(a.getWindow().getDecorView().findViewWithTag("order_card_DEMO-001"));render(a.getWindow().getDecorView(),393,852,"orders155-deleted");assertEquals(membership,AccountClient.state(context).getJSONObject("account_profile").toString());assertEquals(originalRows,rows.toString());
        }
        try(var host=open()){
            AccountActivity a=host.get();populate(a,new JSONArray(originalRows));assertNull(a.getWindow().getDecorView().findViewWithTag("order_card_DEMO-001"));
            ReflectionHelpers.setStaticField(AccountClient.class,"cached",new JSONObject(original.toString()).put("account",new JSONObject().put("email","other@example.com")));ReflectionHelpers.callInstanceMethod(a,"orders");populate(a,rows);assertNotNull(a.getWindow().getDecorView().findViewWithTag("order_card_DEMO-001"));
            ReflectionHelpers.setStaticField(AccountClient.class,"cached",original);ReflectionHelpers.callInstanceMethod(a,"orders");populate(a,rows);deleteDialog(a,"DEMO-002").getButton(android.app.AlertDialog.BUTTON_POSITIVE).performClick();awaitDelete(a);assertTrue(text(a.getWindow().getDecorView()).contains("暂无订单"));assertNull(a.getWindow().getDecorView().findViewWithTag("order_card_DEMO-002"));
        }
    }
    @Test public void staleConfirmationAfterAccountSwitchDoesNotDeleteEitherAccountsRecords()throws Exception{
        JSONObject original=AccountClient.state(context);try(var host=open()){
            AccountActivity a=host.get();JSONArray rows=examples();populate(a,rows);android.app.AlertDialog dialog=deleteDialog(a,"DEMO-001");ReflectionHelpers.setStaticField(AccountClient.class,"cached",new JSONObject().put("account",new JSONObject().put("email","other@example.com")));dialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE).performClick();Shadows.shadowOf(Looper.getMainLooper()).idle();populate(a,rows);assertNotNull(a.getWindow().getDecorView().findViewWithTag("order_card_DEMO-001"));assertTrue(context.getSharedPreferences("order_visibility",0).getAll().isEmpty());
            ReflectionHelpers.setStaticField(AccountClient.class,"cached",original);ReflectionHelpers.callInstanceMethod(a,"orders");populate(a,rows);assertNotNull(a.getWindow().getDecorView().findViewWithTag("order_card_DEMO-001"));
        }
    }

}
