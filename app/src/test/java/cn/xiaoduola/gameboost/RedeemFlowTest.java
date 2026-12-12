package cn.xiaoduola.gameboost;

import android.animation.ValueAnimator;
import android.app.*;
import android.content.Context;
import android.graphics.*;
import android.os.Looper;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import org.json.JSONObject;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.shadows.ShadowDialog;
import org.robolectric.util.ReflectionHelpers;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35,qualifiers="w393dp-h852dp-mdpi",shadows={RedeemFlowTest.Paths.class,RedeemFlowTest.Store.class})
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class RedeemFlowTest {
    static CountDownLatch entered,release,finished;static AtomicInteger posts;static volatile String mode,posted;static volatile int tier;
    Context context;
    @Implements(value=DeviceStore.class,isInAndroidSdk=false)
    public static class Store {
        static JSONObject value=new JSONObject();
        @Implementation public static void write(Context c,JSONObject data)throws Exception{value=new JSONObject(data.toString());}
        @Implementation public static JSONObject read(Context c)throws Exception{return new JSONObject(value.toString());}
    }
    @Implements(value=NetworkPaths.class,isInAndroidSdk=false)
    public static class Paths {
        @Implementation public static HttpURLConnection direct(Context c,URL url){return new HttpURLConnection(url){
            ByteArrayOutputStream out=new ByteArrayOutputStream();String value="{}";
            @Override public OutputStream getOutputStream(){return out;}
            @Override public int getResponseCode()throws IOException{
                if(url.getPath().endsWith("/redeem-code")){
                    posts.incrementAndGet();posted=out.toString(StandardCharsets.UTF_8);entered.countDown();
                    try{if(!release.await(6,TimeUnit.SECONDS))throw new IOException("fixture release missing");}catch(InterruptedException e){throw new IOException(e);}finally{finished.countDown();}
                    if(mode.equals("timeout"))throw new SocketTimeoutException("fixture timeout");
                    if(mode.equals("reject")){value="{\"error\":\"卡密已使用或不存在\"}";return 400;}
                    value="{\"tier\":"+tier+",\"days\":30,\"order_id\":\"0123456789abcdef0123456789abcdef\"}";
                }else if(url.getPath().endsWith("/me")){
                    if(mode.equals("refresh-failed"))throw new SocketTimeoutException("fixture refresh timeout");
                    value="{\"membership\":{\"tier\":"+tier+",\"current_until\":9999999999},\"devices\":[]}";
                }else if(url.getPath().endsWith("/nodes"))value="{\"nodes\":[]}";
                return 200;
            }
            @Override public InputStream getInputStream(){return new ByteArrayInputStream(value.getBytes(StandardCharsets.UTF_8));}
            @Override public InputStream getErrorStream(){return getInputStream();}
            @Override public void connect(){}@Override public void disconnect(){}@Override public boolean usingProxy(){return false;}
        };}
    }
    @Before public void setup()throws Exception{
        context=RuntimeEnvironment.getApplication();ReflectionHelpers.setStaticField(ValueAnimator.class,"sDurationScale",0f);mode="success";tier=1;posts=new AtomicInteger();entered=new CountDownLatch(1);release=new CountDownLatch(1);finished=new CountDownLatch(1);
        context.getSharedPreferences("theme_palette",0).edit().clear().commit();context.getSharedPreferences("prototype",0).edit().clear().commit();ThemePalette.select(context,"default",false);ThemePalette.appearance(context,"light");
        AccountClient.save(context,new JSONObject().put("account",new JSONObject().put("email","fixture@example.com").put("access_token","fixture-access").put("refresh_token","fixture-refresh")));
    }
    @After public void cleanup()throws Exception{release.countDown();finished.await(1,TimeUnit.SECONDS);ReflectionHelpers.setStaticField(AccountClient.class,"cached",new JSONObject());ReflectionHelpers.setStaticField(ValueAnimator.class,"sDurationScale",1f);}
    private void submit(MotionDialog sheet)throws Exception{EditText input=sheet.getWindow().getDecorView().findViewWithTag("redeem_input");input.setText("abcd-efgh-jklm-2345");sheet.getWindow().getDecorView().findViewWithTag("redeem_submit").performClick();assertTrue(entered.await(2,TimeUnit.SECONDS));}
    private MotionDialog feedback(){return (MotionDialog)ShadowDialog.getLatestDialog();}
    private void complete(MotionDialog feedback)throws Exception{
        release.countDown();long until=System.nanoTime()+TimeUnit.SECONDS.toNanos(4);
        while(System.nanoTime()<until){Shadows.shadowOf(Looper.getMainLooper()).idle();if(feedback.getWindow().getDecorView().findViewWithTag("redeem_feedback_acknowledge")!=null)return;Thread.sleep(5);}fail("result feedback not delivered");
    }
    private String message(MotionDialog feedback){return ((TextView)feedback.getWindow().getDecorView().findViewWithTag("redeem_feedback_message")).getText().toString();}
    private void save(Dialog dialog,String name)throws Exception{
        View root=dialog.getWindow().getDecorView();int width=dialog.getWindow().getAttributes().width;root.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(650,View.MeasureSpec.AT_MOST));root.layout(0,0,width,root.getMeasuredHeight());NativeRender.prepare(root);
        String dir=System.getProperty("gb.qa.output");if(dir==null)return;Bitmap image=Bitmap.createBitmap(width,root.getHeight(),Bitmap.Config.ARGB_8888);NativeRender.draw(root,new Canvas(image));try(OutputStream out=new FileOutputStream(new File(dir,name+".png"))){image.compress(Bitmap.CompressFormat.PNG,100,out);}image.recycle();
    }
    @Test public void pendingRequestShowsCenteredSpinnerAndSubmitsOnce()throws Exception{
        AtomicInteger refreshed=new AtomicInteger();try(var host=Robolectric.buildActivity(Activity.class).setup()){
            MotionDialog sheet=RedeemDialog.show(host.get(),refreshed::incrementAndGet);try{
                submit(sheet);MotionDialog progress=feedback();assertNotSame(sheet,progress);assertTrue(progress.isShowing());assertEquals(Gravity.CENTER,progress.getWindow().getAttributes().gravity);assertEquals(0,progress.getWindow().getAttributes().dimAmount,.001f);assertNotNull(progress.getWindow().getDecorView().findViewWithTag("redeem_spinner"));assertEquals("兑换中…",message(progress));assertFalse(sheet.getWindow().getDecorView().findViewWithTag("redeem_input").isEnabled());
                save(progress,"redeem154-progress");sheet.getWindow().getDecorView().findViewWithTag("redeem_submit").performClick();assertEquals(1,posts.get());assertEquals("ABCDEFGHJKLM2345",new JSONObject(posted).getString("code"));
                complete(progress);assertEquals("兑换成功 · VIP +30 天\n会员状态与可用线路已更新\n成长经验 +60\n等级权益额外时长：暂未开放",message(progress));assertEquals(1,refreshed.get());assertEquals(60,LocalGrowth.read(context,"fixture@example.com").experience());assertNull(progress.getWindow().getDecorView().findViewWithTag("redeem_spinner"));assertEquals("",((EditText)sheet.getWindow().getDecorView().findViewWithTag("redeem_input")).getText().toString());save(progress,"redeem154-success-vip");
                progress.getWindow().getDecorView().findViewWithTag("redeem_feedback_acknowledge").performClick();Shadows.shadowOf(Looper.getMainLooper()).idle();assertFalse(sheet.isShowing());assertFalse(progress.isShowing());
            }finally{release.countDown();sheet.dismissImmediately();}
        }
    }
    @Test public void svipSuccessUsesReturnedTierAndPartialRefreshWarnsWithoutRedeemingAgain()throws Exception{
        tier=2;mode="refresh-failed";try(var host=Robolectric.buildActivity(Activity.class).setup()){
            MotionDialog sheet=RedeemDialog.show(host.get(),()->{});try{submit(sheet);MotionDialog result=feedback();complete(result);assertTrue(message(result).contains("SVIP +30 天"));assertTrue(message(result).contains("成长经验 +120"));assertEquals(120,LocalGrowth.read(context,"fixture@example.com").experience());assertTrue(message(result).contains("权益已到账，请下拉刷新会员状态"));assertEquals(1,posts.get());save(result,"redeem154-success-svip-refresh-pending");}finally{sheet.dismissImmediately();}
        }
    }
    @Test public void timeoutNeverClaimsSuccessAndLeavesInputAvailableAfterAcknowledgement()throws Exception{
        mode="timeout";try(var host=Robolectric.buildActivity(Activity.class).setup()){
            MotionDialog sheet=RedeemDialog.show(host.get(),()->fail("unknown result must not announce success"));try{
                submit(sheet);MotionDialog result=feedback();complete(result);assertTrue(message(result).contains("结果待核对"));assertFalse(message(result).contains("兑换成功"));assertEquals(0,LocalGrowth.read(context,"fixture@example.com").experience());assertEquals(1,posts.get());save(result,"redeem154-timeout");result.getWindow().getDecorView().findViewWithTag("redeem_feedback_acknowledge").performClick();Shadows.shadowOf(Looper.getMainLooper()).idle();assertTrue(sheet.isShowing());assertTrue(sheet.getWindow().getDecorView().findViewWithTag("redeem_input").isEnabled());assertEquals("ABCDEFGHJKLM2345",((EditText)sheet.getWindow().getDecorView().findViewWithTag("redeem_input")).getText().toString());
            }finally{sheet.dismissImmediately();}
        }
    }
    @Test public void usedCodeShowsServerRejectionWithoutGrantingOrClearingInput()throws Exception{
        mode="reject";try(var host=Robolectric.buildActivity(Activity.class).setup()){
            MotionDialog sheet=RedeemDialog.show(host.get(),()->fail());try{submit(sheet);MotionDialog result=feedback();complete(result);assertEquals("卡密已使用或不存在",message(result));assertEquals(0,LocalGrowth.read(context,"fixture@example.com").experience());assertEquals(1,posts.get());assertTrue(sheet.getWindow().getDecorView().findViewWithTag("redeem_submit").isEnabled());}finally{sheet.dismissImmediately();}
        }
    }
    @Test public void switchedAccountSuppressesTheOldRequestResult()throws Exception{
        try(var host=Robolectric.buildActivity(Activity.class).setup()){
            MotionDialog sheet=RedeemDialog.show(host.get(),()->fail("old owner received result"));submit(sheet);MotionDialog progress=feedback();ReflectionHelpers.setStaticField(AccountClient.class,"cached",new JSONObject().put("account",new JSONObject().put("email","other@example.com")));release.countDown();finished.await(2,TimeUnit.SECONDS);
            for(int i=0;i<80&&sheet.isShowing();i++){Shadows.shadowOf(Looper.getMainLooper()).idle();Thread.sleep(5);}assertFalse(sheet.isShowing());assertFalse(progress.isShowing());assertEquals(60,LocalGrowth.read(context,"fixture@example.com").experience());assertEquals(0,LocalGrowth.read(context,"other@example.com").experience());
        }
    }
    @Test public void destroyingHostClosesBothWindowsAndIgnoresLateResponse()throws Exception{
        var host=Robolectric.buildActivity(Activity.class).setup();MotionDialog sheet=RedeemDialog.show(host.get(),()->fail("destroyed host received result"));submit(sheet);MotionDialog progress=feedback();host.pause().stop().destroy();Shadows.shadowOf(Looper.getMainLooper()).idle();assertFalse(sheet.isShowing());assertFalse(progress.isShowing());release.countDown();finished.await(2,TimeUnit.SECONDS);Shadows.shadowOf(Looper.getMainLooper()).idle();assertFalse(progress.isShowing());
    }
}
