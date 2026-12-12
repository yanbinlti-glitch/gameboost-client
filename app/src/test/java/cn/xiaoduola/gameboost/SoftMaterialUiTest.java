package cn.xiaoduola.gameboost;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.os.SystemClock;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.lang.reflect.*;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.util.ReflectionHelpers;
import static org.junit.Assert.*;

/** Real native material pixels plus unchanged geometry; software shadow fallback is explicit. */
@RunWith(RobolectricTestRunner.class) @Config(sdk=35) @GraphicsMode(GraphicsMode.Mode.NATIVE)
public class SoftMaterialUiTest {
    private Context app;
    @Before public void reset()throws Exception{
        app=RuntimeEnvironment.getApplication();RuntimeEnvironment.setQualifiers("w393dp-h852dp-mdpi");app.getSharedPreferences("prototype",0).edit().clear().commit();app.getSharedPreferences("theme_palette",0).edit().clear().commit();
        ReflectionHelpers.setStaticField(ValueAnimator.class,"sDurationScale",0f);ReflectionHelpers.setStaticField(AccountClient.class,"cached",new JSONObject().put("account",new JSONObject().put("email","material-fixture@example.com")));
        AccountClient.select(app,new JSONObject().put("id","fixture").put("name","🇮🇩 印度尼西亚"));
    }
    @After public void restore(){ReflectionHelpers.setStaticField(ValueAnimator.class,"sDurationScale",1f);ReflectionHelpers.setStaticField(AccountClient.class,"cached",new JSONObject());}
    private void phase(TunnelService.Phase phase){ReflectionHelpers.setStaticField(TunnelService.class,"snapshot",new TunnelService.Snapshot(phase,"中转护航","coc",21));ReflectionHelpers.setStaticField(TunnelService.class,"traffic",new TunnelService.TrafficSnapshot(21,SystemClock.elapsedRealtime(),12698,88269));ReflectionHelpers.setStaticField(ProbeRunner.class,"snapshot",new ProbeRunner.Snapshot(new ProbeStats.Result(phase==TunnelService.Phase.CONNECTED?"38":"—",phase==TunnelService.Phase.CONNECTED?"2":"—",phase==TunnelService.Phase.CONNECTED?"0":"—","夹具"),"203.0.113.24"));}
    private Bitmap render(View root,String name)throws Exception{
        root.measure(View.MeasureSpec.makeMeasureSpec(393,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(852,View.MeasureSpec.EXACTLY));root.layout(0,0,393,852);new PaletteWidgets().apply(root);root.setAlpha(1);
        Bitmap image=Bitmap.createBitmap(393,852,Bitmap.Config.ARGB_8888);NativeRender.draw(root,new Canvas(image));String folder=System.getProperty("gb.qa.output");if(folder!=null)try(FileOutputStream out=new FileOutputStream(new File(folder,"material082-"+name+".png"))){image.compress(Bitmap.CompressFormat.PNG,100,out);}return image;
    }
    private Rect bounds(View view){Rect result=new Rect();assertTrue(view.getGlobalVisibleRect(result));return result;}
    @Test public void elevationsAndShadowColorsAreExactAndParentsNeverClip()throws Exception{
        ThemePalette.appearance(app,"light");assertEquals(0xFFEEF2F7,ThemePalette.current().bg);phase(TunnelService.Phase.IDLE);
        try(var c=Robolectric.buildActivity(MainActivity.class).create().start()){
            LinearLayout layout=ReflectionHelpers.getField(c.get(),"root");layout.setPadding(0,24,0,24);View d=c.get().getWindow().getDecorView();render(d,"light-idle").recycle();
            String[] names={"home_message_button","selected_game_card","network_panel","bottom_nav"};int[] heights={6,8,10,14};
            for(int i=0;i<names.length;i++){View v=d.findViewWithTag(names[i]);assertEquals(heights[i],v.getElevation(),.01f);assertEquals(0x2E4A6FA5,v.getOutlineAmbientShadowColor());assertEquals(0x423B5998,v.getOutlineSpotShadowColor());assertTrue(v.getBackground() instanceof SoftSurfaceDrawable);for(android.view.ViewParent parent=v.getParent();parent instanceof ViewGroup group;parent=parent.getParent()){assertFalse(names[i]+" parent clips children",group.getClipChildren());assertFalse(names[i]+" parent clips padding",group.getClipToPadding());}}
            View action=d.findViewWithTag("game_action");assertEquals(10,action.getElevation(),0);assertEquals(0x882B7BFF,action.getOutlineSpotShadowColor());
            Rect card=bounds(d.findViewWithTag("network_panel")),nav=bounds(d.findViewWithTag("bottom_nav"));assertEquals(14,nav.top-card.bottom);
            phase(TunnelService.Phase.CONNECTED);ReflectionHelpers.callInstanceMethod(c.get(),"updateHomeState");Bitmap image=render(d,"light-connected");assertEquals(0x8810B981,action.getOutlineSpotShadowColor());assertEquals(card,bounds(d.findViewWithTag("network_panel")));assertEquals(nav,bounds(d.findViewWithTag("bottom_nav")));image.recycle();
        }
    }
    @Test public void softwareCanvasShowsARealMaterialShadowOutsideCardBounds(){
        ThemePalette.appearance(app,"light");View card=new View(app);card.setBackground(GlassStyle.surface(app,20,GlassStyle.NORMAL));GlassStyle.softShadow(card,10);card.layout(0,0,160,80);
        Bitmap image=Bitmap.createBitmap(220,150,Bitmap.Config.ARGB_8888);image.eraseColor(0xFFEEF2F7);Canvas c=new Canvas(image);c.translate(30,20);NativeRender.draw(card,c);
        assertEquals(0xFFFFFFFF,image.getPixel(110,60));int outside=image.getPixel(110,106);assertNotEquals("visible shadow six pixels below white card",0xFFEEF2F7,outside);assertTrue(Color.red(outside)<Color.red(0xFFEEF2F7));image.recycle();
    }
    @Test public void darkModeKeepsItsMaterialsAndCoreScreensStillRender()throws Exception{
        ThemePalette.appearance(app,"dark");assertEquals(0xFF0D1117,ThemePalette.current().bg);assertTrue(GlassStyle.surface(app,20,GlassStyle.NORMAL) instanceof SoftSurfaceDrawable);phase(TunnelService.Phase.IDLE);
        try(var c=Robolectric.buildActivity(MainActivity.class).create().start()){LinearLayout root=ReflectionHelpers.getField(c.get(),"root");root.setPadding(0,24,0,24);View d=c.get().getWindow().getDecorView();render(d,"dark-idle").recycle();assertEquals(3,d.findViewWithTag("bottom_nav").getElevation(),0);phase(TunnelService.Phase.CONNECTED);ReflectionHelpers.callInstanceMethod(c.get(),"updateHomeState");render(d,"dark-connected").recycle();}
    }
    @Test public void whiteCardsAcrossSecondaryPagesUseTheSameMaterial()throws Exception{
        ThemePalette.appearance(app,"light");phase(TunnelService.Phase.IDLE);
        try(var c=Robolectric.buildActivity(MainActivity.class).create().start()){c.get().getWindow().getDecorView().findViewWithTag("nav_3").performClick();View d=c.get().getWindow().getDecorView();render(d,"light-profile").recycle();View identity=d.findViewWithTag("profile_identity");assertTrue(identity.getBackground() instanceof SoftSurfaceDrawable);assertEquals(6,identity.getElevation(),0);}
        try(var c=Robolectric.buildActivity(AccountActivity.class,new android.content.Intent(app,AccountActivity.class).putExtra("page","settings")).create().start()){render(c.get().getWindow().getDecorView(),"light-settings").recycle();}
    }
}
