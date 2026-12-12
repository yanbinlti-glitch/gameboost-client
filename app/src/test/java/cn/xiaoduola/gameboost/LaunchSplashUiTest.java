package cn.xiaoduola.gameboost;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.os.Looper;
import android.view.View;
import android.widget.FrameLayout;
import java.io.File;
import java.io.FileOutputStream;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.util.ReflectionHelpers;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

@RunWith(org.robolectric.RobolectricTestRunner.class)
@Config(sdk=35,qualifiers="w393dp-h852dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class LaunchSplashUiTest {
    @After public void reset(){ReflectionHelpers.setStaticField(ValueAnimator.class,"sDurationScale",1f);}

    private Bitmap draw(View view,int width,int height,String name)throws Exception{
        view.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(height,View.MeasureSpec.EXACTLY));
        view.layout(0,0,width,height);
        Bitmap pixels=Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888);
        NativeRender.draw(view,new Canvas(pixels));
        String directory=System.getProperty("gb.qa.output");
        if(directory!=null)try(FileOutputStream out=new FileOutputStream(new File(directory,name+".png"))){pixels.compress(Bitmap.CompressFormat.PNG,100,out);}
        return pixels;
    }

    private LaunchSplashView shownSplash(Context context){
        LaunchSplashView splash=new LaunchSplashView(context);
        ReflectionHelpers.setField(splash,"motionBegun",true);ReflectionHelpers.setField(splash,"progress",1f);
        return splash;
    }

    @Test public void lightDarkAndCompactScreensKeepTheFullBrandAndMatchingBackground()throws Exception{
        Context base=RuntimeEnvironment.getApplication();
        for(String mode:new String[]{"light","dark"}){
            Configuration config=new Configuration(base.getResources().getConfiguration());
            config.uiMode=(config.uiMode&~Configuration.UI_MODE_NIGHT_MASK)|("dark".equals(mode)?Configuration.UI_MODE_NIGHT_YES:Configuration.UI_MODE_NIGHT_NO);
            Context context=base.createConfigurationContext(config);
            ThemePalette.appearance(context,mode);
            assertEquals(ThemePalette.current().bg,context.getColor(R.color.launch_background));
            android.view.ContextThemeWrapper launchTheme=new android.view.ContextThemeWrapper(context,R.style.Theme_GameBoost_Launch);
            android.content.res.TypedArray splashStyle=launchTheme.obtainStyledAttributes(new int[]{android.R.attr.windowSplashScreenAnimatedIcon});
            try{assertEquals("the system must not draw a second centered logo",R.drawable.ic_splash_placeholder,splashStyle.getResourceId(0,0));
                Bitmap placeholder=Bitmap.createBitmap(108,108,Bitmap.Config.ARGB_8888);var icon=launchTheme.getDrawable(splashStyle.getResourceId(0,0));icon.setBounds(0,0,108,108);icon.draw(new Canvas(placeholder));
                for(int y=0;y<108;y++)for(int x=0;x<108;x++)assertEquals(0,Color.alpha(placeholder.getPixel(x,y)));placeholder.recycle();}
            finally{splashStyle.recycle();}
            for(int[] size:new int[][]{{393,852},{320,640},{740,393}}){
                Bitmap pixels=draw(shownSplash(context),size[0],size[1],"splash-"+mode+"-"+size[0]+"x"+size[1]);
                assertEquals("solid canvas at screen edge",ThemePalette.current().bg,pixels.getPixel(0,0));
                int baseColor=pixels.getPixel(size[0]/2,(int)(size[1]*.39f)-48);
                if("dark".equals(mode)){
                    assertTrue("night logo base must blend into the charcoal canvas",ThemePalette.luminance(baseColor)<.04);
                    assertTrue("night logo base must retain a cool blue tone",Color.blue(baseColor)>Color.red(baseColor));
                }else assertEquals("day logo base stays pure white",0xFFFFFFFF,baseColor);
                int bluePixels=0;
                for(int y=(int)(size[1]*.39f)-48;y<(int)(size[1]*.39f)+48;y++)for(int x=size[0]/2-48;x<size[0]/2+48;x++){
                    int color=pixels.getPixel(x,y);if(Color.blue(color)>150&&Color.blue(color)>Color.red(color)+40)bluePixels++;
                }
                assertTrue("the complete blue bell must survive repeated native renders",bluePixels>400);
                pixels.recycle();
            }
            config.fontScale=2f;
            Bitmap large=draw(shownSplash(base.createConfigurationContext(config)),320,640,"splash-"+mode+"-large-font");large.recycle();
        }
    }

    @Test public void firstAppFrameMatchesStartingWindowAndBrandRevealsWithoutAReset()throws Exception{
        ReflectionHelpers.setStaticField(ValueAnimator.class,"sDurationScale",1f);
        for(String mode:new String[]{"light","dark"})try(var controller=Robolectric.buildActivity(Activity.class).setup()){
            ThemePalette.appearance(controller.get(),mode);LaunchSplashView splash=new LaunchSplashView(controller.get());controller.get().setContentView(splash);
            Bitmap before=draw(splash,393,852,"splash-"+mode+"-handoff-background");
            Bitmap plain=Bitmap.createBitmap(393,852,Bitmap.Config.ARGB_8888);plain.eraseColor(ThemePalette.current().bg);
            assertTrue("no centered or full-size brand may flash before handoff",plain.sameAs(before));
            splash.beginMotion();Bitmap first=draw(splash,393,852,"splash-"+mode+"-reveal-0");assertTrue("starting motion must not reset a previously visible logo",before.sameAs(first));
            double previous=ThemePalette.luminance(first.getPixel(196,(int)(852*.39f)-48));
            for(float progress:new float[]{.04f,.08f,.2f,1f}){
                ReflectionHelpers.setField(splash,"progress",progress);Bitmap frame=draw(splash,393,852,"splash-"+mode+"-reveal-"+Math.round(progress*100));
                double light=ThemePalette.luminance(frame.getPixel(196,(int)(852*.39f)-48));assertTrue("the fixed logo base must fade in without flashing back",light+.000001>=previous);previous=light;
                assertEquals(ThemePalette.current().bg,frame.getPixel(0,0));assertEquals(View.LAYER_TYPE_NONE,splash.getLayerType());frame.recycle();
            }
            plain.recycle();before.recycle();first.recycle();
        }
    }

    @Test public void firstDrawNotifiesOnceAndDetachCancelsMotion()throws Exception{
        ReflectionHelpers.setStaticField(ValueAnimator.class,"sDurationScale",1f);
        try(var controller=Robolectric.buildActivity(Activity.class).setup()){
            Activity activity=controller.get();FrameLayout host=new FrameLayout(activity);activity.setContentView(host);
            LaunchSplashView splash=new LaunchSplashView(activity);host.addView(splash,new FrameLayout.LayoutParams(-1,-1));
            assertNull("attachment must not animate behind the system splash",ReflectionHelpers.getField(splash,"animator"));splash.beginMotion();
            ValueAnimator animation=ReflectionHelpers.getField(splash,"animator");assertNotNull(animation);
            AtomicInteger draws=new AtomicInteger();splash.afterFirstDraw(draws::incrementAndGet);
            draw(splash,393,852,"splash-first-frame").recycle();shadowOf(Looper.getMainLooper()).idle();
            draw(splash,393,852,"splash-second-frame").recycle();shadowOf(Looper.getMainLooper()).idle();
            assertEquals(1,draws.get());
            host.removeView(splash);assertFalse(animation.isStarted());assertNull(ReflectionHelpers.getField(splash,"animator"));
        }
    }

    @Test public void reducedMotionKeepsAStaticLogoWithoutStartingAnAnimator(){
        ReflectionHelpers.setStaticField(ValueAnimator.class,"sDurationScale",0f);
        try(var controller=Robolectric.buildActivity(Activity.class).setup()){
            LaunchSplashView splash=new LaunchSplashView(controller.get());controller.get().setContentView(splash);
            splash.beginMotion();assertNull(ReflectionHelpers.getField(splash,"animator"));assertEquals(1f,ReflectionHelpers.<Float>getField(splash,"progress"),0f);
        }
    }

    @Test public void repeatedMotionFramesReuseTheSmallArtworkWithoutASoftwareScreenLayer()throws Exception{
        Context context=RuntimeEnvironment.getApplication();ThemePalette.appearance(context,"dark");LaunchSplashView splash=shownSplash(context);
        draw(splash,393,852,"splash-cached-logo").recycle();Bitmap artwork=ReflectionHelpers.getField(splash,"logoBitmap");assertNotNull(artwork);assertTrue(artwork.getWidth()<=192);assertEquals(View.LAYER_TYPE_NONE,splash.getLayerType());
        for(int i=0;i<=60;i++){ReflectionHelpers.setField(splash,"progress",i/60f);Bitmap frame=Bitmap.createBitmap(393,852,Bitmap.Config.ARGB_8888);splash.draw(new Canvas(frame));frame.recycle();assertSame("motion must not rasterize another blur bitmap",artwork,ReflectionHelpers.getField(splash,"logoBitmap"));}
    }

    @Test public void slidingCoverRevealsHomeEvenWhenShadowParentsDoNotClip()throws Exception{
        Context context=RuntimeEnvironment.getApplication();ThemePalette.appearance(context,"light");FrameLayout host=new FrameLayout(context);View home=new View(context);home.setBackgroundColor(ThemePalette.current().accent);host.addView(home,new FrameLayout.LayoutParams(-1,-1));LaunchSplashView splash=new LaunchSplashView(context);host.addView(splash,new FrameLayout.LayoutParams(-1,-1));
        draw(host,393,852,"splash-slide-before").recycle();splash.setTranslationX(-196);Bitmap middle=draw(host,393,852,"splash-slide-middle");assertFalse(host.getClipChildren());assertEquals(ThemePalette.current().accent,middle.getPixel(330,200));assertEquals(ThemePalette.current().bg,middle.getPixel(20,30));middle.recycle();
    }
}
