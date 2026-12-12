package cn.xiaoduola.gameboost;

import android.animation.ValueAnimator;
import android.app.Dialog;
import android.content.Context;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.ScrollView;
import android.widget.TextView;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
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
@Config(sdk=35,qualifiers="w393dp-h852dp-mdpi",shadows=AboutPageUiTest.Hub.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class AboutPageUiTest {
    private Context context;
    private static CountDownLatch started,release;
    private static final AtomicInteger requests=new AtomicInteger();
    private static boolean reject;
    private static JSONObject snapshotData;
    @Implements(value=MessageHub.class,isInAndroidSdk=false)
    public static class Hub {
        @Implementation public static synchronized JSONObject snapshot(Context context){return snapshotData;}
        @Implementation public static JSONObject fetch(Context context)throws Exception{
            requests.incrementAndGet();started.countDown();
            if(!release.await(5,TimeUnit.SECONDS))throw new IOException("fixture timeout");
            if(reject)throw new IOException("fixture error");return snapshotData;
        }
    }
    @Before public void reset(){context=RuntimeEnvironment.getApplication();ReflectionHelpers.setStaticField(ValueAnimator.class,"sDurationScale",0f);ReflectionHelpers.setStaticField(AccountClient.class,"cached",new JSONObject());started=new CountDownLatch(1);release=new CountDownLatch(1);requests.set(0);reject=false;snapshotData=new JSONObject();}
    @After public void cleanup(){release.countDown();ReflectionHelpers.setStaticField(ValueAnimator.class,"sDurationScale",1f);}
    private <T extends View>T first(View view,Class<T> type){if(type.isInstance(view))return type.cast(view);if(view instanceof ViewGroup group)for(int i=0;i<group.getChildCount();i++){T found=first(group.getChildAt(i),type);if(found!=null)return found;}return null;}
    private String text(View view){StringBuilder result=new StringBuilder();if(view instanceof TextView label)result.append(label.getText());if(view instanceof ViewGroup group)for(int i=0;i<group.getChildCount();i++)result.append('\n').append(text(group.getChildAt(i)));return result.toString();}
    private TextView find(View view,String text){if(view instanceof TextView label&&text.contentEquals(label.getText()))return label;if(view instanceof ViewGroup group)for(int i=0;i<group.getChildCount();i++){TextView result=find(group.getChildAt(i),text);if(result!=null)return result;}return null;}
    private void layout(View view,int width,int height){view.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(height,View.MeasureSpec.EXACTLY));view.layout(0,0,width,height);view.setAlpha(1);}
    private void write(Bitmap image,String name)throws Exception{String out=System.getProperty("gb.qa.output");if(out!=null)try(var file=new FileOutputStream(new File(out,name+".png"))){image.compress(Bitmap.CompressFormat.PNG,100,file);}}
    private void capture(View view,int width,int height,String name)throws Exception{layout(view,width,height);Bitmap image=Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888);NativeRender.draw(view,new Canvas(image));write(image,name);image.recycle();}
    private void within(View view,int width){if(view.getVisibility()!=View.VISIBLE)return;assertTrue(view.getClass()+" left",view.getLeft()>=-1);assertTrue(view.getClass()+" right",view.getRight()<=width+1);if(view instanceof ViewGroup group)for(int i=0;i<group.getChildCount();i++)within(group.getChildAt(i),view.getWidth());}

    @Test public void brandPlaceholdersAndContributorRenderAcrossAppearancesAndWindowSizes()throws Exception{
        for(String mode:new String[]{"light","dark"})for(int[] size:new int[][]{{393,852,1},{320,640,2},{852,393,1}}){
            RuntimeEnvironment.setQualifiers("w"+size[0]+"dp-h"+size[1]+"dp-mdpi");Configuration config=context.getResources().getConfiguration();config.fontScale=size[2];context.getResources().updateConfiguration(config,null);ThemePalette.appearance(context,mode);
            try(var c=Robolectric.buildActivity(AboutActivity.class).create().start().visible()){
                AboutActivity activity=c.get();View decor=activity.getWindow().getDecorView();String name="about123-"+mode+"-"+size[0]+"x"+size[1]+"-font"+size[2];capture(decor,size[0],size[1],name+"-top");
                assertNull(decor.findViewWithTag("account_bottom_nav"));assertNotNull(decor.findViewWithTag("about_check_update"));assertEquals("v"+BuildConfig.VERSION_NAME,((TextView)decor.findViewWithTag("about_version")).getText().toString());
                String copy=text(decor);assertTrue(copy.contains("哆啦？"));assertTrue(copy.contains("@yanbinlti-glitch"));assertFalse(copy.contains("GPL-3.0"));assertFalse(copy.contains("权限说明"));assertTrue(copy.contains("电报群"));assertTrue(copy.contains("t.me/+5KXb21oFz_QwM2I1"));assertFalse(copy.contains("github.com/yanbinlti-glitch/gameboost"));
                for(int i=0;i<3;i++)assertNotNull(decor.findViewWithTag("about_link_"+i));
                ImageView avatar=decor.findViewWithTag("about_contributor_avatar");Bitmap round=Bitmap.createBitmap(avatar.getWidth(),avatar.getHeight(),Bitmap.Config.ARGB_8888);NativeRender.draw(avatar,new Canvas(round));assertEquals(0,Color.alpha(round.getPixel(0,0)));round.recycle();within(activity.content,activity.content.getWidth());
                ScrollView scroll=first(activity.content.getRootView(),ScrollView.class);scroll.scrollTo(0,activity.content.getHeight());capture(decor,size[0],size[1],name+"-bottom");
                if(size[0]==393){scroll.scrollTo(0,0);int full=activity.content.getHeight()+activity.root.getPaddingTop()+activity.root.getPaddingBottom();capture(decor,393,Math.max(852,full),"about123-"+mode+"-full");}
            }
        }
    }
    @Test public void projectStaysReservedAndExternalLinksRequireConfirmation()throws Exception{
        ThemePalette.appearance(context,"light");
        try(var c=Robolectric.buildActivity(AboutActivity.class).create().start().visible()){
            AboutActivity activity=c.get();View decor=activity.getWindow().getDecorView();layout(decor,393,852);
            String projectUrl="https://github.com/yanbinlti-glitch/gameboost-client";
            decor.findViewWithTag("about_link_0").performClick();
            Dialog projectDialog=ReflectionHelpers.getField(activity,"externalDialog");
            assertTrue(projectDialog.isShowing());
            assertTrue(text(projectDialog.getWindow().getDecorView()).contains(projectUrl));
            assertNull(shadowOf(activity).getNextStartedActivity());
            projectDialog.getWindow().getDecorView().findViewWithTag("about_external_confirm").performClick();
            Intent project=shadowOf(activity).getNextStartedActivity();
            assertEquals(Intent.ACTION_VIEW,project.getAction());
            assertEquals(projectUrl,project.getDataString());
            ReflectionHelpers.callInstanceMethod(activity,"showExternalLink",ReflectionHelpers.ClassParameter.from(String.class,"javascript:alert(1)"));assertNull(ReflectionHelpers.getField(activity,"externalDialog"));
            decor.findViewWithTag("about_link_1").performClick();
            Dialog coreDialog=ReflectionHelpers.getField(activity,"externalDialog");
            assertTrue(coreDialog.isShowing());
            assertTrue(text(coreDialog.getWindow().getDecorView()).contains("https://github.com/yanbinlti-glitch/duola-core"));
            assertNull(shadowOf(activity).getNextStartedActivity());
            coreDialog.getWindow().getDecorView().findViewWithTag("about_external_confirm").performClick();
            Intent core=shadowOf(activity).getNextStartedActivity();
            assertEquals(Intent.ACTION_VIEW,core.getAction());
            assertEquals("https://github.com/yanbinlti-glitch/duola-core",core.getDataString());
            String destination="https://t.me/+5KXb21oFz_QwM2I1";
            decor.findViewWithTag("about_link_2").performClick();
            Dialog dialog=ReflectionHelpers.getField(activity,"externalDialog");assertTrue(dialog.isShowing());assertTrue(text(dialog.getWindow().getDecorView()).contains(destination));assertNull(shadowOf(activity).getNextStartedActivity());
            View modal=dialog.getWindow().getDecorView();modal.measure(View.MeasureSpec.makeMeasureSpec(353,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED));modal.layout(0,0,353,modal.getMeasuredHeight());modal.setAlpha(1);
            Bitmap image=Bitmap.createBitmap(393,852,Bitmap.Config.ARGB_8888);Canvas canvas=new Canvas(image);NativeRender.draw(decor,canvas);canvas.drawColor(0x47000000);canvas.translate(20,(852-modal.getHeight())/2f);NativeRender.draw(modal,canvas);write(image,"about123-telegram-confirmation");image.recycle();
            find(modal,"取消").performClick();assertFalse(dialog.isShowing());assertNull(shadowOf(activity).getNextStartedActivity());
            decor.findViewWithTag("about_link_2").performClick();dialog=ReflectionHelpers.getField(activity,"externalDialog");dialog.getWindow().getDecorView().findViewWithTag("about_external_confirm").performClick();Intent opened=shadowOf(activity).getNextStartedActivity();assertNotNull(opened);assertEquals(Intent.ACTION_VIEW,opened.getAction());assertEquals(destination,opened.getDataString());
            decor.findViewWithTag("about_link_2").performClick();dialog=ReflectionHelpers.getField(activity,"externalDialog");c.stop().destroy();assertFalse(dialog.isShowing());
        }
    }
    @Test public void updateButtonSharesExistingUpdateFlowAndRestoresAfterSuccessOrFailure()throws Exception{
        for(boolean failure:new boolean[]{true,false}){
            reject=failure;started=new CountDownLatch(1);release=new CountDownLatch(1);requests.set(0);
            try(var c=Robolectric.buildActivity(AboutActivity.class).create().start().visible()){
                AboutActivity activity=c.get();View button=activity.content.findViewWithTag("about_check_update");button.performClick();assertTrue("request must mark the page busy",activity.busy);assertEquals(View.VISIBLE,activity.root.findViewWithTag("about_check_progress").getVisibility());assertFalse("request must disable its button",button.isEnabled());assertTrue("label stays stable",text(button).contains("检查更新"));assertEquals("正在检查更新",button.getContentDescription());assertNotNull(button.findViewWithTag("about_check_spinner"));assertTrue("existing fetch must be dispatched",started.await(2,TimeUnit.SECONDS));button.performClick();assertEquals(1,requests.get());
                release.countDown();activity.worker.submit(()->{}).get(3,TimeUnit.SECONDS);shadowOf(Looper.getMainLooper()).idle();assertFalse(activity.busy);assertEquals(View.GONE,activity.root.findViewWithTag("about_check_progress").getVisibility());assertTrue(button.isEnabled());assertTrue(text(button).contains("检查更新"));if(failure)assertEquals("检查失败，请稍后重试",org.robolectric.shadows.ShadowToast.getTextOfLatestToast());else{AppUpdateController updates=ReflectionHelpers.getField(activity,"updates");Dialog result=ReflectionHelpers.getField(updates,"dialog");assertTrue(result.isShowing());assertTrue(text(result.getWindow().getDecorView()).contains("已是最新版本"));assertNull(result.getWindow().getDecorView().findViewWithTag("popup_artwork_rocket"));}
            }
        }
    }
    private Bitmap buttonFrame(View button){Bitmap image=Bitmap.createBitmap(button.getWidth()+16,button.getHeight()+16,Bitmap.Config.ARGB_8888);Canvas canvas=new Canvas(image);canvas.translate(8,8);NativeRender.draw(button,canvas);return image;}
    @Test public void manualButtonStaysNeutralForNewReleaseUntilTheUserChecks()throws Exception{
        for(String mode:new String[]{"light","dark"}){
            ThemePalette.appearance(context,mode);snapshotData=new JSONObject();started=new CountDownLatch(1);release=new CountDownLatch(1);requests.set(0);
            try(var c=Robolectric.buildActivity(AboutActivity.class).create().start().resume().visible()){
                AboutActivity activity=c.get();View decor=activity.getWindow().getDecorView();capture(decor,393,852,"about150-"+mode+"-manual");View button=decor.findViewWithTag("about_check_update");TextView label=decor.findViewWithTag("about_check_label");AppUpdateController updates=ReflectionHelpers.getField(activity,"updates");
                assertEquals("检查更新",label.getText().toString());assertTrue(label.getTypeface().isBold());assertEquals(44,button.getHeight());assertEquals(20,decor.findViewWithTag("about_check_spinner").getWidth());assertEquals(20,decor.findViewWithTag("about_check_spinner").getHeight());int width=button.getWidth(),height=button.getHeight();Bitmap before=buttonFrame(button);write(before,"about150-"+mode+"-button");
                snapshotData=new JSONObject().put("release",new JSONObject().put("version_code",BuildConfig.VERSION_CODE+1).put("version_name","1.5.1").put("title","新版本可用").put("size",20*1048576).put("changelog","优化界面与使用体验。"));
                c.pause().resume();layout(decor,393,852);Bitmap after=buttonFrame(button);assertEquals(width,button.getWidth());assertEquals(height,button.getHeight());assertEquals("检查更新",label.getText().toString());assertEquals("检查更新",button.getContentDescription());assertTrue("new release must not change manual button pixels",before.sameAs(after));before.recycle();after.recycle();assertFalse(updates.showing());assertEquals(0,requests.get());
                button.performClick();assertTrue(started.await(2,TimeUnit.SECONDS));release.countDown();activity.worker.submit(()->{}).get(3,TimeUnit.SECONDS);shadowOf(Looper.getMainLooper()).idle();assertEquals(1,requests.get());assertTrue(updates.showing());Dialog popup=ReflectionHelpers.getField(updates,"dialog");assertNotNull(popup.getWindow().getDecorView().findViewWithTag("popup_artwork_rocket"));assertEquals("检查更新",label.getText().toString());captureModal(decor,popup,"about150-"+mode+"-manual-result");popup.getWindow().getDecorView().findViewWithTag("popup_later").performClick();assertFalse(updates.showing());assertEquals("检查更新",label.getText().toString());
            }
        }
    }

    @Test public void updateTapReboundsWhileItsIconSpinsAndStopsWhenPausedOrDestroyed()throws Exception{
        ReflectionHelpers.setStaticField(ValueAnimator.class,"sDurationScale",1f);org.robolectric.shadows.ShadowChoreographer.setPaused(true);org.robolectric.shadows.ShadowChoreographer.setFrameDelay(java.time.Duration.ofMillis(16));
        try(var c=Robolectric.buildActivity(AboutActivity.class).create().start().resume().visible()){
            shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(32));
            AboutActivity a=c.get();View decor=a.getWindow().getDecorView();layout(decor,393,852);NativeRender.prepare(decor);((PageTransitionHost)ReflectionHelpers.getField(a,"pageHost")).finishTransition();View button=decor.findViewWithTag("about_check_update"),icon=decor.findViewWithTag("about_check_spinner");int width=button.getWidth();String title=text(button);int[] at=new int[2];button.getLocationOnScreen(at);long start=android.os.SystemClock.uptimeMillis();
            android.view.MotionEvent down=android.view.MotionEvent.obtain(start,start,android.view.MotionEvent.ACTION_DOWN,at[0]+button.getWidth()/2f,at[1]+button.getHeight()/2f,0);a.dispatchTouchEvent(down);down.recycle();java.util.Map<View,View> pressed=ReflectionHelpers.getStaticField(UiMotion.class,"pressed");assertSame("press target",button,pressed.get(decor));for(int i=0;i<8;i++)shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(16));assertTrue("button scale="+button.getScaleX(),button.getScaleX()<1);
            android.view.MotionEvent up=android.view.MotionEvent.obtain(start,android.os.SystemClock.uptimeMillis(),android.view.MotionEvent.ACTION_UP,at[0]+button.getWidth()/2f,at[1]+button.getHeight()/2f,0);a.dispatchTouchEvent(up);up.recycle();shadowOf(Looper.getMainLooper()).idle();assertTrue("native click dispatches the request",started.await(2,TimeUnit.SECONDS));android.animation.ObjectAnimator spin=ReflectionHelpers.getField(a,"checkRotation");assertNotNull(spin);assertTrue("left spinner is running",spin.isRunning());spin.setCurrentPlayTime(225);assertEquals(90f,icon.getRotation(),1f);for(int i=0;i<17;i++)shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(16));assertEquals(1f,button.getScaleX(),.001f);assertEquals(width,button.getWidth());assertEquals(title,text(button));button.performClick();assertEquals(1,requests.get());
            c.pause();assertNull(ReflectionHelpers.getField(a,"checkRotation"));assertEquals(0f,icon.getRotation(),0);c.resume();assertNotNull(ReflectionHelpers.getField(a,"checkRotation"));c.pause().stop().destroy();assertNull(ReflectionHelpers.getField(a,"checkRotation"));release.countDown();
        }finally{release.countDown();org.robolectric.shadows.ShadowChoreographer.setPaused(false);}
    }
    private void captureModal(View background,Dialog dialog,String name)throws Exception{
        View modal=dialog.getWindow().getDecorView();int width=352;modal.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(780,View.MeasureSpec.AT_MOST));modal.layout(0,0,width,modal.getMeasuredHeight());modal.setAlpha(1);
        Bitmap image=Bitmap.createBitmap(393,852,Bitmap.Config.ARGB_8888);Canvas canvas=new Canvas(image);NativeRender.draw(background,canvas);canvas.drawColor(0x47000000);canvas.translate((393-width)/2f,(852-modal.getHeight())/2f);NativeRender.draw(modal,canvas);write(image,name);image.recycle();
    }
    @Test public void manualResultsDistinguishLatestFromTheExistingRocketUpdate()throws Exception{
        for(String mode:new String[]{"light","dark"}){
            ThemePalette.appearance(context,mode);
            try(var c=Robolectric.buildActivity(AboutActivity.class).create().start().visible()){
                AboutActivity activity=c.get();View decor=activity.getWindow().getDecorView();layout(decor,393,852);AppUpdateController updates=ReflectionHelpers.getField(activity,"updates");
                for(long version:new long[]{0,BuildConfig.VERSION_CODE-1,BuildConfig.VERSION_CODE}){
                    updates.manual(version==0?null:new JSONObject().put("version_code",version).put("force_update",true));Dialog latest=ReflectionHelpers.getField(updates,"dialog");assertTrue(latest.isShowing());assertFalse(updates.forced());assertTrue(text(latest.getWindow().getDecorView()).contains("已是最新版本"));
                    updates.manual(new JSONObject().put("version_code",BuildConfig.VERSION_CODE+1));assertSame(latest,ReflectionHelpers.getField(updates,"dialog"));
                    if(version==BuildConfig.VERSION_CODE)captureModal(decor,latest,"update125-latest-"+mode);
                    ((android.app.AlertDialog)latest).getButton(android.app.AlertDialog.BUTTON_POSITIVE).performClick();shadowOf(Looper.getMainLooper()).idle();assertFalse(updates.showing());
                }
                JSONObject next=new JSONObject().put("version_code",BuildConfig.VERSION_CODE+1).put("version_name","1.2.6").put("size",20*1048576).put("changelog","发布说明：\n1. 优化界面交互体验\n2. 改善动画与视觉层次\n3. 修复部分已知问题");updates.manual(next);Dialog update=ReflectionHelpers.getField(updates,"dialog");assertTrue(update instanceof MotionDialog);assertTrue(update.isShowing());View modal=update.getWindow().getDecorView();assertNotNull(modal.findViewWithTag("popup_artwork_rocket"));assertNotNull(find(modal,"立即更新"));assertNotNull(find(modal,"稍后更新"));captureModal(decor,update,"update125-available-"+mode);
                ReflectionHelpers.callInstanceMethod(updates,"showTransfer",ReflectionHelpers.ClassParameter.from(long.class,68L),ReflectionHelpers.ClassParameter.from(long.class,100L),ReflectionHelpers.ClassParameter.from(long.class,4404019L));captureModal(decor,update,"update125-downloading-"+mode);
                modal.findViewWithTag("popup_later").performClick();assertFalse(updates.showing());c.stop().destroy();assertFalse(update.isShowing());
            }
        }
    }
    @Test public void settingsRemovesTheVersionUpdateCardForGuestsAndMembers()throws Exception{
        for(String mode:new String[]{"light","dark"})for(boolean logged:new boolean[]{true,false}){
            ThemePalette.appearance(context,mode);ReflectionHelpers.setStaticField(AccountClient.class,"cached",logged?new JSONObject().put("account",new JSONObject().put("email","fixture@example.com")):new JSONObject());
            try(var c=Robolectric.buildActivity(AccountActivity.class,new Intent(context,AccountActivity.class).putExtra("page","settings")).create().start().visible()){
                View root=c.get().getWindow().getDecorView();capture(root,393,852,"settings124-"+mode+"-"+(logged?"member":"guest"));String content=text(root);assertFalse(content.contains("当前版本"));assertFalse(content.contains("检查更新"));assertTrue(content.contains("主题与外观"));assertTrue(content.contains("日志与诊断"));assertTrue(content.contains("账号与安全"));
            }
        }
    }

}
