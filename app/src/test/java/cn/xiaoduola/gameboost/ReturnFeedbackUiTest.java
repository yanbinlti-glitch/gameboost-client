package cn.xiaoduola.gameboost;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.Bundle;
import android.os.Looper;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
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
import org.robolectric.util.ReflectionHelpers;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35,qualifiers="w393dp-h852dp-mdpi",shadows={ReturnFeedbackUiTest.Paths.class,ReturnFeedbackUiTest.Store.class})
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class ReturnFeedbackUiTest {
    private Context context;
    private static CountDownLatch requestStarted,releaseRequest;
    private static final AtomicInteger loginRequests=new AtomicInteger();
    private static volatile boolean rejectLogin,rejectSecurity;
    private static final AtomicInteger securityRequests=new AtomicInteger();
    @Implements(value=DeviceStore.class,isInAndroidSdk=false)
    public static class Store {
        static JSONObject value=new JSONObject();
        @Implementation public static void write(Context context,JSONObject data)throws Exception{value=new JSONObject(data.toString());}
        @Implementation public static JSONObject read(Context context)throws Exception{return new JSONObject(value.toString());}
    }
    @Implements(value=NetworkPaths.class,isInAndroidSdk=false)
    public static class Paths {
        @Implementation public static HttpURLConnection direct(Context context,URL url){return new HttpURLConnection(url){
            int code=200;String response="{}";
            @Override public OutputStream getOutputStream(){return new ByteArrayOutputStream();}
            @Override public int getResponseCode()throws IOException{
                if(url.getPath().matches(".*/auth/(login|register|email-login)")){
                    loginRequests.incrementAndGet();requestStarted.countDown();
                    try{if(!releaseRequest.await(8,TimeUnit.SECONDS))throw new IOException("fixture release timeout");}catch(InterruptedException e){Thread.currentThread().interrupt();throw new IOException(e);}
                    code=rejectLogin?401:200;response=rejectLogin?"{\"error\":\"邮箱或密码不正确\"}":"{\"email\":\"ui-fixture@example.com\",\"access_token\":\"fixture-access\",\"refresh_token\":\"fixture-refresh\",\"expires_at\":9999999999}";
                }else if(url.getPath().matches(".*/customer/(password|email)")||url.getPath().endsWith("/auth/challenge")){
                    securityRequests.incrementAndGet();requestStarted.countDown();
                    try{if(!releaseRequest.await(8,TimeUnit.SECONDS))throw new IOException("fixture release timeout");}catch(InterruptedException e){Thread.currentThread().interrupt();throw new IOException(e);}
                    code=rejectSecurity?400:200;response=rejectSecurity?"{\"error\":\"验证失败，请重试\"}":"{\"challenge_id\":\"security-fixture\"}";
                }else if(url.getPath().endsWith("/devices"))response="{\"id\":\"aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa\"}";
                else if(url.getPath().endsWith("/nodes"))response="{\"nodes\":[]}";
                else if(url.getPath().endsWith("/me"))response="{\"profile\":{\"nickname\":\"小哆啦\",\"avatar\":\"bell\"},\"devices\":[]}";
                return code;
            }
            @Override public InputStream getInputStream(){return new ByteArrayInputStream(response.getBytes(StandardCharsets.UTF_8));}
            @Override public InputStream getErrorStream(){return getInputStream();}
            @Override public void disconnect(){}
            @Override public boolean usingProxy(){return false;}
            @Override public void connect(){}
        };}
    }
    @Before public void reset()throws Exception{
        context=RuntimeEnvironment.getApplication();context.getSharedPreferences("prototype",0).edit().clear().commit();context.getSharedPreferences("theme_palette",0).edit().clear().commit();ThemePalette.appearance(context,"light");
        Store.value=new JSONObject();ReflectionHelpers.setStaticField(AccountClient.class,"cached",new JSONObject());ReflectionHelpers.setStaticField(ValueAnimator.class,"sDurationScale",0f);ReflectionHelpers.setStaticField(TunnelService.class,"snapshot",new TunnelService.Snapshot(TunnelService.Phase.IDLE,"","coc",90));
        requestStarted=new CountDownLatch(1);releaseRequest=new CountDownLatch(1);loginRequests.set(0);rejectLogin=false;securityRequests.set(0);rejectSecurity=false;
    }
    @After public void cleanup(){releaseRequest.countDown();ReflectionHelpers.setStaticField(ValueAnimator.class,"sDurationScale",1f);ReflectionHelpers.setStaticField(AccountClient.class,"cached",new JSONObject());}
    private void motion(boolean enabled){ReflectionHelpers.setStaticField(ValueAnimator.class,"sDurationScale",enabled?1f:0f);}
    private void layout(View root,int width,int height){root.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(height,View.MeasureSpec.EXACTLY));root.layout(0,0,width,height);}
    private TextView text(View v,String value){if(v instanceof TextView t&&value.contentEquals(t.getText()))return t;if(v instanceof ViewGroup g)for(int i=0;i<g.getChildCount();i++){TextView match=text(g.getChildAt(i),value);if(match!=null)return match;}return null;}
    private <T extends View> T first(View v,Class<T> type){if(type.isInstance(v))return type.cast(v);if(v instanceof ViewGroup g)for(int i=0;i<g.getChildCount();i++){T match=first(g.getChildAt(i),type);if(match!=null)return match;}return null;}
    private void seed()throws Exception{ReflectionHelpers.setStaticField(AccountClient.class,"cached",new JSONObject().put("account",new JSONObject().put("email","ui-fixture@example.com")));}
    private void progress(PageTransitionHost host,float value){ReflectionHelpers.callInstanceMethod(host,"applyProgress",ReflectionHelpers.ClassParameter.from(float.class,value));}
    private void capture(View decor,String name)throws Exception{
        layout(decor,393,852);decor.setAlpha(1);String dir=System.getProperty("gb.qa.output");if(dir==null)return;Bitmap b=Bitmap.createBitmap(393,852,Bitmap.Config.ARGB_8888);NativeRender.draw(decor,new Canvas(b));write(b,dir,name);b.recycle();
    }
    private void write(Bitmap image,String dir,String name)throws Exception{try(FileOutputStream file=new FileOutputStream(new File(dir,"feedback088-"+name+".png"))){image.compress(Bitmap.CompressFormat.PNG,100,file);}}
    private void captureLogin(AccountActivity a,Dialog dialog,String name)throws Exception{
        View decor=a.getWindow().getDecorView();layout(decor,393,852);decor.setAlpha(1);View modal=dialog.getWindow().getDecorView();layout(modal,180,126);modal.setAlpha(1);String dir=System.getProperty("gb.qa.output");if(dir==null)return;
        Bitmap image=Bitmap.createBitmap(393,852,Bitmap.Config.ARGB_8888);Canvas canvas=new Canvas(image);NativeRender.draw(decor,canvas);canvas.drawColor(0x1F000000);canvas.translate((393-180)/2f,(852-126)/2f);NativeRender.draw(modal,canvas);write(image,dir,name);image.recycle();
    }
    private void fillLogin(AccountActivity a){View decor=a.getWindow().getDecorView();EditText email=decor.findViewWithTag("auth_email");email.setText("ui-fixture@example.com");ViewGroup panel=decor.findViewWithTag("auth_card");for(int i=0;i<panel.getChildCount();i++)if(panel.getChildAt(i) instanceof EditText edit&&edit!=email)edit.setText("fixture-password");first(panel,CheckBox.class).setChecked(true);}
    private void drain(AccountActivity a)throws Exception{org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();a.worker.submit(()->{}).get(5,TimeUnit.SECONDS);shadowOf(Looper.getMainLooper()).idle();}
    @Test public void loginShowsProgressImmediatelyRejectsDuplicateTapAndRestoresRetryOnFailure()throws Exception{
        for(String appearance:new String[]{"light","dark"}){
            ThemePalette.appearance(context,appearance);requestStarted=new CountDownLatch(1);releaseRequest=new CountDownLatch(1);loginRequests.set(0);rejectLogin=true;
            Intent intent=new Intent(context,AccountActivity.class).putExtra("page","profile");
            try(var c=Robolectric.buildActivity(AccountActivity.class,intent).create().start().visible()){
                AccountActivity a=c.get();fillLogin(a);motion(true);TextView button=a.getWindow().getDecorView().findViewWithTag("auth_submit");button.performClick();assertTrue(a.busy);assertFalse(button.isEnabled());assertEquals("正在登录…",button.getText().toString());
                Dialog dialog=ReflectionHelpers.getField(a,"authProgress");assertTrue(dialog.isShowing());assertNotNull(dialog.getWindow().getDecorView().findViewWithTag("auth_spinner"));assertTrue(requestStarted.await(3,TimeUnit.SECONDS));button.performClick();assertEquals(1,loginRequests.get());captureLogin(a,dialog,appearance+"-login-progress");
                releaseRequest.countDown();drain(a);assertFalse(dialog.isShowing());assertFalse(a.busy);assertTrue(button.isEnabled());assertEquals("登录",button.getText().toString());assertFalse(a.isFinishing());TextView notice=a.content.findViewWithTag("auth_notice");assertEquals(View.VISIBLE,notice.getVisibility());assertTrue(notice.getText().toString().contains("邮箱或密码不正确"));capture(a.getWindow().getDecorView(),appearance+"-login-error");motion(false);
            }
        }
    }
    @Test public void loginFromMyPageReturnsToCallerWithoutOpeningProfileEditor()throws Exception{
        Intent intent=new Intent(context,AccountActivity.class).putExtra("page","profile");
        try(var c=Robolectric.buildActivity(AccountActivity.class,intent).create().start().visible()){
            AccountActivity a=c.get();fillLogin(a);a.content.findViewWithTag("auth_submit").performClick();assertTrue(requestStarted.await(3,TimeUnit.SECONDS));releaseRequest.countDown();drain(a);
            assertTrue(AccountClient.logged(a));assertTrue(a.isFinishing());assertEquals(Activity.RESULT_OK,shadowOf(a).getResultCode());assertNull(ReflectionHelpers.getField(a,"authProgress"));assertNull(text(a.getWindow().getDecorView(),"保存资料"));assertNull(shadowOf(a).getNextStartedActivity());
        }
        Intent edit=new Intent(context,AccountActivity.class).putExtra("page","profile");try(var c=Robolectric.buildActivity(AccountActivity.class,edit).create().start()){assertEquals("profile",ReflectionHelpers.getField(c.get(),"mode"));assertNotNull(ReflectionHelpers.getField(c.get(),"nicknameInput"));}
    }
    @Test public void reducedMotionHasReadableLoginStatusWithoutSpinnerAndDestroyDismissesIt()throws Exception{
        try(var c=Robolectric.buildActivity(AccountActivity.class).create().start().visible()){
            AccountActivity a=c.get();fillLogin(a);a.content.findViewWithTag("auth_submit").performClick();Dialog dialog=ReflectionHelpers.getField(a,"authProgress");assertTrue(dialog.isShowing());assertNotNull(text(dialog.getWindow().getDecorView(),"正在登录…"));assertNull(dialog.getWindow().getDecorView().findViewWithTag("auth_spinner"));assertTrue(requestStarted.await(3,TimeUnit.SECONDS));c.stop().destroy();assertFalse(dialog.isShowing());releaseRequest.countDown();shadowOf(Looper.getMainLooper()).idle();
        }
    }
    @Test public void codeLoginAndRegistrationShareFeedbackAndReturnWithoutProfileEditing()throws Exception{
        for(boolean registration:new boolean[]{true,false}){
            ReflectionHelpers.setStaticField(AccountClient.class,"cached",new JSONObject());Store.value=new JSONObject();requestStarted=new CountDownLatch(1);releaseRequest=new CountDownLatch(1);loginRequests.set(0);
            Intent intent=new Intent(context,AccountActivity.class).putExtra("page",registration?"register":"profile");
            try(var c=Robolectric.buildActivity(AccountActivity.class,intent).create().start().visible()){
                AccountActivity a=c.get();if(!registration)text(a.getWindow().getDecorView(),"验证码登录").performClick();fillLogin(a);ReflectionHelpers.setField(a,"challenge","fixture-challenge");ReflectionHelpers.setField(a,"challengeEmail","ui-fixture@example.com");a.content.findViewWithTag("auth_submit").performClick();Dialog dialog=ReflectionHelpers.getField(a,"authProgress");assertNotNull(text(dialog.getWindow().getDecorView(),registration?"正在注册…":"正在登录…"));assertTrue(requestStarted.await(3,TimeUnit.SECONDS));releaseRequest.countDown();drain(a);assertTrue(a.isFinishing());assertTrue(AccountClient.logged(a));assertEquals(1,loginRequests.get());assertNull(ReflectionHelpers.getField(a,"nicknameInput"));
            }
        }
    }
    @Test public void validationGivesInlineFeedbackWithoutStartingNetworkRequest(){
        try(var c=Robolectric.buildActivity(AccountActivity.class).create().start()){
            AccountActivity a=c.get();a.content.findViewWithTag("auth_submit").performClick();TextView notice=a.content.findViewWithTag("auth_notice");assertEquals(View.VISIBLE,notice.getVisibility());assertTrue(notice.getText().toString().contains("同意"));assertFalse(a.busy);assertEquals(0,loginRequests.get());assertNull(ReflectionHelpers.getField(a,"authProgress"));
        }
    }
    private void securitySeed()throws Exception{
        JSONObject state=new JSONObject().put("account",new JSONObject().put("email","ui-fixture@example.com").put("access_token","fixture-access").put("refresh_token","fixture-refresh"));
        ReflectionHelpers.setStaticField(AccountClient.class,"cached",state);Store.value=new JSONObject(state.toString());
        requestStarted=new CountDownLatch(1);releaseRequest=new CountDownLatch(1);securityRequests.set(0);
    }
    private void fillSecurity(AccountActivity a,String page){
        if(page.equals("password")){
            ((EditText)a.content.findViewWithTag("security_old_password")).setText("fixture-old-password");
            ((EditText)a.content.findViewWithTag("security_new_password")).setText("fixture-new-password");
        }else{
            ((EditText)a.content.findViewWithTag("security_email")).setText("new-fixture@example.com");
            ((EditText)a.content.findViewWithTag("security_code")).setText("123456");
            ((EditText)a.content.findViewWithTag("security_password")).setText("fixture-password");
            ReflectionHelpers.setField(a,"challenge","security-fixture");ReflectionHelpers.setField(a,"challengeEmail","new-fixture@example.com");
        }
    }
    private void confirmSecurity(AccountActivity a){
        a.content.findViewWithTag("security_submit").performClick();
        org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog().getButton(android.app.AlertDialog.BUTTON_POSITIVE).performClick();
        shadowOf(Looper.getMainLooper()).idle();
    }
    @Test public void securityEditsShowProgressAndRestoreRetryAfterFailure()throws Exception{
        for(String appearance:new String[]{"light","dark"})for(String page:new String[]{"email","password"}){
            securitySeed();rejectSecurity=true;ThemePalette.appearance(context,appearance);motion(false);
            try(var c=Robolectric.buildActivity(AccountActivity.class,new Intent(context,AccountActivity.class).putExtra("page",page)).create().start().visible()){
                AccountActivity a=c.get();fillSecurity(a,page);TextView submit=a.content.findViewWithTag("security_submit");String original=submit.getText().toString();motion(true);confirmSecurity(a);
                Dialog dialog=ReflectionHelpers.getField(a,"authProgress");assertTrue(dialog.isShowing());assertTrue(a.busy);assertFalse(submit.isEnabled());
                assertEquals(page.equals("email")?"正在修改邮箱…":"正在修改密码…",submit.getText().toString());assertNotNull(dialog.findViewById(android.R.id.content).findViewWithTag("auth_spinner"));
                assertTrue(requestStarted.await(3,TimeUnit.SECONDS));submit.performClick();assertEquals(1,securityRequests.get());captureLogin(a,dialog,appearance+"-"+page+"-progress");
                releaseRequest.countDown();drain(a);assertFalse(dialog.isShowing());assertNull(ReflectionHelpers.getField(a,"authProgress"));assertFalse(a.busy);assertTrue(submit.isEnabled());assertEquals(original,submit.getText().toString());assertTrue(AccountClient.logged(a));assertTrue(a.message.getText().toString().contains("验证失败"));motion(false);
            }
        }
    }
    @Test public void securityEditsCompleteToLoginAndCodeSendingAlsoHasFeedback()throws Exception{
        for(String page:new String[]{"email","password"}){
            securitySeed();motion(false);
            try(var c=Robolectric.buildActivity(AccountActivity.class,new Intent(context,AccountActivity.class).putExtra("page",page)).create().start().visible()){
                AccountActivity a=c.get();fillSecurity(a,page);
                if(page.equals("email")){
                    TextView send=a.content.findViewWithTag("security_send");send.performClick();Dialog waiting=ReflectionHelpers.getField(a,"authProgress");assertNotNull(text(waiting.getWindow().getDecorView(),"正在发送验证码…"));assertFalse(send.isEnabled());assertTrue(requestStarted.await(3,TimeUnit.SECONDS));releaseRequest.countDown();drain(a);assertFalse(waiting.isShowing());assertTrue(send.isEnabled());
                    assertEquals("security-fixture",ReflectionHelpers.getField(a,"challenge"));requestStarted=new CountDownLatch(1);releaseRequest=new CountDownLatch(1);
                }
                confirmSecurity(a);Dialog dialog=ReflectionHelpers.getField(a,"authProgress");assertTrue(dialog.isShowing());assertNull(dialog.getWindow().getDecorView().findViewWithTag("auth_spinner"));assertTrue(requestStarted.await(3,TimeUnit.SECONDS));
                releaseRequest.countDown();drain(a);assertFalse(dialog.isShowing());assertNull(ReflectionHelpers.getField(a,"authProgress"));assertEquals("login",ReflectionHelpers.getField(a,"mode"));assertFalse(AccountClient.logged(a));assertNotNull(a.content.findViewWithTag("auth_submit"));
            }
        }
    }
    @Test public void securityWaitingWindowClosesWhenActivityIsDestroyed()throws Exception{
        securitySeed();motion(false);
        var c=Robolectric.buildActivity(AccountActivity.class,new Intent(context,AccountActivity.class).putExtra("page","password")).create().start().visible();
        AccountActivity a=c.get();fillSecurity(a,"password");confirmSecurity(a);Dialog dialog=ReflectionHelpers.getField(a,"authProgress");assertTrue(requestStarted.await(3,TimeUnit.SECONDS));
        c.stop().destroy();assertFalse(dialog.isShowing());releaseRequest.countDown();shadowOf(Looper.getMainLooper()).idle();
    }

    @Test public void aboutUsesSystemFinishForBothBackEntrypoints()throws Exception{
        seed();for(String appearance:new String[]{"light","dark"})for(boolean toolbar:new boolean[]{true,false}){
            ThemePalette.appearance(context,appearance);motion(true);
            try(var c=Robolectric.buildActivity(AboutActivity.class).create().start().visible()){
                View decor=c.get().getWindow().getDecorView();layout(decor,393,852);capture(decor,appearance+"-native-about");if(toolbar)decor.findViewWithTag("floating_back").performClick();else c.get().onBackPressed();assertTrue(c.get().isFinishing());assertEquals(-1,shadowOf(c.get()).getPendingTransitionExitAnimationResourceId());
            }
        }
    }
    @Test public void accountSubpagesUseSystemFinishInBothMotionModes()throws Exception{
        seed();for(boolean enabled:new boolean[]{true,false})for(String page:new String[]{"startup","recovery","email","password"}){
            motion(enabled);Intent intent=new Intent(context,AccountActivity.class).putExtra("page",page);
            try(var c=Robolectric.buildActivity(AccountActivity.class,intent).create().start().visible()){
                View decor=c.get().getWindow().getDecorView();layout(decor,393,852);PageTransitionHost host=decor.findViewWithTag("client_page_host");assertFalse(host.isTransitioning());c.get().onBackPressed();assertTrue(c.get().isFinishing());assertEquals(-1,shadowOf(c.get()).getPendingTransitionExitAnimationResourceId());
            }
        }
    }
    @Test public void everyNativeSecondaryActivityLeavesClosingAnimationToTheSystem(){
        for(Class<? extends ClientActivity> type:java.util.List.of(AboutActivity.class,AccountActivity.class,MembershipActivity.class,RoutesActivity.class,MessageCenterActivity.class,AnnouncementsActivity.class,SupportChatActivity.class,ThemeSettingsActivity.class)){
            motion(true);try(var c=Robolectric.buildActivity(type).create().start()){
                int style=c.get().getWindow().getAttributes().windowAnimations;c.get().finish();assertEquals(type.getSimpleName(),style,c.get().getWindow().getAttributes().windowAnimations);assertEquals(-1,shadowOf(c.get()).getPendingTransitionEnterAnimationResourceId());assertEquals(-1,shadowOf(c.get()).getPendingTransitionExitAnimationResourceId());
            }
        }
        for(boolean enabled:new boolean[]{true,false})try(var c=Robolectric.buildActivity(RefreshPage.class).create().start()){
            motion(enabled);int style=c.get().getWindow().getAttributes().windowAnimations;c.get().finish();assertEquals(style,c.get().getWindow().getAttributes().windowAnimations);
        }
    }
    public static class RefreshPage extends ClientActivity {
        final AtomicInteger requests=new AtomicInteger();
        @Override public void onCreate(Bundle b){super.onCreate(b);page("线路列表");content.addView(label("香港 · 推荐线路",16,ThemePalette.current().text,true));content.addView(new View(this),new LinearLayout.LayoutParams(-1,1800));pullToRefresh(requests::incrementAndGet);}
    }
    private void touch(View view,int action,float y){long t=SystemClock.uptimeMillis();MotionEvent e=MotionEvent.obtain(t,t,action,100,y,0);view.dispatchTouchEvent(e);e.recycle();}
    @Test public void refreshPagesHaveDampedTopAndBottomEdgesKeepHeaderFixedAndRefreshOnlyOnRelease()throws Exception{
        motion(true);try(var c=Robolectric.buildActivity(RefreshPage.class).create().start().visible()){
            RefreshPage a=c.get();View decor=a.getWindow().getDecorView();layout(decor,393,852);ElasticScrollView scroll=(ElasticScrollView)a.content.getParent();PullRefreshLayout pull=(PullRefreshLayout)scroll.getParent();View heading=decor.findViewWithTag("page_title");int[] before=new int[2];heading.getLocationOnScreen(before);
            touch(pull,MotionEvent.ACTION_DOWN,180);touch(pull,MotionEvent.ACTION_MOVE,340);float first=a.content.getTranslationY();touch(pull,MotionEvent.ACTION_MOVE,500);float second=a.content.getTranslationY();assertTrue(first>0);assertTrue(second>first);assertTrue(second-first<first);assertTrue(second<66);int[] during=new int[2];heading.getLocationOnScreen(during);assertArrayEquals(before,during);assertEquals(0,a.requests.get());capture(decor,"light-refresh-pulled");
            touch(pull,MotionEvent.ACTION_UP,500);assertEquals(1,a.requests.get());assertTrue(pull.isRefreshing());a.finishPullRefresh();shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(500));assertEquals(0,a.content.getTranslationY(),.01f);
            scroll.scrollTo(0,3000);touch(pull,MotionEvent.ACTION_DOWN,500);touch(pull,MotionEvent.ACTION_MOVE,220);assertTrue(a.content.getTranslationY()<0);assertTrue(a.content.getTranslationY()>=-80);assertEquals(1,a.requests.get());touch(pull,MotionEvent.ACTION_CANCEL,220);shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(500));assertEquals(0,a.content.getTranslationY(),.01f);
            scroll.scrollTo(0,0);touch(pull,MotionEvent.ACTION_DOWN,180);touch(pull,MotionEvent.ACTION_MOVE,300);touch(pull,MotionEvent.ACTION_CANCEL,300);assertEquals(1,a.requests.get());shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(500));assertEquals(0,a.content.getTranslationY(),.01f);
            motion(false);touch(pull,MotionEvent.ACTION_DOWN,180);touch(pull,MotionEvent.ACTION_MOVE,500);assertEquals(0,a.content.getTranslationY(),0);touch(pull,MotionEvent.ACTION_UP,500);assertEquals(2,a.requests.get());a.finishPullRefresh();
        }
    }
}

