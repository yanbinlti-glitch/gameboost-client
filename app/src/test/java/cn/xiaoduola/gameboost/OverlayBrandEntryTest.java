package cn.xiaoduola.gameboost;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.*;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.io.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.shadows.ShadowSettings;
import org.robolectric.shadows.ShadowChoreographer;
import org.robolectric.util.ReflectionHelpers;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35,qualifiers="w393dp-h852dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class OverlayBrandEntryTest {
    private Context context;
    private static final class Controls implements FloatingOverlayManager.Controls {
        boolean running=true,warning;int launches,ends;
        @Override public FloatingOverlayManager.State state(){return new FloatingOverlayManager.State(running,SystemClock.elapsedRealtime()-1518000,"印度尼西亚","中转护航 · 双通道",warning,true);}
        @Override public void billing(boolean value){}@Override public void switchNode(){}@Override public void endGame(){ends++;running=false;}@Override public void startGame(){launches++;}
    }
    @Before public void reset(){ShadowChoreographer.setPaused(true);ShadowChoreographer.setFrameDelay(java.time.Duration.ofMillis(16));context=RuntimeEnvironment.getApplication();StartupSettings.preferences(context).edit().clear().commit();ThemePalette.appearance(context,"light");ShadowSettings.setCanDrawOverlays(true);ReflectionHelpers.setStaticField(ValueAnimator.class,"sDurationScale",0f);}
    @After public void restore(){ShadowChoreographer.setPaused(false);ReflectionHelpers.setStaticField(ValueAnimator.class,"sDurationScale",1f);}
    private FrameLayout root(FloatingOverlayManager manager){return ReflectionHelpers.getField(manager,"root");}
    private OverlayEntryAnimation entry(FloatingOverlayManager manager){return ReflectionHelpers.getField(manager,"entry");}
    private void refresh(FloatingOverlayManager manager){manager.refresh();advance(32);}
    // Step real frame intervals; Robolectric's automatic vsync drains a whole animator.
    private void advance(long millis){
        for(long remaining=millis;remaining>0;remaining-=Math.min(16,remaining))
            shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(Math.min(16,remaining)));
    }
    private void render(View view,int width,int height,String name)throws Exception{
        view.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(height,View.MeasureSpec.EXACTLY));view.layout(0,0,width,height);String dir=System.getProperty("gb.qa.output");if(dir==null)return;Bitmap image=Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888);Canvas canvas=new Canvas(image);canvas.drawColor(ThemePalette.current().bg);NativeRender.draw(view,canvas);try(FileOutputStream output=new FileOutputStream(new File(dir,name+".png"))){image.compress(Bitmap.CompressFormat.PNG,100,output);}image.recycle();
    }
    @Test public void panelAndBubbleUseApprovedLauncherLogoWithCenteredText()throws Exception{
        for(String mode:new String[]{"light","dark"}){ThemePalette.appearance(context,mode);try(FloatingOverlayManager manager=new FloatingOverlayManager(context,new Controls())){
            manager.start();FrameLayout root=root(manager);render(root,42,42,"overlay-brand-"+mode+"-bubble");Bitmap round=Bitmap.createBitmap(42,42,Bitmap.Config.ARGB_8888);NativeRender.draw(root,new Canvas(round));assertEquals("adaptive icon must not leave square white corners",0,Color.alpha(round.getPixel(0,0)));round.recycle();root.findViewWithTag("overlay_bubble").performClick();WindowManager.LayoutParams params=ReflectionHelpers.getField(manager,"params");render(root,params.width,params.height,"overlay-brand-"+mode+"-panel");
            ImageView logo=root.findViewWithTag("overlay_brand_icon");TextView title=root.findViewWithTag("overlay_brand_title"),duration=root.findViewWithTag("overlay_duration");assertNull(logo.getImageTintList());assertTrue(logo.getDrawable() instanceof android.graphics.drawable.AdaptiveIconDrawable);Bitmap avatar=Bitmap.createBitmap(28,28,Bitmap.Config.ARGB_8888);NativeRender.draw(logo,new Canvas(avatar));assertEquals("header logo must be round in native/software rendering",0,Color.alpha(avatar.getPixel(0,0)));avatar.recycle();assertTrue(title.getPaint().getShader() instanceof LinearGradient);assertEquals(logo.getTop()+logo.getHeight()/2,title.getTop()+title.getHeight()/2);assertFalse(title.getIncludeFontPadding());assertFalse(duration.getIncludeFontPadding());assertEquals(Gravity.CENTER_VERTICAL,duration.getGravity()&Gravity.VERTICAL_GRAVITY_MASK);assertEquals("00:25:18",duration.getText().toString());
        }}writeEntryFrames();
    }
    private void writeEntryFrames()throws Exception{
        String dir=System.getProperty("gb.qa.output");if(dir==null)return;
        for(String mode:new String[]{"light","dark"})for(int[] size:new int[][]{{393,852},{852,393}}){
            ThemePalette.appearance(context,mode);int width=size[0],height=size[1];File folder=new File(dir,"entry-"+mode+"-"+width+"x"+height);folder.mkdirs();
            OverlayEntryAnimation.EntryView view=new OverlayEntryAnimation.EntryView(context,new Rect(0,24,width,height-24),width-21,height*.25f);
            view.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(height,View.MeasureSpec.EXACTLY));view.layout(0,0,width,height);
            int motionFrames=(int)(OverlayEntryAnimation.DURATION_MS*24/1000)+1;
            for(int i=0;i<motionFrames+24;i++){
                view.progress(Math.min(1,i/(motionFrames-1f)));Bitmap image=Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888);Canvas canvas=new Canvas(image);canvas.drawColor(ThemePalette.current().bg);canvas.saveLayerAlpha(0,0,width,height,191);NativeRender.draw(view,canvas);canvas.restore();
                try(FileOutputStream output=new FileOutputStream(new File(folder,String.format(java.util.Locale.ROOT,"frame-%03d.png",i)))){image.compress(Bitmap.CompressFormat.PNG,100,output);}image.recycle();
            }
        }
    }
    @Test public void bubbleHasGradientBreathingRingAndReducedMotionFreezesIt()throws Exception{
        for(String mode:new String[]{"light","dark"}){
            ThemePalette.appearance(context,mode);ReflectionHelpers.setStaticField(ValueAnimator.class,"sDurationScale",1f);
            try(FloatingOverlayManager manager=new FloatingOverlayManager(context,new Controls())){
                manager.start();FrameLayout root=root(manager);root.measure(View.MeasureSpec.makeMeasureSpec(42,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(42,View.MeasureSpec.EXACTLY));root.layout(0,0,42,42);
                ValueAnimator breathing=ReflectionHelpers.getField(manager,"pulse");assertNotNull(breathing);
                breathing.setCurrentFraction(0);Bitmap weak=Bitmap.createBitmap(42,42,Bitmap.Config.ARGB_8888);NativeRender.draw(root,new Canvas(weak));
                breathing.setCurrentFraction(1);Bitmap bright=Bitmap.createBitmap(42,42,Bitmap.Config.ARGB_8888);NativeRender.draw(root,new Canvas(bright));
                assertFalse("the ring/glow must breathe without changing bubble geometry",weak.sameAs(bright));assertNotEquals(bright.getPixel(3,21),bright.getPixel(39,21));assertTrue(Color.blue(bright.getPixel(21,3))>Color.red(bright.getPixel(21,3))+20);assertEquals(0,Color.alpha(bright.getPixel(0,0)));
                String dir=System.getProperty("gb.qa.output");if(dir!=null){File folder=new File(dir,"bubble-breath-"+mode);folder.mkdirs();for(int i=0;i<68;i++){
                    float phase=i/67f;breathing.setCurrentFraction(phase<=.5f?phase*2:2-phase*2);
                    Bitmap frame=Bitmap.createBitmap(126,126,Bitmap.Config.ARGB_8888);Canvas canvas=new Canvas(frame);canvas.drawColor(ThemePalette.current().bg);canvas.scale(3,3);NativeRender.draw(root,canvas);
                    try(FileOutputStream output=new FileOutputStream(new File(folder,String.format(java.util.Locale.ROOT,"frame-%03d.png",i)))){frame.compress(Bitmap.CompressFormat.PNG,100,output);}frame.recycle();
                }}
                ReflectionHelpers.setStaticField(ValueAnimator.class,"sDurationScale",0f);breathing.setCurrentFraction(0);assertFalse(breathing.isStarted());
                Bitmap still=Bitmap.createBitmap(42,42,Bitmap.Config.ARGB_8888);NativeRender.draw(root,new Canvas(still));assertTrue("reduced motion must retain the fully visible static blue ring",bright.sameAs(still));
                weak.recycle();bright.recycle();still.recycle();
            }
        }
    }
    @Test public void entranceUsesMeasuredWindowCenterAfterPortraitLandscapeRelayout()throws Exception{
        ThemePalette.appearance(context,"light");
        // Deliberately retain stale portrait display bounds while resizing the same view.
        OverlayEntryAnimation.EntryView view=new OverlayEntryAnimation.EntryView(context,new Rect(0,24,393,828),372,223);
        for(int[] size:new int[][]{{393,852},{852,393},{320,640},{640,320}}){
            int width=size[0],height=size[1];view.progress(.4f);view.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(height,View.MeasureSpec.EXACTLY));view.layout(0,0,width,height);
            Bitmap image=Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888);NativeRender.draw(view,new Canvas(image));int left=width,top=height,right=-1,bottom=-1;
            for(int y=0;y<height;y++)for(int x=0;x<width;x++){int pixel=image.getPixel(x,y);if(Color.alpha(pixel)>240&&Color.red(pixel)>250&&Color.green(pixel)>250&&Color.blue(pixel)>250){left=Math.min(left,x);right=Math.max(right,x);top=Math.min(top,y);bottom=Math.max(bottom,y);}}
            assertTrue("native center disc must be visible",right>=left);assertEquals(width/2f,(left+right)/2f,1.5f);assertEquals(height/2f,(top+bottom)/2f,1.5f);image.recycle();
        }
    }
    @Test public void entranceRunsOnceAfterExplicitLaunchAndNeverConsumesTouches(){
        ReflectionHelpers.setStaticField(ValueAnimator.class,"sDurationScale",1f);Controls controls=new Controls();try(FloatingOverlayManager manager=new FloatingOverlayManager(context,controls)){
            manager.start();assertNull(entry(manager));manager.gameEntered();OverlayEntryAnimation current=entry(manager);assertNotNull(current);assertEquals(View.INVISIBLE,root(manager).getVisibility());WindowManager.LayoutParams window=ReflectionHelpers.getField(current,"params");assertTrue((window.flags&WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE)!=0);assertTrue((window.flags&WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE)!=0);assertTrue(window.alpha>0&&window.alpha<=.8f);manager.gameEntered();assertSame(current,entry(manager));ValueAnimator animation=ReflectionHelpers.getField(current,"animator");assertEquals(3000,animation.getDuration());animation.end();assertNull(entry(manager));assertEquals(View.VISIBLE,root(manager).getVisibility());manager.gameEntered();assertNull(entry(manager));assertEquals(0,controls.launches);assertEquals(0,controls.ends);
        }
    }
    @Test public void reducedMotionMissingPermissionAndMaintenanceSkipEntrance(){
        try(FloatingOverlayManager manager=new FloatingOverlayManager(context,new Controls())){manager.start();manager.gameEntered();assertNull(entry(manager));assertEquals(View.VISIBLE,root(manager).getVisibility());}
        ReflectionHelpers.setStaticField(ValueAnimator.class,"sDurationScale",1f);Controls warning=new Controls();warning.warning=true;try(FloatingOverlayManager manager=new FloatingOverlayManager(context,warning)){manager.start();manager.gameEntered();assertNull(entry(manager));assertEquals(View.VISIBLE,root(manager).findViewWithTag("overlay_warning").getVisibility());}
        ShadowSettings.setCanDrawOverlays(false);try(FloatingOverlayManager manager=new FloatingOverlayManager(context,new Controls())){manager.start();manager.gameEntered();assertNull(root(manager));assertNull(entry(manager));ShadowSettings.setCanDrawOverlays(true);refresh(manager);assertNotNull(root(manager));assertNull(entry(manager));}
    }
    @Test public void rotationDuringPlaybackRetargetsAndRevokedPermissionCleansUp(){
        ReflectionHelpers.setStaticField(ValueAnimator.class,"sDurationScale",1f);try(FloatingOverlayManager manager=new FloatingOverlayManager(context,new Controls())){
            manager.start();manager.gameEntered();OverlayEntryAnimation original=entry(manager);assertNotNull(original);advance(OverlayEntryAnimation.LAUNCH_SETTLE_MS+500);assertTrue(original.begun());assertSame("entrance before rotation, completed="+original.completedNormally(),original,entry(manager));
            manager.onConfigurationChanged(new Configuration(context.getResources().getConfiguration()));
            OverlayEntryAnimation replacement=entry(manager);assertNotNull(replacement);assertNotSame(original,replacement);
            assertFalse(ReflectionHelpers.<Boolean>getField(original,"attached"));assertFalse(original.completedNormally());
            assertEquals(View.INVISIBLE,root(manager).getVisibility());assertFalse(replacement.begun());
            manager.gameEntered();assertSame(replacement,entry(manager));
            advance(OverlayEntryAnimation.LAUNCH_SETTLE_MS+1500);
            assertSame(replacement,entry(manager));assertTrue(replacement.begun());assertFalse(replacement.completedNormally());
            advance(1600);
            assertNull(entry(manager));assertTrue(replacement.completedNormally());assertEquals(View.VISIBLE,root(manager).getVisibility());
            manager.gameEntered();assertNull(entry(manager));
        }
        try(FloatingOverlayManager manager=new FloatingOverlayManager(context,new Controls())){manager.start();manager.gameEntered();OverlayEntryAnimation original=entry(manager);assertNotNull(original);ShadowSettings.setCanDrawOverlays(false);refresh(manager);assertNull(root(manager));assertNull(entry(manager));assertFalse(ReflectionHelpers.<Boolean>getField(original,"attached"));}
    }
    @Test public void returningToClientAndDisconnectCleanlyCancelTheEntrance(){
        ReflectionHelpers.setStaticField(ValueAnimator.class,"sDurationScale",1f);try(FloatingOverlayManager manager=new FloatingOverlayManager(context,new Controls())){
            manager.start();manager.gameEntered();OverlayEntryAnimation original=entry(manager);assertNotNull(original);try(var activity=Robolectric.buildActivity(Activity.class).setup()){assertNull(entry(manager));assertFalse(ReflectionHelpers.<Boolean>getField(original,"attached"));assertFalse(ReflectionHelpers.<Boolean>getField(original,"observing"));assertEquals(View.VISIBLE,root(manager).getVisibility());}
        }
        Controls controls=new Controls();try(FloatingOverlayManager manager=new FloatingOverlayManager(context,controls)){manager.start();manager.gameEntered();OverlayEntryAnimation original=entry(manager);assertNotNull(original);controls.running=false;refresh(manager);assertNull(root(manager));assertNull(entry(manager));assertFalse(ReflectionHelpers.<Boolean>getField(original,"attached"));assertEquals(0,controls.ends);}
    }
    @Test public void launchOrientationChangeBeforeFirstFrameRetargetsWithoutDuplicatingWindows(){
        ReflectionHelpers.setStaticField(ValueAnimator.class,"sDurationScale",1f);try(FloatingOverlayManager manager=new FloatingOverlayManager(context,new Controls())){
            manager.start();manager.gameEntered();OverlayEntryAnimation original=entry(manager);assertNotNull(original);assertFalse(original.begun());manager.onConfigurationChanged(new Configuration(context.getResources().getConfiguration()));OverlayEntryAnimation replacement=entry(manager);assertNotNull(replacement);assertNotSame(original,replacement);assertFalse(ReflectionHelpers.<Boolean>getField(original,"attached"));assertFalse(ReflectionHelpers.<Boolean>getField(original,"observing"));assertEquals(View.INVISIBLE,root(manager).getVisibility());ValueAnimator animation=ReflectionHelpers.getField(replacement,"animator");animation.end();assertNull(entry(manager));assertEquals(View.VISIBLE,root(manager).getVisibility());manager.gameEntered();assertNull(entry(manager));
        }
    }
    @Test public void skippedEntranceDoesNotConsumeTheNextExplicitLaunch(){
        try(FloatingOverlayManager manager=new FloatingOverlayManager(context,new Controls())){
            manager.start();manager.gameEntered();assertNull(entry(manager));
            ReflectionHelpers.setStaticField(ValueAnimator.class,"sDurationScale",1f);
            manager.gameEntered();assertNotNull(entry(manager));
        }
        ShadowSettings.setCanDrawOverlays(false);
        try(FloatingOverlayManager manager=new FloatingOverlayManager(context,new Controls())){
            manager.start();manager.gameEntered();assertNull(entry(manager));
            ShadowSettings.setCanDrawOverlays(true);refresh(manager);assertNull(entry(manager));
            manager.gameEntered();assertNotNull(entry(manager));
        }
    }
    @Test public void returningToClientDoesNotConsumeEntranceAndRequiresAnotherLaunch(){
        ReflectionHelpers.setStaticField(ValueAnimator.class,"sDurationScale",1f);
        try(FloatingOverlayManager manager=new FloatingOverlayManager(context,new Controls())){
            manager.start();manager.gameEntered();OverlayEntryAnimation original=entry(manager);
            try(var activity=Robolectric.buildActivity(Activity.class).setup()){
                assertNull(entry(manager));assertFalse(original.completedNormally());
                refresh(manager);assertNull(entry(manager));
                manager.gameEntered();assertNotNull(entry(manager));assertNotSame(original,entry(manager));
            }
        }
    }
    @Test public void consecutiveRotationsDebounceAndKeepOnlyTheLatestEntrance(){
        ReflectionHelpers.setStaticField(ValueAnimator.class,"sDurationScale",1f);
        try(FloatingOverlayManager manager=new FloatingOverlayManager(context,new Controls())){
            manager.start();manager.gameEntered();OverlayEntryAnimation first=entry(manager);
            advance(OverlayEntryAnimation.LAUNCH_SETTLE_MS+100);
            for(int i=0;i<3;i++){
                OverlayEntryAnimation previous=entry(manager);assertNotNull("entrance before rotation, first completed="+first.completedNormally(),previous);
                manager.onConfigurationChanged(new Configuration(context.getResources().getConfiguration()));
                assertNotNull(entry(manager));assertNotSame(previous,entry(manager));
                assertFalse(ReflectionHelpers.<Boolean>getField(previous,"attached"));
                advance(100);
                assertFalse(entry(manager).begun());assertEquals(View.INVISIBLE,root(manager).getVisibility());
            }
            assertFalse(first.completedNormally());
            OverlayEntryAnimation latest=entry(manager);
            advance(OverlayEntryAnimation.LAUNCH_SETTLE_MS+OverlayEntryAnimation.DURATION_MS+100);
            assertNull(entry(manager));assertTrue(latest.completedNormally());assertEquals(View.VISIBLE,root(manager).getVisibility());
        }
    }

    @Test public void outerRingContractsAndExpandsThreeTimesBeforeDeparture(){
        int cycles=0;boolean contracted=false;
        for(int i=0;i<=1200;i++){
            float progress=OverlayEntryAnimation.FLIGHT_START*i/1200f;
            float expansion=OverlayEntryAnimation.EntryView.ringExpansion(progress);
            assertTrue(expansion>=0&&expansion<=1);
            if(expansion<.01f)contracted=true;
            if(contracted&&expansion>.99f){cycles++;contracted=false;}
        }
        assertEquals(3,cycles);assertEquals(2400f,OverlayEntryAnimation.DURATION_MS*OverlayEntryAnimation.FLIGHT_START,.01f);
        assertEquals(1f,OverlayEntryAnimation.EntryView.ringExpansion(1),.001f);
    }

}
