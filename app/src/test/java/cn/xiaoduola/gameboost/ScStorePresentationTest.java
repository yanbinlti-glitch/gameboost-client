package cn.xiaoduola.gameboost;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.*;
import android.graphics.drawable.ColorDrawable;
import android.os.Looper;
import android.view.*;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.*;
import java.io.*;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.shadows.ShadowWebView;
import org.robolectric.util.ReflectionHelpers;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35,qualifiers="w393dp-h852dp-mdpi",shadows={ScStorePresentationTest.VisualWeb.class,ScStorePresentationTest.Worker.class})
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class ScStorePresentationTest {
    record Paint(WebView view,long id,WebView.VisualStateCallback callback){void complete(){callback.onComplete(id);}}
    private static final List<Paint> paints=new ArrayList<>();
    @Implements(WebView.class)
    public static class VisualWeb extends ShadowWebView {
        @org.robolectric.annotation.RealObject private WebView view;
        @Implementation protected boolean setFrame(int left,int top,int right,int bottom){return org.robolectric.shadow.api.Shadow.directlyOn(view,View.class,"setFrame",ReflectionHelpers.ClassParameter.from(int.class,left),ReflectionHelpers.ClassParameter.from(int.class,top),ReflectionHelpers.ClassParameter.from(int.class,right),ReflectionHelpers.ClassParameter.from(int.class,bottom));}
        @Implementation protected void onMeasure(int width,int height){org.robolectric.shadow.api.Shadow.directlyOn(view,View.class,"onMeasure",ReflectionHelpers.ClassParameter.from(int.class,width),ReflectionHelpers.ClassParameter.from(int.class,height));}
        @Implementation protected void postVisualStateCallback(long id,WebView.VisualStateCallback callback){paints.add(new Paint(view,id,callback));}
    }
    // Robolectric has no Chromium ServiceWorker provider. This fixture records its network-load gate.
    @Implements(android.webkit.ServiceWorkerController.class)
    public static class Worker {
        private static final WorkerSettings settings=new WorkerSettings();
        private static final android.webkit.ServiceWorkerController controller=new android.webkit.ServiceWorkerController(){
            public android.webkit.ServiceWorkerWebSettings getServiceWorkerWebSettings(){return settings;}
            public void setServiceWorkerClient(android.webkit.ServiceWorkerClient client){}
        };
        @Implementation protected static android.webkit.ServiceWorkerController getInstance(){return controller;}
    }
    static final class WorkerSettings extends android.webkit.ServiceWorkerWebSettings {
        int cache;boolean content,file,blocked=true;
        public void setCacheMode(int value){cache=value;}public int getCacheMode(){return cache;}
        public void setAllowContentAccess(boolean value){content=value;}public boolean getAllowContentAccess(){return content;}
        public void setAllowFileAccess(boolean value){file=value;}public boolean getAllowFileAccess(){return file;}
        public void setBlockNetworkLoads(boolean value){blocked=value;}public boolean getBlockNetworkLoads(){return blocked;}
    }
    private Context context;
    @Before public void setup(){context=RuntimeEnvironment.getApplication();AppearanceSettings.reset(context);ThemePalette.appearance(context,"light");ReflectionHelpers.setStaticField(ValueAnimator.class,"sDurationScale",0f);paints.clear();}
    @After public void cleanup(){ReflectionHelpers.setStaticField(ValueAnimator.class,"sDurationScale",1f);}
    private void settle(){Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(20));}
    private void layout(View view,int width,int height){settle();view.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(height,View.MeasureSpec.EXACTLY));view.layout(0,0,width,height);view.setAlpha(1);NativeRender.prepare(view);}
    private void write(Bitmap image,String name)throws Exception{String out=System.getProperty("gb.qa.output");if(out!=null)try(var file=new FileOutputStream(new File(out,name+".png"))){image.compress(Bitmap.CompressFormat.PNG,100,file);}image.recycle();}
    private void capture(Activity host,String name,int width,int height)throws Exception{View decor=host.getWindow().getDecorView();layout(decor,width,height);Bitmap image=Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888);NativeRender.draw(decor,new Canvas(image));write(image,name);}
    private void captureDialog(Activity host,ScStoreDialog dialog,String name)throws Exception{View page=host.getWindow().getDecorView();layout(page,393,852);View modal=dialog.getWindow().getDecorView();int width=dialog.getWindow().getAttributes().width;modal.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(780,View.MeasureSpec.AT_MOST));modal.layout(0,0,width,modal.getMeasuredHeight());modal.setAlpha(1);Bitmap image=Bitmap.createBitmap(393,852,Bitmap.Config.ARGB_8888);Canvas canvas=new Canvas(image);canvas.drawColor(ThemePalette.current().bg);NativeRender.draw(page,canvas);canvas.drawColor(0x47000000);canvas.translate((393-width)/2f,(852-modal.getHeight())/2f);NativeRender.draw(modal,canvas);write(image,name);}
    private WebView load(ScStoreActivity a){((android.os.Handler)ReflectionHelpers.getField(a,"handler")).removeCallbacksAndMessages(null);ReflectionHelpers.setField(a,"ready",true);ReflectionHelpers.callInstanceMethod(a,"displayNetwork");ReflectionHelpers.callInstanceMethod(a,"loadStore");return ReflectionHelpers.getField(a,"browser");}
    private View loading(ScStoreActivity a){return a.getWindow().getDecorView().findViewWithTag("sc_store_loading");}
    private WebViewClient client(WebView view){return view.getWebViewClient();}
    private Paint commit(WebView view,String url){client(view).onPageStarted(view,url,null);client(view).onPageCommitVisible(view,url);return paints.get(paints.size()-1);}
    private View toggle(ScStoreActivity a){return a.getWindow().getDecorView().findViewWithTag("sc_store_fullscreen");}
    private boolean descends(View view,View ancestor){for(View current=view;current!=null;current=current.getParent() instanceof View parent?parent:null)if(current==ancestor)return true;return false;}

    @Test public void connectionNoticeUsesFloatingThemeCardAndKeepsActions()throws Exception{
        for(String mode:new String[]{"light","dark"}){
            ThemePalette.appearance(context,mode);
            try(var controller=Robolectric.buildActivity(MainActivity.class,new android.content.Intent(context,MainActivity.class).putExtra("tab",2)).setup().visible()){
                Activity a=controller.get();ScStoreDialog dialog=new ScStoreDialog(a);dialog.display(ScStoreDialog.Mark.SUCCESS,"连接成功","已连接 🇮🇩 印度尼西亚");dialog.show();captureDialog(a,dialog,"sc134-connected-"+mode);assertNotNull(dialog.getWindow().getDecorView().findViewWithTag("sc_store_connected_route"));assertEquals(.28f,dialog.getWindow().getAttributes().dimAmount,.001f);dialog.dismissImmediately();
                AtomicInteger cancel=new AtomicInteger(),confirm=new AtomicInteger();dialog=new ScStoreDialog(a);dialog.display(ScStoreDialog.Mark.NONE,"商店访问受限","是否清除登录数据？",new ScStoreDialog.Action("不必",cancel::incrementAndGet),new ScStoreDialog.Action("确认",confirm::incrementAndGet));dialog.show();ArrayList<View> buttons=new ArrayList<>();dialog.getWindow().getDecorView().findViewsWithText(buttons,"不必",View.FIND_VIEWS_WITH_TEXT);buttons.get(0).performClick();assertEquals(1,cancel.get());assertEquals(0,confirm.get());dialog.dismissImmediately();
            }
        }
    }
    @Test public void loadingCoverWaitsForFirstPaintAndRejectsOldNavigationAndDestroyedViews()throws Exception{
        try(var controller=Robolectric.buildActivity(ScStoreActivity.class).setup().visible()){
            ScStoreActivity a=controller.get();WebView view=load(a);assertEquals(ThemePalette.current().bg,Shadows.shadowOf(view).getBackgroundColor());assertEquals(View.OVER_SCROLL_NEVER,view.getOverScrollMode());assertEquals(View.VISIBLE,loading(a).getVisibility());assertEquals(ScStorePage.HOME,Shadows.shadowOf(view).getLastLoadedUrl());
            Paint first=commit(view,ScStorePage.HOME);assertEquals(View.VISIBLE,loading(a).getVisibility());String next="https://store.supercell.com/clashofclans";client(view).onPageStarted(view,next,null);first.complete();assertEquals(View.VISIBLE,loading(a).getVisibility());client(view).onPageCommitVisible(view,next);Paint current=paints.get(paints.size()-1);current.complete();assertEquals(View.GONE,loading(a).getVisibility());
            ReflectionHelpers.callInstanceMethod(a,"pauseBrowser");WebView replacement=load(a);current.complete();assertEquals(View.VISIBLE,loading(a).getVisibility());Paint pending=commit(replacement,ScStorePage.HOME);ReflectionHelpers.callInstanceMethod(a,"connectionLost");pending.complete();assertEquals(View.VISIBLE,loading(a).getVisibility());assertNull(ReflectionHelpers.getField(a,"browser"));assertTrue(android.webkit.ServiceWorkerController.getInstance().getServiceWorkerWebSettings().getBlockNetworkLoads());
        }
    }
    @Test public void bottomFullscreenSwitchFloatsOverTheSameBrowser()throws Exception{
        for(String mode:new String[]{"light","dark"})for(int[] size:new int[][]{{393,852},{852,393},{320,640}}){
            RuntimeEnvironment.setQualifiers("w"+size[0]+"dp-h"+size[1]+"dp-mdpi");ThemePalette.appearance(context,mode);
            try(var controller=Robolectric.buildActivity(ScStoreActivity.class).setup().visible()){
                ScStoreActivity a=controller.get();WebView view=load(a);capture(a,"sc134-loading-"+mode+"-"+size[0],size[0],size[1]);View switcher=toggle(a),bottom=a.getWindow().getDecorView().findViewWithTag("sc_store_bottom_controls");assertTrue(descends(switcher,bottom));int[] browserAt=new int[2],buttonAt=new int[2];view.getLocationOnScreen(browserAt);switcher.getLocationOnScreen(buttonAt);assertTrue(buttonAt[1]>browserAt[1]);assertTrue(buttonAt[1]+switcher.getHeight()<browserAt[1]+view.getHeight());assertSame(view.getParent(),bottom.getParent());assertTrue(switcher.getHeight()>=48);switcher.performClick();capture(a,"sc134-fullscreen-"+mode+"-"+size[0],size[0],size[1]);assertEquals("退出全屏",switcher.getContentDescription());assertSame(view,ReflectionHelpers.getField(a,"browser"));assertEquals(ScStorePage.HOME,Shadows.shadowOf(view).getLastLoadedUrl());((StoreDockLayout)bottom).restore(false);switcher.performClick();assertEquals("全屏浏览",switcher.getContentDescription());assertSame(view,ReflectionHelpers.getField(a,"browser"));
            }
        }
    }
    @Test public void mergedBottomLocationAndAppToolbarStayAlignedAcrossSizes()throws Exception{
        for(String mode:new String[]{"light","dark"})for(int[] size:new int[][]{{393,852,1},{320,640,2},{852,393,1}}){
            RuntimeEnvironment.setQualifiers("w"+size[0]+"dp-h"+size[1]+"dp-mdpi");Configuration config=new Configuration(context.getResources().getConfiguration());config.fontScale=size[2];context.getResources().updateConfiguration(config,null);ThemePalette.appearance(context,mode);
            try(var controller=Robolectric.buildActivity(ScStoreActivity.class).setup().visible()){
                ScStoreActivity a=controller.get();WebView page=load(a);View decor=a.getWindow().getDecorView();layout(decor,size[0],size[1]);ViewGroup card=decor.findViewWithTag("sc_store_address");View header=decor.findViewWithTag("sc_store_header"),bottom=decor.findViewWithTag("sc_store_bottom_controls");TextView title=decor.findViewWithTag("page_title"),domain=ReflectionHelpers.getField(a,"domain"),network=ReflectionHelpers.getField(a,"networkLabel");View back=decor.findViewWithTag("floating_back");
                assertTrue(descends(card,bottom));assertTrue(descends(toggle(a),card));assertTrue(descends(domain,card));assertTrue(descends(network,card));assertFalse(descends(card,header));assertFalse(title.getIncludeFontPadding());assertTrue(title.getTypeface().isBold());
                int[] b=new int[2],t=new int[2];back.getLocationOnScreen(b);title.getLocationOnScreen(t);assertEquals(b[1]+back.getHeight()/2f,t[1]+title.getHeight()/2f,.5f);assertEquals(10,t[0]-b[0]-back.getWidth());assertEquals(48,back.getWidth());assertEquals(48,back.getHeight());assertEquals(44,back.findViewWithTag("floating_back_surface").getWidth());
                assertTrue(toggle(a).getRight()<=card.getWidth()-card.getPaddingRight());assertTrue(toggle(a).getWidth()>=48);assertEquals(0,network.getLayout().getEllipsisCount(0));assertTrue(domain.getWidth()>0);assertTrue(network.getWidth()>0);assertEquals(android.text.TextUtils.TruncateAt.MIDDLE,domain.getEllipsize());capture(a,"sc135-merged-"+mode+"-"+size[0]+"-font"+size[2],size[0],size[1]);
                toggle(a).performClick();layout(decor,size[0],size[1]);assertEquals(View.INVISIBLE,card.getVisibility());assertEquals(View.VISIBLE,decor.findViewWithTag("sc_store_dock_peek").getVisibility());assertEquals(View.VISIBLE,domain.getVisibility());assertSame(page,ReflectionHelpers.getField(a,"browser"));assertEquals("退出全屏",toggle(a).getContentDescription());capture(a,"sc135-fullscreen-"+mode+"-"+size[0]+"-font"+size[2],size[0],size[1]);
                ((StoreDockLayout)bottom).restore(false);toggle(a).performClick();ReflectionHelpers.setField(a,"resetOffered",true);ReflectionHelpers.callInstanceMethod(a,"updateResetButton");layout(decor,size[0],size[1]);back.getLocationOnScreen(b);title.getLocationOnScreen(t);assertEquals(b[1]+back.getHeight()/2f,t[1]+title.getHeight()/2f,.5f);assertTrue(title.getWidth()>0);assertSame(page,ReflectionHelpers.getField(a,"browser"));
            }
        }
    }
    @Test public void mergedBottomLocationStillUpdatesWithNavigationAndConnectionStatus(){
        try(var controller=Robolectric.buildActivity(ScStoreActivity.class).setup().visible()){
            ScStoreActivity a=controller.get();WebView page=load(a);ViewGroup card=a.getWindow().getDecorView().findViewWithTag("sc_store_address");TextView domain=ReflectionHelpers.getField(a,"domain"),network=ReflectionHelpers.getField(a,"networkLabel");client(page).onPageStarted(page,"https://accounts.supercell.com/login",null);assertEquals("accounts.supercell.com",domain.getText().toString());assertEquals("VPN 已连接",network.getText().toString());toggle(a).performClick();assertEquals(View.INVISIBLE,card.getVisibility());ReflectionHelpers.callInstanceMethod(a,"connectionLost");assertEquals("VPN 未连接",network.getText().toString());((StoreDockLayout)card.getParent()).restore(false);assertEquals(View.VISIBLE,card.getVisibility());assertNull(ReflectionHelpers.getField(a,"browser"));
        }
    }
    private StoreDockLayout dock(ScStoreActivity a){return a.getWindow().getDecorView().findViewWithTag("sc_store_bottom_controls");}
    private void event(ScStoreActivity a,long start,long at,int action,float x,float y){MotionEvent event=MotionEvent.obtain(start,at,action,x,y,0);a.dispatchTouchEvent(event);event.recycle();}
    private int[] screen(View view){int[] at=new int[2];view.getLocationOnScreen(at);return at;}
    @Test public void fullscreenPeekPullAndRehidePreserveThePageWithoutReservingFooterSpace()throws Exception{
        for(String mode:new String[]{"light","dark"}){
            ThemePalette.appearance(context,mode);
            try(var controller=Robolectric.buildActivity(ScStoreActivity.class).setup().visible()){
                ScStoreActivity a=controller.get();WebView page=load(a);commit(page,ScStorePage.HOME).complete();View decor=a.getWindow().getDecorView();layout(decor,393,852);int normalHeight=page.getHeight();View header=decor.findViewWithTag("sc_store_header");android.view.ViewGroup.MarginLayoutParams headerSize=(android.view.ViewGroup.MarginLayoutParams)header.getLayoutParams();int headerSpace=header.getHeight()+headerSize.topMargin+headerSize.bottomMargin;StoreDockLayout dock=dock(a);View bar=decor.findViewWithTag("sc_store_address");
                toggle(a).performClick();layout(decor,393,852);View peek=decor.findViewWithTag("sc_store_dock_peek");assertFalse(dock.isExpanded());assertEquals(0f,dock.expansion(),0);assertEquals(.58f,peek.getAlpha(),.001f);assertEquals(View.INVISIBLE,bar.getVisibility());assertTrue("web height "+page.getHeight()+" vs "+normalHeight,page.getHeight()>=normalHeight+64);assertEquals(22,393-screen(peek)[0]);assertFalse(dock.getSystemGestureExclusionRects().isEmpty());capture(a,"sc137-hidden-"+mode,393,852);
                int[] p=screen(peek);float x=385,y=p[1]+peek.getHeight()/2f;event(a,100,100,MotionEvent.ACTION_DOWN,x,y);event(a,100,200,MotionEvent.ACTION_MOVE,x-80,y);event(a,100,260,MotionEvent.ACTION_UP,x-80,y);layout(decor,393,852);
                assertTrue(dock.isExpanded());assertEquals(View.VISIBLE,bar.getVisibility());assertSame(page,ReflectionHelpers.getField(a,"browser"));assertEquals(ScStorePage.HOME,Shadows.shadowOf(page).getLastLoadedUrl());assertEquals("退出全屏",toggle(a).getContentDescription());assertEquals(normalHeight+headerSpace,page.getHeight());assertEquals(View.GONE,decor.findViewWithTag("sc_store_header").getVisibility());assertEquals(1f,page.getScaleX(),0);assertEquals(1f,page.getScaleY(),0);assertTrue(dock.getSystemGestureExclusionRects().isEmpty());capture(a,"sc137-restored-"+mode,393,852);
                p=screen(bar);x=p[0]+30;y=p[1]+20;event(a,300,300,MotionEvent.ACTION_DOWN,x,y);event(a,300,400,MotionEvent.ACTION_MOVE,x+100,y);event(a,300,460,MotionEvent.ACTION_UP,x+100,y);layout(decor,393,852);assertFalse(dock.isExpanded());assertEquals(View.INVISIBLE,bar.getVisibility());assertTrue(page.getHeight()>normalHeight);peek.performClick();layout(decor,393,852);assertTrue(dock.isExpanded());toggle(a).performClick();layout(decor,393,852);assertEquals("全屏浏览",toggle(a).getContentDescription());assertEquals(View.VISIBLE,bar.getVisibility());assertEquals(View.GONE,peek.getVisibility());assertEquals(View.VISIBLE,decor.findViewWithTag("sc_store_header").getVisibility());assertEquals(normalHeight,page.getHeight());
            }
        }
    }
    @Test public void wrongDirectionCancelAndWebScrollCannotUnhideTheDock(){
        try(var controller=Robolectric.buildActivity(ScStoreActivity.class).setup().visible()){
            ScStoreActivity a=controller.get();WebView page=load(a);commit(page,ScStorePage.HOME).complete();View decor=a.getWindow().getDecorView();layout(decor,393,852);toggle(a).performClick();layout(decor,393,852);StoreDockLayout dock=dock(a);View peek=decor.findViewWithTag("sc_store_dock_peek");int[] at=screen(peek);float x=385,y=at[1]+28;
            event(a,100,100,MotionEvent.ACTION_DOWN,x,y);event(a,100,220,MotionEvent.ACTION_MOVE,x+30,y);event(a,100,260,MotionEvent.ACTION_UP,x+30,y);assertFalse(dock.isExpanded());
            event(a,300,300,MotionEvent.ACTION_DOWN,x,y);event(a,300,420,MotionEvent.ACTION_MOVE,x-70,y);event(a,300,440,MotionEvent.ACTION_CANCEL,x-70,y);assertFalse(dock.isExpanded());assertEquals(0f,dock.expansion(),0);
            event(a,500,500,MotionEvent.ACTION_DOWN,80,200);event(a,500,620,MotionEvent.ACTION_MOVE,80,100);event(a,500,650,MotionEvent.ACTION_UP,80,100);assertFalse(dock.isExpanded());assertEquals(1f,page.getScaleX(),0);assertEquals(1f,page.getScaleY(),0);assertSame(page,ReflectionHelpers.getField(a,"browser"));
        }
    }
    @Test public void dockAnimationInterruptionRotationAndDestroyAreSafe()throws Exception{
        org.robolectric.shadows.ShadowChoreographer.setPaused(true);ReflectionHelpers.setStaticField(ValueAnimator.class,"sDurationScale",1f);
        var controller=Robolectric.buildActivity(ScStoreActivity.class).setup().visible();StoreDockLayout dock=null;
        try{
            ScStoreActivity a=controller.get();WebView page=load(a);View decor=a.getWindow().getDecorView();layout(decor,393,852);dock=dock(a);toggle(a).performClick();assertTrue(dock.isAnimating());ValueAnimator animator=ReflectionHelpers.getField(dock,"animator");animator.setCurrentFraction(.4f);assertTrue(dock.expansion()>0&&dock.expansion()<1);toggle(a).performClick();assertFalse(dock.isAnimating());assertTrue(dock.isExpanded());assertEquals(1f,dock.expansion(),0);
            ReflectionHelpers.setStaticField(ValueAnimator.class,"sDurationScale",0f);toggle(a).performClick();assertFalse(dock.isAnimating());assertFalse(dock.isExpanded());RuntimeEnvironment.setQualifiers("w852dp-h393dp-mdpi");a.onConfigurationChanged(new Configuration(context.getResources().getConfiguration()));layout(decor,852,393);View peek=decor.findViewWithTag("sc_store_dock_peek");assertEquals(22,852-screen(peek)[0]);assertSame(page,ReflectionHelpers.getField(a,"browser"));capture(a,"sc137-hidden-landscape",852,393);
            ReflectionHelpers.setStaticField(ValueAnimator.class,"sDurationScale",1f);dock.restore(true);assertTrue(dock.isAnimating());controller.pause().stop().destroy();assertFalse(dock.isAnimating());assertTrue(dock.getSystemGestureExclusionRects().isEmpty());
        }finally{if(!controller.get().isDestroyed())controller.pause().stop().destroy();org.robolectric.shadows.ShadowChoreographer.setPaused(false);}
    }
    @Test public void floatingDockDoesNotConsumeTheWebViewportOrTransparentGapTouches()throws Exception{
        for(String mode:new String[]{"light","dark"})for(int[] size:new int[][]{{393,852},{852,393},{320,640}}){
            RuntimeEnvironment.setQualifiers("w"+size[0]+"dp-h"+size[1]+"dp-mdpi");ThemePalette.appearance(context,mode);
            try(var controller=Robolectric.buildActivity(ScStoreActivity.class).setup().visible()){
                ScStoreActivity a=controller.get();WebView page=load(a);commit(page,ScStorePage.HOME).complete();View decor=a.getWindow().getDecorView();layout(decor,size[0],size[1]);StoreDockLayout dock=dock(a);View bar=decor.findViewWithTag("sc_store_address"),header=decor.findViewWithTag("sc_store_header");ViewGroup viewport=(ViewGroup)page.getParent();
                assertSame(viewport,dock.getParent());assertEquals(viewport.getHeight(),page.getHeight());assertEquals(viewport.getWidth(),page.getWidth());assertTrue(viewport.indexOfChild(page)<viewport.indexOfChild(dock));assertTrue(screen(bar)[1]+bar.getHeight()<screen(page)[1]+page.getHeight());
                AtomicInteger touches=new AtomicInteger();page.setOnTouchListener((v,event)->{touches.incrementAndGet();return true;});int[] at=screen(bar);event(a,100,100,MotionEvent.ACTION_DOWN,4,at[1]+20);event(a,100,140,MotionEvent.ACTION_UP,4,at[1]+20);assertEquals(2,touches.get());event(a,200,200,MotionEvent.ACTION_DOWN,at[0]+20,at[1]+20);event(a,200,240,MotionEvent.ACTION_UP,at[0]+20,at[1]+20);assertEquals(2,touches.get());
                toggle(a).performClick();layout(decor,size[0],size[1]);int fullHeight=page.getHeight();assertEquals(View.GONE,header.getVisibility());assertEquals(0,screen(page)[1]);assertEquals(size[1],fullHeight);dock.restore(false);layout(decor,size[0],size[1]);assertEquals(fullHeight,page.getHeight());assertEquals(View.GONE,header.getVisibility());assertSame(viewport,dock.getParent());toggle(a).performClick();layout(decor,size[0],size[1]);assertEquals(View.VISIBLE,header.getVisibility());assertEquals(viewport.getHeight(),page.getHeight());assertSame(page,ReflectionHelpers.getField(a,"browser"));
                capture(a,"sc137-overlay-"+mode+"-"+size[0],size[0],size[1]);
            }
        }
    }
    @Test public void fullscreenCoversTopAndLandscapeCutoutsWhileKeepingKeyboardInset(){
        try(var controller=Robolectric.buildActivity(ScStoreActivity.class).setup().visible()){
            ScStoreActivity a=controller.get();WebView page=load(a);View root=ReflectionHelpers.getField(a,"root");
            for(Insets camera:new Insets[]{Insets.of(0,42,0,0),Insets.of(42,0,0,0),Insets.of(0,0,42,0)}){
                WindowInsets insets=new WindowInsets.Builder().setInsets(WindowInsets.Type.displayCutout(),camera).setInsets(WindowInsets.Type.ime(),Insets.of(0,0,0,180)).build();
                root.dispatchApplyWindowInsets(insets);assertEquals(camera.top,root.getPaddingTop());assertEquals(camera.left,root.getPaddingLeft());assertEquals(camera.right,root.getPaddingRight());
                toggle(a).performClick();root.dispatchApplyWindowInsets(insets);assertEquals(0,root.getPaddingTop());assertEquals(0,root.getPaddingLeft());assertEquals(0,root.getPaddingRight());assertEquals(180,root.getPaddingBottom());assertEquals(WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS,a.getWindow().getAttributes().layoutInDisplayCutoutMode);assertEquals(View.GONE,root.findViewWithTag("sc_store_header").getVisibility());
                dock(a).restore(false);root.dispatchApplyWindowInsets(insets);assertEquals(0,root.getPaddingTop());toggle(a).performClick();root.dispatchApplyWindowInsets(insets);assertEquals(camera.top,root.getPaddingTop());assertEquals(camera.left,root.getPaddingLeft());assertEquals(camera.right,root.getPaddingRight());assertEquals(180,root.getPaddingBottom());assertEquals(WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_DEFAULT,a.getWindow().getAttributes().layoutInDisplayCutoutMode);assertEquals(View.VISIBLE,root.findViewWithTag("sc_store_header").getVisibility());assertSame(page,ReflectionHelpers.getField(a,"browser"));
            }
        }
    }
    private void staticLayout(View view,int width,int height){view.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(height,View.MeasureSpec.EXACTLY));view.layout(0,0,width,height);NativeRender.prepare(view);}
    @Test public void peekAvoidsMandatoryBottomGesturesWithOnlyALocalExclusion(){
        try(var controller=Robolectric.buildActivity(ScStoreActivity.class).setup().visible()){
            ScStoreActivity a=controller.get();load(a);View decor=a.getWindow().getDecorView();layout(decor,393,852);toggle(a).performClick();layout(decor,393,852);StoreDockLayout dock=dock(a);dock.bottomGestureInset(32);staticLayout(decor,393,852);View peek=decor.findViewWithTag("sc_store_dock_peek");int[] at=screen(peek);assertTrue(at[1]+peek.getHeight()<=852-32);assertEquals(22,393-at[0]);assertEquals(1,dock.getSystemGestureExclusionRects().size());Rect grab=dock.getSystemGestureExclusionRects().get(0);assertEquals(48,grab.width());assertTrue(grab.height()<200);assertTrue(grab.top>=0);assertTrue(grab.bottom<=dock.getHeight());dock.restore(false);assertTrue(dock.getSystemGestureExclusionRects().isEmpty());
        }
    }
    private void animationFrame(View decor,int index)throws Exception{
        staticLayout(decor,393,852);String out=System.getProperty("gb.qa.output");if(out==null)return;Bitmap image=Bitmap.createBitmap(393,852,Bitmap.Config.ARGB_8888);NativeRender.draw(decor,new Canvas(image));File dir=new File(out,"sc137-animation");dir.mkdirs();try(var stream=new FileOutputStream(new File(dir,String.format(Locale.ROOT,"frame-%03d.png",index)))){image.compress(Bitmap.CompressFormat.PNG,100,stream);}image.recycle();
    }
    @Test public void nativeAnimationPreviewUsesTheRealDockAnimatorAndDragPath()throws Exception{
        org.robolectric.shadows.ShadowChoreographer.setPaused(true);
        try(var controller=Robolectric.buildActivity(ScStoreActivity.class).setup().visible()){
            ScStoreActivity a=controller.get();WebView page=load(a);commit(page,ScStorePage.HOME).complete();View decor=a.getWindow().getDecorView();layout(decor,393,852);ReflectionHelpers.setStaticField(ValueAnimator.class,"sDurationScale",1f);StoreDockLayout dock=dock(a);toggle(a).performClick();ValueAnimator animator=ReflectionHelpers.getField(dock,"animator");assertNotNull(animator);int frame=0;
            for(int i=0;i<=17;i++){animator.setCurrentFraction(i/17f);animationFrame(decor,frame++);}animator.end();for(int i=0;i<6;i++)animationFrame(decor,frame++);
            View peek=decor.findViewWithTag("sc_store_dock_peek");float x=385,y=screen(peek)[1]+28;event(a,1000,1000,MotionEvent.ACTION_DOWN,x,y);for(int i=1;i<=6;i++){event(a,1000,1000+i*30,MotionEvent.ACTION_MOVE,x-i*10,y);animationFrame(decor,frame++);}event(a,1000,1220,MotionEvent.ACTION_UP,x-60,y);animator=ReflectionHelpers.getField(dock,"animator");assertNotNull(animator);
            for(int i=0;i<=17;i++){animator.setCurrentFraction(i/17f);animationFrame(decor,frame++);}animator.end();for(int i=0;i<6;i++)animationFrame(decor,frame++);assertTrue(dock.isExpanded());assertSame(page,ReflectionHelpers.getField(a,"browser"));assertEquals(1f,page.getScaleX(),0);
        }finally{org.robolectric.shadows.ShadowChoreographer.setPaused(false);}
    }
    @Test public void webTouchesBypassAppPressScalingWhileNativeControlsRetainFeedback(){
        ReflectionHelpers.setStaticField(ValueAnimator.class,"sDurationScale",1f);
        try(var controller=Robolectric.buildActivity(ScStoreActivity.class).setup().visible()){
            ScStoreActivity a=controller.get();WebView view=load(a);commit(view,ScStorePage.HOME).complete();View decor=a.getWindow().getDecorView();layout(decor,393,852);view.setClickable(true);int[] at=new int[2];view.getLocationOnScreen(at);MotionEvent down=MotionEvent.obtain(0,0,MotionEvent.ACTION_DOWN,at[0]+30,at[1]+80,0);a.dispatchTouchEvent(down);Map<View,View> pressed=ReflectionHelpers.getStaticField(UiMotion.class,"pressed");assertNull(pressed.get(decor));assertEquals(1f,view.getScaleX(),0);assertEquals(1f,view.getScaleY(),0);down.recycle();MotionEvent up=MotionEvent.obtain(0,20,MotionEvent.ACTION_UP,at[0]+30,at[1]+80,0);a.dispatchTouchEvent(up);up.recycle();
            View nativeControl=toggle(a);nativeControl.getLocationOnScreen(at);down=MotionEvent.obtain(30,30,MotionEvent.ACTION_DOWN,at[0]+20,at[1]+20,0);a.dispatchTouchEvent(down);assertSame(nativeControl,pressed.get(decor));down.recycle();UiMotion.clear(decor);
        }
    }
    @Test public void changingShellPaletteDoesNotReloadOrAnimateTheWebPage(){
        try(var controller=Robolectric.buildActivity(ScStoreActivity.class).setup().visible()){
            ScStoreActivity a=controller.get();WebView view=load(a);View root=ReflectionHelpers.getField(a,"root");root.setAlpha(1);ThemePalette.appearance(context,"dark");a.applyPalette();assertSame(view,ReflectionHelpers.getField(a,"browser"));assertEquals(ScStorePage.HOME,Shadows.shadowOf(view).getLastLoadedUrl());assertEquals(ThemePalette.current().bg,Shadows.shadowOf(view).getBackgroundColor());assertEquals(1f,root.getAlpha(),0);assertEquals(View.VISIBLE,loading(a).getVisibility());
        }
    }
}
