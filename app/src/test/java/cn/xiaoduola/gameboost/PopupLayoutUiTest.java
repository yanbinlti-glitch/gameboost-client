package cn.xiaoduola.gameboost;

import android.animation.ValueAnimator;
import android.app.*;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.*;
import android.view.*;
import android.widget.*;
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
public class PopupLayoutUiTest {
    private Context context;
    @Before public void reset(){context=RuntimeEnvironment.getApplication();ReflectionHelpers.setStaticField(ValueAnimator.class,"sDurationScale",0f);ReflectionHelpers.setStaticField(AppUpdateController.class,"installPending",false);}
    @After public void restore(){ReflectionHelpers.setStaticField(ValueAnimator.class,"sDurationScale",1f);ReflectionHelpers.setStaticField(AppUpdateController.class,"active",null);}
    private View layout(AppUpdateController controller,int height){Dialog dialog=ReflectionHelpers.getField(controller,"dialog");View root=dialog.getWindow().getDecorView();int width=dialog.getWindow().getAttributes().width;root.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(height-(height<480?24:64),View.MeasureSpec.AT_MOST));root.layout(0,0,width,root.getMeasuredHeight());NativeRender.prepare(root);return root;}
    private JSONObject release(boolean force)throws Exception{return new JSONObject().put("version_name","1.1.7").put("size",20*1048576).put("force_update",force).put("changelog","更新内容\n优化开屏衔接\n改善输入框层次");}
    private void show(AppUpdateController controller,JSONObject value){ReflectionHelpers.callInstanceMethod(controller,"showUpdate",ReflectionHelpers.ClassParameter.from(JSONObject.class,value));}
    private Bitmap frame(View view){Bitmap image=Bitmap.createBitmap(view.getWidth(),view.getHeight(),Bitmap.Config.ARGB_8888);NativeRender.draw(view,new Canvas(image));return image;}
    @Test public void shortAndLongContentKeepTheSameDialogAndActionGeometry()throws Exception{
        for(boolean update:new boolean[]{false,true})for(int width:new int[]{393,320}){
            RuntimeEnvironment.setQualifiers("w"+width+"dp-h852dp-mdpi");int height=-1;Rect actionBounds=null;
            try(var host=Robolectric.buildActivity(Activity.class).setup()){
                for(String text:new String[]{"简短内容。","长内容，完整正文继续在中间滚动。\n".repeat(80)}){
                    AppUpdateController c=new AppUpdateController(host.get());try{
                        if(update)show(c,release(false).put("title",text.length()<20?"软件更新":"更新标题".repeat(20)).put("changelog",text));
                        else ReflectionHelpers.callInstanceMethod(c,"showAnnouncement",ReflectionHelpers.ClassParameter.from(JSONObject.class,new JSONObject().put("id",-147).put("kind","system").put("title",text.length()<20?"系统公告":"公告标题".repeat(20)).put("body",text)));
                        View root=layout(c,852);View action=root.findViewWithTag(update?"popup_update_action":"popup_acknowledge");Rect bounds=area(root,action);ScrollView notes=root.findViewWithTag("popup_notes_scroll");assertEquals(160,notes.getHeight());assertEquals(update?"版本更新":"系统公告",((TextView)root.findViewWithTag("popup_category")).getText().toString());
                        if(height<0){height=root.getHeight();actionBounds=bounds;}else{assertEquals(height,root.getHeight());assertEquals(actionBounds,bounds);assertTrue(notes.getChildAt(0).getHeight()>notes.getHeight());}
                        saveFrame(root,"popup-fixed147-"+(update?"update":"notice")+"-"+width+"-"+(text.length()<20?"short":"long"));
                    }finally{c.close();}
                }
            }
        }
    }
    @Test public void actualProgressKeepsItsGradientAndSystemNoticesUseTheSpeaker()throws Exception{
        for(String mode:new String[]{"light","dark"}){ThemePalette.appearance(context,mode);try(var host=Robolectric.buildActivity(Activity.class).setup()){
            AppUpdateController update=new AppUpdateController(host.get());try{
                show(update,release(false));View root=layout(update,852);assertNotNull(root.findViewWithTag("popup_artwork_rocket"));assertNotNull(root.findViewWithTag("popup_later"));assertTrue(ReflectionHelpers.getField(update,"dialog") instanceof MotionDialog);
                ReflectionHelpers.callInstanceMethod(update,"showTransfer",ReflectionHelpers.ClassParameter.from(long.class,68L),ReflectionHelpers.ClassParameter.from(long.class,100L),ReflectionHelpers.ClassParameter.from(long.class,4404019L));NativeRender.prepare(root);
                ProgressBar progress=root.findViewWithTag("popup_download_progress");assertEquals(680,progress.getProgress());assertNull("global widget tint must not flatten the blue/mint progress gradient",progress.getProgressTintList());assertEquals("68%",((TextView)root.findViewWithTag("popup_download_percent")).getText().toString());assertTrue(((TextView)root.findViewWithTag("popup_download_status")).getText().toString().contains("4.2"));
            }finally{update.close();}
            AppUpdateController notice=new AppUpdateController(host.get());try{
                JSONObject data=new JSONObject().put("id",-116).put("kind","system").put("title","系统公告").put("body","测试公告");ReflectionHelpers.callInstanceMethod(notice,"showAnnouncement",ReflectionHelpers.ClassParameter.from(JSONObject.class,data));View root=layout(notice,852);assertNotNull(root.findViewWithTag("popup_artwork_megaphone"));assertNull(root.findViewWithTag("popup_artwork_rocket"));root.findViewWithTag("popup_acknowledge").performClick();assertFalse(notice.showing());assertTrue(context.getSharedPreferences("message_hub",0).getBoolean("closed_-116",false));
            }finally{notice.close();}
        }}
    }
    @Test public void compactUpdateKeepsFixedCategoryAndStableControlsWhileDownloading()throws Exception{
        for(String mode:new String[]{"light","dark"}){
            ThemePalette.appearance(context,mode);
            try(var host=Robolectric.buildActivity(Activity.class).setup()){
                AppUpdateController update=new AppUpdateController(host.get());try{
                    show(update,release(false).put("version_name",BuildConfig.VERSION_NAME).put("title","版本更新 v"+BuildConfig.VERSION_NAME).put("changelog","优化版本更新与系统公告弹窗展示。\n\n· 固定弹窗分类说明\n· 调整更新弹窗上下间距\n· 保留正文滑动阅读"));
                    View root=layout(update,852);Rect actionBefore=area(root,root.findViewWithTag("popup_update_action"));int height=root.getHeight();
                    assertEquals("版本更新",((TextView)root.findViewWithTag("popup_category")).getText().toString());
                    assertEquals(160,root.findViewWithTag("popup_notes_scroll").getHeight());
                    assertTrue(root.findViewWithTag("popup_update_action").getHeight()>=48);assertTrue(root.findViewWithTag("popup_later").getHeight()>=40);
                    saveFrame(root,"popup149-update-"+mode+"-ready");
                    TextView pause=ReflectionHelpers.getField(update,"cancel");pause.setVisibility(View.VISIBLE);root.findViewWithTag("popup_update_action").setEnabled(false);
                    ReflectionHelpers.callInstanceMethod(update,"showTransfer",ReflectionHelpers.ClassParameter.from(long.class,72L),ReflectionHelpers.ClassParameter.from(long.class,100L),ReflectionHelpers.ClassParameter.from(long.class,1677722L));
                    root=layout(update,852);assertEquals(height,root.getHeight());assertEquals(actionBefore,area(root,root.findViewWithTag("popup_update_action")));assertTrue(pause.getHeight()>=40);
                    saveFrame(root,"popup149-update-"+mode+"-downloading");System.out.println("POPUP149 "+mode+" update_height="+height+" notes_height=160");
                }finally{update.close();}
                AppUpdateController forced=new AppUpdateController(host.get());try{
                    show(forced,release(true).put("title","版本更新"));View root=layout(forced,852);
                    assertEquals("版本更新",((TextView)root.findViewWithTag("popup_category")).getText().toString());assertNull(root.findViewWithTag("popup_later"));assertTrue(forced.forced());
                }finally{forced.close();}
                AppUpdateController notice=new AppUpdateController(host.get());try{
                    ReflectionHelpers.callInstanceMethod(notice,"showAnnouncement",ReflectionHelpers.ClassParameter.from(JSONObject.class,new JSONObject().put("id",-149).put("kind","system").put("title","【小哆啦】欢迎使用！！").put("body","欢迎使用小哆啦加速器。\n\n我们会在这里发布功能调整、维护安排及使用提醒。\n\n公告内容较长时，可在此区域上下滑动查看。\n\n感谢您的理解与支持！")));
                    View root=layout(notice,852);assertEquals("系统公告",((TextView)root.findViewWithTag("popup_category")).getText().toString());saveFrame(root,"popup149-notice-"+mode);System.out.println("POPUP149 "+mode+" notice_height="+root.getHeight());
                }finally{notice.close();}
            }
        }
    }
    @Test public void longNotesAndLargeFontsScrollWithoutLosingTheMandatoryAction()throws Exception{
        RuntimeEnvironment.setQualifiers("w320dp-h640dp-mdpi");Configuration config=context.getResources().getConfiguration();config.fontScale=2f;context.getResources().updateConfiguration(config,null);ThemePalette.appearance(context,"light");
        try(var host=Robolectric.buildActivity(Activity.class).setup()){
            AppUpdateController update=new AppUpdateController(host.get());try{
                show(update,release(true).put("changelog","较长的更新说明，仍可滚动阅读。\n".repeat(40)));View root=layout(update,640);assertTrue(root.getHeight()<=576);assertNull(root.findViewWithTag("popup_later"));assertTrue(update.forced());
                ScrollView notes=root.findViewWithTag("popup_notes_scroll");assertTrue(notes.getHeight()<root.getHeight());assertTrue(notes.getChildAt(0).getHeight()>notes.getHeight());ViewGroup viewport=root.findViewWithTag("popup_notes_viewport");assertTrue(viewport.getClipChildren());Rect area=new Rect(0,0,viewport.getWidth(),viewport.getHeight());((ViewGroup)root).offsetDescendantRectToMyCoords(viewport,area);Bitmap before=frame(root);notes.scrollTo(0,notes.getChildAt(0).getHeight());assertTrue(notes.getScrollY()>0);Bitmap after=frame(root);for(int y=0;y<area.top;y++)for(int x=0;x<root.getWidth();x++)assertEquals("scrolling long notes must not paint over the artwork or title",before.getPixel(x,y),after.getPixel(x,y));before.recycle();after.recycle();
                ScrollView outer=root.findViewWithTag("popup_outer_scroll");outer.scrollTo(0,outer.getChildAt(0).getHeight());View action=root.findViewWithTag("popup_update_action");
                // The headless dialog has no compositor visibility. Check its measured viewport.
                Rect shown=new Rect(0,0,action.getWidth(),action.getHeight());((ViewGroup)root).offsetDescendantRectToMyCoords(action,shown);assertTrue(shown.top>=0);assertTrue(shown.bottom<=root.getHeight());assertTrue(shown.left>=0);assertTrue(shown.right<=root.getWidth());assertEquals(action.getHeight(),shown.height());assertTrue(action.getHeight()>=48);
            }finally{update.close();}
        }
    }
    private void advance(long millis){for(long remaining=millis;remaining>0;remaining-=Math.min(16,remaining))org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(Math.min(16,remaining)));}
    @Test public void rocketDialogKeepsExistingMotionAndHostCloseRemovesItImmediately()throws Exception{
        ReflectionHelpers.setStaticField(ValueAnimator.class,"sDurationScale",1f);org.robolectric.shadows.ShadowChoreographer.setPaused(true);org.robolectric.shadows.ShadowChoreographer.setFrameDelay(java.time.Duration.ofMillis(16));
        try(var host=Robolectric.buildActivity(Activity.class).setup()){
            AppUpdateController update=new AppUpdateController(host.get());try{
                show(update,release(false));Dialog dialog=ReflectionHelpers.getField(update,"dialog");View decor=dialog.getWindow().getDecorView();assertTrue(dialog instanceof MotionDialog);assertEquals(1f,decor.getAlpha(),.001f);assertEquals(R.style.GameBoost_DialogMotion,dialog.getWindow().getAttributes().windowAnimations);
                layout(update,852);advance(260);assertEquals(1,decor.getAlpha(),.001f);assertEquals(1,decor.getScaleX(),.001f);assertNotNull(decor.findViewWithTag("popup_artwork_rocket"));
                dialog.dismiss();advance(200);assertFalse(update.showing());
            }finally{update.close();}
            AppUpdateController next=new AppUpdateController(host.get());show(next,release(false));assertTrue(next.showing());next.close();assertFalse(next.showing());
        }finally{org.robolectric.shadows.ShadowChoreographer.setPaused(false);}
    }
    @Test public void landscapeDownloadKeepsPrimaryActionInsideTheWindow()throws Exception{
        RuntimeEnvironment.setQualifiers("w852dp-h393dp-mdpi");Configuration config=context.getResources().getConfiguration();config.fontScale=2f;context.getResources().updateConfiguration(config,null);
        try(var host=Robolectric.buildActivity(Activity.class).setup()){
            AppUpdateController update=new AppUpdateController(host.get());try{
                show(update,release(false).put("changelog","优化动画与界面。\n".repeat(30)));ReflectionHelpers.callInstanceMethod(update,"showTransfer",ReflectionHelpers.ClassParameter.from(long.class,68L),ReflectionHelpers.ClassParameter.from(long.class,100L),ReflectionHelpers.ClassParameter.from(long.class,4404019L));
                View root=layout(update,393);ScrollView outer=root.findViewWithTag("popup_outer_scroll");outer.scrollTo(0,outer.getChildAt(0).getHeight());View action=root.findViewWithTag("popup_update_action");Rect area=new Rect(0,0,action.getWidth(),action.getHeight());((ViewGroup)root).offsetDescendantRectToMyCoords(action,area);assertTrue(area.top>=0);assertTrue(area.bottom<=root.getHeight());assertTrue(area.right<=root.getWidth());assertTrue(area.left>=0);
            }finally{update.close();}
        }
    }

    private Rect area(View root,View child){Rect bounds=new Rect(0,0,child.getWidth(),child.getHeight());((ViewGroup)root).offsetDescendantRectToMyCoords(child,bounds);return bounds;}
    private void pointer(View root,long down,int action,float x,float y){MotionEvent event=MotionEvent.obtain(down,android.os.SystemClock.uptimeMillis(),action,x,y,0);root.dispatchTouchEvent(event);event.recycle();}
    private void drag(View root,Rect bounds,boolean upward){
        long down=android.os.SystemClock.uptimeMillis();float start=upward?bounds.bottom-14:bounds.top+14,end=upward?bounds.top+18:bounds.bottom-18;
        pointer(root,down,MotionEvent.ACTION_DOWN,bounds.centerX(),start);
        for(int i=1;i<=8;i++){advance(16);pointer(root,down,MotionEvent.ACTION_MOVE,bounds.centerX(),start+(end-start)*i/8f);}
        advance(16);pointer(root,down,MotionEvent.ACTION_UP,bounds.centerX(),end);
    }
    private void saveFrame(View root,String name)throws Exception{String dir=System.getProperty("gb.qa.output");if(dir==null)return;Bitmap image=frame(root);try(var out=new java.io.FileOutputStream(new java.io.File(dir,name+".png"))){image.compress(Bitmap.CompressFormat.PNG,100,out);}image.recycle();}
    @Test public void realNotesDragsAndNativeFlingStayInsideTheFixedDialog()throws Exception{
        for(String mode:new String[]{"light","dark"})for(boolean update:new boolean[]{false,true})for(boolean motion:new boolean[]{false,true}){
            ThemePalette.appearance(context,mode);ReflectionHelpers.setStaticField(ValueAnimator.class,"sDurationScale",motion?1f:0f);
            try(var host=Robolectric.buildActivity(Activity.class).setup()){
                AppUpdateController controller=new AppUpdateController(host.get());try{
                    String body="长公告正文，仅中间内容区域滚动。\n".repeat(45)+"公告结束。";
                    if(update)show(controller,release(false).put("changelog",body));else ReflectionHelpers.callInstanceMethod(controller,"showAnnouncement",ReflectionHelpers.ClassParameter.from(JSONObject.class,new JSONObject().put("id",-146).put("title","长公告阅读").put("kind","system").put("body",body)));
                    View root=layout(controller,852);ScrollView notes=root.findViewWithTag("popup_notes_scroll"),outer=root.findViewWithTag("popup_outer_scroll");View card=root.findViewWithTag("popup_card"),title=root.findViewWithTag("popup_title"),action=root.findViewWithTag(update?"popup_update_action":"popup_acknowledge");
                    Rect titleBefore=area(root,title),actionBefore=area(root,action);int height=root.getHeight();
                    if(!update&&motion)saveFrame(root,"popup-scroll146-"+mode+"-start");
                    drag(root,area(root,notes),true);int released=notes.getScrollY();
                    assertTrue(mode+" update="+update+" motion="+motion+": dragging the visible notes must scroll their text",released>20);
                    advance(64);notes.computeScroll();assertTrue("release keeps native inertial scrolling",notes.getScrollY()>released);
                    assertEquals(0,outer.getScrollY());assertEquals(1,card.getScaleY(),.001f);assertEquals(0,card.getTranslationY(),.001f);assertEquals(titleBefore,area(root,title));assertEquals(actionBefore,area(root,action));assertEquals(height,root.getHeight());
                    if(!update&&motion)saveFrame(root,"popup-scroll146-"+mode+"-scrolled");
                }finally{controller.close();}
            }
        }
    }
    @Test public void notesEdgeSpringDoesNotStretchTheTitleOrAcknowledgeButton()throws Exception{
        ReflectionHelpers.setStaticField(ValueAnimator.class,"sDurationScale",1f);
        try(var host=Robolectric.buildActivity(Activity.class).setup()){
            AppUpdateController controller=new AppUpdateController(host.get());try{
                ReflectionHelpers.callInstanceMethod(controller,"showAnnouncement",ReflectionHelpers.ClassParameter.from(JSONObject.class,new JSONObject().put("id",-147).put("title","正文边缘回弹").put("kind","system").put("body","很长的公告内容。\n".repeat(45))));
                View root=layout(controller,852);ScrollView notes=root.findViewWithTag("popup_notes_scroll");View text=notes.getChildAt(0),card=root.findViewWithTag("popup_card");Rect bounds=area(root,notes),clip=area(root,root.findViewWithTag("popup_notes_viewport"));Bitmap before=frame(root);
                long down=android.os.SystemClock.uptimeMillis();pointer(root,down,MotionEvent.ACTION_DOWN,bounds.centerX(),bounds.top+16);advance(16);pointer(root,down,MotionEvent.ACTION_MOVE,bounds.centerX(),bounds.top+75);
                assertTrue("the notes keep the existing slight edge spring",text.getScaleY()>1);assertEquals(1,card.getScaleY(),.001f);assertEquals(0,card.getTranslationY(),.001f);
                Bitmap pulled=frame(root);for(int y=0;y<root.getHeight();y++)if(y<clip.top||y>=clip.bottom)for(int x=0;x<root.getWidth();x++)assertEquals("notes cannot paint over the fixed title or action at "+x+","+y+" clip="+clip,before.getPixel(x,y),pulled.getPixel(x,y));before.recycle();pulled.recycle();
                pointer(root,down,MotionEvent.ACTION_CANCEL,bounds.centerX(),bounds.top+75);advance(450);assertEquals(1,text.getScaleY(),.001f);assertEquals(0,text.getTranslationY(),.001f);
                root.findViewWithTag("popup_acknowledge").performClick();advance(250);assertFalse(controller.showing());
            }finally{controller.close();}
        }
    }

    @Test public void updateButtonsStaySideBySideInEveryTransferState()throws Exception{
        for(String mode:new String[]{"light","dark"})for(int width:new int[]{320,393}){
            ThemePalette.appearance(context,mode);RuntimeEnvironment.setQualifiers("w"+width+"dp-h852dp-mdpi");
            try(var host=Robolectric.buildActivity(Activity.class).setup()){
                AppUpdateController c=new AppUpdateController(host.get());try{
                    show(c,release(false));View root=layout(c,852);TextView left=root.findViewWithTag("popup_update_action"),right=root.findViewWithTag("popup_later");
                    Rect first=area(root,left),second=area(root,right);int height=root.getHeight();assertEquals(first.top,second.top);assertEquals(first.height(),second.height());assertTrue(Math.abs(first.width()-second.width())<=1);assertEquals(12,second.left-first.right);assertTrue(first.height()>=48);assertEquals(ThemePalette.current().accent,right.getCurrentTextColor());assertEquals(ThemePalette.current().onAccent,left.getCurrentTextColor());
                    String[] captions={"稍后更新","暂停下载","暂停中…","继续下载","继续下载","稍后更新"};
                    int index=0;for(AppUpdateController.DownloadState state:AppUpdateController.DownloadState.values()){
                        ReflectionHelpers.callInstanceMethod(c,"setDownloadState",ReflectionHelpers.ClassParameter.from(AppUpdateController.DownloadState.class,state));root=layout(c,852);
                        assertEquals(captions[index++],right.getText().toString());assertEquals(state==AppUpdateController.DownloadState.READY||state==AppUpdateController.DownloadState.VERIFIED?ThemePalette.current().accent:0xFF654B16,right.getCurrentTextColor());assertEquals(first,area(root,left));assertEquals(second,area(root,right));assertEquals(height,root.getHeight());assertEquals(state!=AppUpdateController.DownloadState.PAUSING,right.isEnabled());assertNull(root.findViewWithTag("popup_browser_fallback"));
                        if(width==393)saveFrame(root,"update153-"+mode+"-"+state.name().toLowerCase(java.util.Locale.ROOT));
                    }
                    ReflectionHelpers.callInstanceMethod(c,"showTransfer",ReflectionHelpers.ClassParameter.from(long.class,7L),ReflectionHelpers.ClassParameter.from(long.class,100L),ReflectionHelpers.ClassParameter.from(long.class,10240L));assertTrue(((TextView)root.findViewWithTag("popup_download_status")).getText().toString().contains("10.0 KiB/s"));
                }finally{c.close();}
            }
        }
    }
    private void awaitState(AppUpdateController c,AppUpdateController.DownloadState expected)throws Exception{
        long until=System.nanoTime()+java.util.concurrent.TimeUnit.SECONDS.toNanos(8);
        while(System.nanoTime()<until){org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();if(ReflectionHelpers.getField(c,"downloadState")==expected)return;Thread.sleep(10);}
        assertEquals(expected,ReflectionHelpers.getField(c,"downloadState"));
    }
    @Test public void secondaryButtonPausesAndResumesTheActualDownloadTask()throws Exception{
        ApkDownloadResilienceTest fixture=new ApkDownloadResilienceTest();fixture.setup();ApkDownloadResilienceTest.Server server=fixture.new Server();server.pause=true;
        java.util.concurrent.atomic.AtomicInteger created=new java.util.concurrent.atomic.AtomicInteger();
        try(var host=Robolectric.buildActivity(Activity.class).setup()){
            AppUpdateController c=new AppUpdateController(host.get(),()->{created.incrementAndGet();return new ApkDownload(context,server);});try{
                show(c,fixture.info);View root=layout(c,852);TextView left=root.findViewWithTag("popup_update_action"),right=root.findViewWithTag("popup_later");left.performClick();assertEquals("暂停下载",right.getText().toString());assertFalse(left.isEnabled());right.performClick();awaitState(c,AppUpdateController.DownloadState.PAUSED);assertEquals("继续下载",right.getText().toString());
                right.performClick();assertEquals(2,created.get());assertEquals("暂停下载",right.getText().toString());right.performClick();awaitState(c,AppUpdateController.DownloadState.PAUSED);
                assertEquals("继续下载",right.getText().toString());assertTrue(((TextView)root.findViewWithTag("popup_download_status")).getText().toString().startsWith("已暂停"));
            }finally{c.close();}
        }
    }

}
