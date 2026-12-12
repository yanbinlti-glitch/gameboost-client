package cn.xiaoduola.gameboost;

import android.animation.ValueAnimator;
import android.content.*;
import android.content.res.Configuration;
import android.graphics.*;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import org.json.JSONObject;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.util.ReflectionHelpers;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35,qualifiers="w393dp-h852dp-mdpi",shadows={AuthCodeUiTest.Paths.class,AuthCodeUiTest.Store.class})
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class AuthCodeUiTest {
    private Context context;
    private static final AtomicInteger requests=new AtomicInteger();
    private static CountDownLatch started,release;
    private static volatile boolean reject;
    private static volatile JSONObject lastChallenge;
    @Implements(value=DeviceStore.class,isInAndroidSdk=false) public static class Store {
        static JSONObject value;
        @Implementation public static JSONObject read(Context context)throws Exception{return new JSONObject(value.toString());}
        @Implementation public static void write(Context context,JSONObject data)throws Exception{value=new JSONObject(data.toString());}
    }
    @Implements(value=NetworkPaths.class,isInAndroidSdk=false) public static class Paths {
        @Implementation public static HttpURLConnection direct(Context context,URL url){return new HttpURLConnection(url){
            private final ByteArrayOutputStream body=new ByteArrayOutputStream();
            @Override public OutputStream getOutputStream(){return body;}
            @Override public int getResponseCode()throws IOException{if(!url.getPath().endsWith("/auth/challenge"))throw new AssertionError("Unexpected request: "+url.getPath());try{lastChallenge=new JSONObject(body.toString(StandardCharsets.UTF_8));}catch(Exception e){throw new IOException(e);}requests.incrementAndGet();started.countDown();try{if(!release.await(4,TimeUnit.SECONDS))throw new IOException("fixture timeout");}catch(InterruptedException e){Thread.currentThread().interrupt();throw new IOException(e);}return reject?400:200;}
            @Override public InputStream getInputStream(){return new ByteArrayInputStream((reject?"{\"error\":\"邮箱格式无效\"}":"{\"challenge_id\":\"fixture-email-challenge\"}").getBytes(StandardCharsets.UTF_8));}
            @Override public InputStream getErrorStream(){return getInputStream();}
            @Override public void disconnect(){}@Override public boolean usingProxy(){return false;}@Override public void connect(){}
        };}
    }
    @Before public void setup()throws Exception{
        context=RuntimeEnvironment.getApplication();Store.value=new JSONObject();ReflectionHelpers.setStaticField(AccountClient.class,"cached",new JSONObject());ReflectionHelpers.setStaticField(ValueAnimator.class,"sDurationScale",0f);ThemePalette.appearance(context,"light");requests.set(0);reject=false;lastChallenge=new JSONObject();started=new CountDownLatch(1);release=new CountDownLatch(0);
    }
    @After public void cleanup(){release.countDown();ReflectionHelpers.setStaticField(ValueAnimator.class,"sDurationScale",1f);ReflectionHelpers.setStaticField(AccountClient.class,"cached",new JSONObject());}
    private TextView text(View root,String value){if(root instanceof TextView t&&value.contentEquals(t.getText()))return t;if(root instanceof ViewGroup group)for(int i=0;i<group.getChildCount();i++){TextView result=text(group.getChildAt(i),value);if(result!=null)return result;}return null;}
    private ActivityController<AccountActivity> open(){var host=Robolectric.buildActivity(AccountActivity.class,new Intent(context,AccountActivity.class).putExtra("page","login").putExtra("auth_email","fixture@example.com")).create().start().resume().visible();text(host.get().root,"验证码登录").performClick();return host;}
    private ActivityController<AccountActivity> registration(){return Robolectric.buildActivity(AccountActivity.class,new Intent(context,AccountActivity.class).putExtra("page","register").putExtra("auth_email","fixture@example.com")).create().start().resume().visible();}
    private TextView send(AccountActivity a){return a.content.findViewWithTag("auth_send_code");}
    private void drain(AccountActivity a)throws Exception{org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();a.worker.submit(()->{}).get(4,TimeUnit.SECONDS);shadowOf(Looper.getMainLooper()).idle();}
    private android.app.AlertDialog sentDialog(AccountActivity a){return ReflectionHelpers.getField(a,"authCodeSentDialog");}
    private void acknowledge(AccountActivity a){android.app.AlertDialog notice=sentDialog(a);assertNotNull(notice);assertTrue(notice.isShowing());assertEquals("验证码已发送",shadowOf(notice).getTitle().toString());assertEquals("知道了",notice.getButton(DialogInterface.BUTTON_POSITIVE).getText().toString());notice.getButton(DialogInterface.BUTTON_POSITIVE).performClick();shadowOf(Looper.getMainLooper()).idle();assertFalse(notice.isShowing());}
    private void accepted(AccountActivity a)throws Exception{send(a).performClick();drain(a);assertEquals("fixture-email-challenge",ReflectionHelpers.getField(a,"challenge"));captureSentPopup(a);acknowledge(a);}
    private void captureSentPopup(AccountActivity a)throws Exception{
        android.app.AlertDialog notice=sentDialog(a);assertNotNull(notice);capture(a,"popup-background",393,852);View root=a.getWindow().getDecorView(),modal=notice.getWindow().getDecorView();int width=notice.getWindow().getAttributes().width;modal.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(788,View.MeasureSpec.AT_MOST));modal.layout(0,0,width,modal.getMeasuredHeight());NativeRender.prepare(modal);String dir=System.getProperty("gb.qa.output");if(dir==null)return;Bitmap image=Bitmap.createBitmap(393,852,Bitmap.Config.ARGB_8888);Canvas canvas=new Canvas(image);NativeRender.draw(root,canvas);canvas.drawColor(0x47000000);canvas.translate((393-width)/2f,(852-modal.getHeight())/2f);NativeRender.draw(modal,canvas);try(FileOutputStream stream=new FileOutputStream(new File(dir,("register".equals(ReflectionHelpers.getField(a,"mode"))?"register172-sent-":"code171-sent-")+(ThemePalette.current().dark?"dark":"light")+".png"))){image.compress(Bitmap.CompressFormat.PNG,100,stream);}image.recycle();
    }
    private void capture(AccountActivity a,String name,int width,int height)throws Exception{
        View root=a.getWindow().getDecorView();root.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(height,View.MeasureSpec.EXACTLY));root.layout(0,0,width,height);NativeRender.prepare(root);String dir=System.getProperty("gb.qa.output");if(dir==null)return;Bitmap image=Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888);NativeRender.draw(root,new Canvas(image));try(FileOutputStream stream=new FileOutputStream(new File(dir,"code170-"+name+".png"))){image.compress(Bitmap.CompressFormat.PNG,100,stream);}image.recycle();
    }
    @Test public void firstTapStartsCountdownAndDuplicateTapDoesNotSendAgain()throws Exception{
        release=new CountDownLatch(1);try(var host=open()){
            AccountActivity a=host.get();TextView send=send(a);send.performClick();assertEquals("60 秒",send.getText().toString());assertFalse(send.isEnabled());assertNull(sentDialog(a));assertTrue(started.await(2,TimeUnit.SECONDS));send.performClick();assertEquals(1,requests.get());host.pause();release.countDown();drain(a);assertNull(sentDialog(a));assertTrue((boolean)ReflectionHelpers.getField(a,"codeSentNoticePending"));host.resume();acknowledge(a);assertEquals(View.GONE,a.message.getVisibility());assertEquals(View.GONE,a.content.findViewWithTag("auth_notice").getVisibility());
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1));assertEquals("59 秒",send.getText().toString());assertFalse(send.isEnabled());
        }
    }
    @Test public void countdownExpiresAndAllowsOneMoreRequest()throws Exception{
        try(var host=open()){AccountActivity a=host.get();accepted(a);shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(60));assertTrue(send(a).isEnabled());assertEquals("重新发送",send(a).getText().toString());send(a).performClick();assertEquals("60 秒",send(a).getText().toString());drain(a);assertEquals(2,requests.get());}
    }
    @Test public void failedRequestRestoresSendAndKeepsErrorInsideCard()throws Exception{
        reject=true;try(var host=open()){AccountActivity a=host.get();send(a).performClick();drain(a);assertTrue(send(a).isEnabled());assertEquals("发送验证码",send(a).getText().toString());assertEquals(View.GONE,a.message.getVisibility());assertEquals(View.VISIBLE,a.content.findViewWithTag("auth_notice").getVisibility());assertNull(sentDialog(a));reject=false;accepted(a);assertEquals(2,requests.get());assertEquals(View.GONE,a.content.findViewWithTag("auth_notice").getVisibility());}
    }
    @Test public void emptyEmailDoesNotStartTimerOrNetworkRequest()throws Exception{
        try(var host=open()){AccountActivity a=host.get();((EditText)a.content.findViewWithTag("auth_email")).setText("");send(a).performClick();assertTrue(send(a).isEnabled());assertEquals("发送验证码",send(a).getText().toString());assertEquals(0,requests.get());assertEquals("请输入邮箱",((TextView)a.content.findViewWithTag("auth_notice")).getText().toString());}
    }
    @Test public void recreationAndModeSwitchKeepDeadlineAndChallengeWithoutSavingOtp()throws Exception{
        Bundle saved=new Bundle();try(var host=open()){AccountActivity a=host.get();send(a).performClick();drain(a);assertNotNull(sentDialog(a));((EditText)a.content.findViewWithTag("auth_code")).setText("654321");a.onSaveInstanceState(saved);assertTrue(saved.getBoolean("auth_code_sent_notice"));assertFalse(saved.toString().contains("654321"));}
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(10));
        try(var host=Robolectric.buildActivity(AccountActivity.class,new Intent(context,AccountActivity.class).putExtra("page","login")).create(saved).start().resume().visible()){
            AccountActivity a=host.get();assertEquals("50 秒",send(a).getText().toString());assertEquals("",((EditText)a.content.findViewWithTag("auth_code")).getText().toString());assertEquals("fixture-email-challenge",ReflectionHelpers.getField(a,"challenge"));acknowledge(a);Bundle acknowledged=new Bundle();a.onSaveInstanceState(acknowledged);assertFalse(acknowledged.getBoolean("auth_code_sent_notice"));text(a.root,"密码登录").performClick();assertNull(a.content.findViewWithTag("auth_code"));text(a.root,"验证码登录").performClick();assertEquals("50 秒",send(a).getText().toString());assertEquals("fixture-email-challenge",ReflectionHelpers.getField(a,"challenge"));assertEquals(1,requests.get());
        }
    }
    @Test public void backgroundTimeCountsWithoutKeepingTheTickerRunning()throws Exception{
        try(var host=open()){AccountActivity a=host.get();accepted(a);TextView send=send(a);host.pause();shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(65));assertEquals("60 秒",send.getText().toString());host.resume();assertEquals("重新发送",send.getText().toString());assertTrue(send.isEnabled());assertEquals(1,requests.get());}
    }
    @Test public void inlineSendFitsBothThemesAndLargeTextWithoutChangingItsRowDuringCountdown()throws Exception{
        for(String mode:new String[]{"light","dark"}){ThemePalette.appearance(context,mode);try(var host=open()){
            AccountActivity a=host.get();capture(a,mode+"-ready",393,852);View row=a.content.findViewWithTag("auth_code_row"),code=a.content.findViewWithTag("auth_code");TextView send=send(a);assertSame(row,send.getParent());assertSame(row,code.getParent());assertTrue(code.getRight()<send.getLeft());assertEquals(row.getWidth(),send.getRight());int height=row.getHeight();accepted(a);capture(a,mode+"-countdown",393,852);assertEquals(height,row.getHeight());assertTrue(send.getHeight()>=48);assertEquals(View.GONE,a.message.getVisibility());
        }}
        RuntimeEnvironment.setQualifiers("w320dp-h640dp-mdpi");Configuration config=context.getResources().getConfiguration();config.fontScale=2f;context.getResources().updateConfiguration(config,null);
        try(var host=open()){AccountActivity a=host.get();capture(a,"large",320,560);View row=a.content.findViewWithTag("auth_code_row"),code=a.content.findViewWithTag("auth_code");TextView send=send(a);assertTrue(code.getWidth()>=48);assertTrue(send.getWidth()>=100);assertEquals(row.getWidth(),send.getRight());row.requestRectangleOnScreen(new Rect(0,0,row.getWidth(),row.getHeight()),true);capture(a,"large-visible",320,560);Rect bounds=new Rect();assertTrue(send.getGlobalVisibleRect(bounds));assertEquals(send.getHeight(),bounds.height());}
    }
    @Test public void registrationUsesInlineSendWithPasswordValidationAndSuccessPopup()throws Exception{
        for(String mode:new String[]{"light","dark"}){ThemePalette.appearance(context,mode);requests.set(0);try(var host=registration()){
            AccountActivity a=host.get();capture(a,"register-"+mode+"-ready",393,852);View row=a.content.findViewWithTag("auth_code_row");assertSame(row,send(a).getParent());int height=row.getHeight();EditText password=a.content.findViewWithTag("auth_password");password.setText("123");send(a).performClick();assertEquals(0,requests.get());assertEquals("发送验证码",send(a).getText().toString());assertTrue(send(a).isEnabled());assertEquals("密码至少需要 4 个字符",((TextView)a.content.findViewWithTag("auth_notice")).getText().toString());
            password.setText("safe-pass");accepted(a);assertEquals(1,requests.get());assertEquals("register",lastChallenge.getString("purpose"));assertEquals("fixture@example.com",lastChallenge.getString("email"));assertEquals("safe-pass",lastChallenge.getString("password"));assertEquals("60 秒",send(a).getText().toString());assertFalse(send(a).isEnabled());assertEquals(View.GONE,a.message.getVisibility());capture(a,"register-"+mode+"-countdown",393,852);assertEquals(height,row.getHeight());shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(60));assertTrue(send(a).isEnabled());assertEquals("重新发送",send(a).getText().toString());
        }}
    }
    @Test public void registrationRestoresCountdownAndNoticeWithoutPersistingSecretsAndRecoversFromFailure()throws Exception{
        Bundle saved=new Bundle();try(var host=registration()){AccountActivity a=host.get();((EditText)a.content.findViewWithTag("auth_password")).setText("safe-pass");send(a).performClick();drain(a);((EditText)a.content.findViewWithTag("auth_code")).setText("654321");a.onSaveInstanceState(saved);assertTrue(saved.getBoolean("auth_code_sent_notice"));assertFalse(saved.toString().contains("safe-pass"));assertFalse(saved.toString().contains("654321"));}
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(10));
        try(var host=Robolectric.buildActivity(AccountActivity.class,new Intent(context,AccountActivity.class).putExtra("page","register")).create(saved).start().resume().visible()){
            AccountActivity a=host.get();assertEquals("50 秒",send(a).getText().toString());assertEquals("fixture-email-challenge",ReflectionHelpers.getField(a,"challenge"));assertEquals("",((EditText)a.content.findViewWithTag("auth_password")).getText().toString());assertEquals("",((EditText)a.content.findViewWithTag("auth_code")).getText().toString());acknowledge(a);host.pause();shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(55));host.resume();assertEquals("重新发送",send(a).getText().toString());((EditText)a.content.findViewWithTag("auth_password")).setText("safe-pass");reject=true;send(a).performClick();drain(a);assertTrue(send(a).isEnabled());assertEquals("发送验证码",send(a).getText().toString());assertNull(sentDialog(a));assertEquals(View.GONE,a.message.getVisibility());assertEquals(View.VISIBLE,a.content.findViewWithTag("auth_notice").getVisibility());
        }
    }
}


