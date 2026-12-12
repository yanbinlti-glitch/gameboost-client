package cn.xiaoduola.gameboost;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Looper;
import android.view.*;
import android.widget.*;
import java.io.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.util.ReflectionHelpers;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35,qualifiers="w393dp-h852dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class GradientThemeUiTest {
    private Context context;
    @Before public void setup(){context=RuntimeEnvironment.getApplication();AppearanceSettings.reset(context);ThemePalette.appearance(context,"light");motion(false);}
    @After public void cleanup(){AppearanceSettings.reset(context);motion(true);org.robolectric.shadows.ShadowChoreographer.setPaused(false);}
    private void motion(boolean enabled){ReflectionHelpers.setStaticField(ValueAnimator.class,"sDurationScale",enabled?1f:0f);}
    private void layout(View view,int width,int height){Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(16));view.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(height,View.MeasureSpec.EXACTLY));view.layout(0,0,width,height);NativeRender.prepare(view);}
    private void render(ThemeSettingsActivity a,String name)throws Exception{View view=a.getWindow().getDecorView();layout(view,393,852);layout(view,393,a.content.getMeasuredHeight()+105);Bitmap bitmap=Bitmap.createBitmap(view.getWidth(),view.getHeight(),Bitmap.Config.ARGB_8888);NativeRender.draw(view,new Canvas(bitmap));String path=System.getProperty("gb.qa.output");if(path!=null)try(var stream=new FileOutputStream(new File(path,name+".png"))){bitmap.compress(Bitmap.CompressFormat.PNG,100,stream);}bitmap.recycle();}
    private void solid(int[] colors){assertEquals(2,colors.length);assertEquals(colors[0],colors[1]);}
    @Test public void gradientDefaultsOffAndRoundTripsThroughTheProvider(){
        assertFalse(AppearanceSettings.read(context).gradient());solid(ThemePalette.current().primaryColors());solid(((GradientDrawable)GlassStyle.primary(context)).getColors());solid(GlassStyle.boostColors(false));
        AppearanceSettings.put(context,"seed",0xFF3355CC);AppearanceSettings.put(context,"gradient_end",0xFFC22A70);AppearanceSettings.put(context,"gradient",true);ThemePalette palette=ThemePalette.current();assertNotEquals(palette.primaryColors()[0],palette.primaryColors()[1]);
        Bundle snapshot=context.getContentResolver().call(android.net.Uri.parse("content://"+context.getPackageName()+".theme"),"palette",null,null);assertEquals(AppearanceSettings.read(context),AppearanceSettings.from(snapshot.getBundle("custom")));assertEquals(0xFFC22A70,palette.options.gradientEnd());
        AppearanceSettings.put(context,"gradient",false);solid(ThemePalette.current().primaryColors());assertEquals(0xFFC22A70,AppearanceSettings.read(context).gradientEnd());AppearanceSettings.put(context,"gradient",true);assertArrayEquals(palette.primaryColors(),ThemePalette.current().primaryColors());
        Bundle legacy=new AppearanceSettings.Values(0,"vivid",false,false,"default",0).bundle();legacy.remove("gradient");legacy.remove("gradient_end");assertEquals(AppearanceSettings.DEFAULT,AppearanceSettings.from(legacy));
    }
    @Test public void endpointEditorCommitsBothDraftColorsAndRetainsThemAcrossRecreation(){
        Bundle saved=new Bundle();try(var c=Robolectric.buildActivity(ThemeSettingsActivity.class).setup().visible()){
            ThemeSettingsActivity a=c.get();layout(a.getWindow().getDecorView(),393,852);assertNull(a.root.findViewWithTag("theme_gradient_start"));assertNull(a.root.findViewWithTag("theme_gradient_end"));a.root.findViewWithTag("theme_gradient_add").performClick();ColorPickerDialog d=ReflectionHelpers.getField(a,"picker");d.getWindow().getDecorView().findViewWithTag("gradient_editor_end").performClick();((EditText)d.getWindow().getDecorView().findViewWithTag("color_hex")).setText("#A52C73");assertFalse(ThemePalette.current().options.gradient());assertEquals(0xFF22C59B,ThemePalette.current().options.gradientEnd());a.onSaveInstanceState(saved);
        }
        try(var c=Robolectric.buildActivity(ThemeSettingsActivity.class).create(saved).start().resume().visible()){
            ColorPickerDialog d=ReflectionHelpers.getField(c.get(),"picker");assertEquals("#A52C73",((EditText)d.getWindow().getDecorView().findViewWithTag("color_hex")).getText().toString());d.getWindow().getDecorView().findViewWithTag("gradient_editor_start").performClick();((EditText)d.getWindow().getDecorView().findViewWithTag("color_hex")).setText("#3155C8");d.getWindow().getDecorView().findViewWithTag("color_save").performClick();assertTrue(ThemePalette.current().options.gradient());assertEquals(0xFF3155C8,ThemePalette.current().options.seed());assertEquals(0xFFA52C73,ThemePalette.current().options.gradientEnd());assertEquals(1,ThemeSwatches.read(context).size());
        }
    }
    @Test public void rapidRetargetStartsFromTheVisibleColorsAndKeepsTheSameMaterial(){
        org.robolectric.shadows.ShadowChoreographer.setPaused(true);org.robolectric.shadows.ShadowChoreographer.setFrameDelay(java.time.Duration.ofMillis(16));
        try(var c=Robolectric.buildActivity(ThemeSettingsActivity.class).setup().visible()){
            ThemeSettingsActivity a=c.get();layout(a.getWindow().getDecorView(),393,852);motion(true);View root=a.root,card=root.findViewWithTag("theme_preview_card");Object material=card.getBackground();float elevation=card.getElevation();TextView title=root.findViewWithTag("theme_reset");int first=title.getCurrentTextColor();a.root.findViewWithTag("theme_color_2").performClick();ThemeRecolor recolor=ReflectionHelpers.getField(a,"recolor");ValueAnimator animation=ReflectionHelpers.getField(recolor,"animator");animation.setCurrentFraction(.35f);int visible=title.getCurrentTextColor();assertNotEquals(first,visible);assertNotEquals(ThemePalette.current().accent,visible);
            a.root.findViewWithTag("theme_color_7").performClick();animation=ReflectionHelpers.getField(recolor,"animator");animation.setCurrentFraction(0);assertEquals(visible,title.getCurrentTextColor());assertSame(root,a.root);assertSame(material,card.getBackground());assertEquals(elevation,card.getElevation(),0);assertNull(root.getForeground());assertEquals(1,root.getAlpha(),0);assertEquals(0,root.getTranslationY(),0);
            motion(false);animation.setCurrentFraction(.2f);assertEquals(ThemePalette.current().accent,title.getCurrentTextColor());assertNull(ReflectionHelpers.getField(recolor,"animator"));
            motion(true);a.root.findViewWithTag("theme_color_3").performClick();assertNotNull(ReflectionHelpers.getField(recolor,"animator"));c.pause().stop().destroy();assertNull(ReflectionHelpers.getField(recolor,"animator"));
        }
    }
    @Test public void fourStylesHandleBothGradientEndpointsAndKeepSemanticColors(){
        for(boolean dark:new boolean[]{false,true})for(String style:new String[]{"vivid","ambient","soft","mono"}){
            ThemePalette p=ThemePalette.preview(dark,new AppearanceSettings.Values(0xFF3155CC,style,false,false,"default",0,true,0xFFC52B77));assertEquals(0xFFE34D63,ThemePalette.ERROR);assertEquals(0xFFE5A735,ThemePalette.GAME_COC);assertTrue(contrast(p.secondary,p.onAccent)>=4.5);if(style.equals("mono"))for(int color:p.primaryColors()){assertEquals(Color.red(color),Color.green(color));assertEquals(Color.green(color),Color.blue(color));}
        }
    }
    private double contrast(int a,int b){double x=ThemePalette.luminance(a),y=ThemePalette.luminance(b);return (Math.max(x,y)+.05)/(Math.min(x,y)+.05);}
    @Test public void nativeGradientAndSolidCardsRenderInBothAppearances()throws Exception{
        for(String mode:new String[]{"light","dark"}){ThemePalette.appearance(context,mode);try(var c=Robolectric.buildActivity(ThemeSettingsActivity.class).setup().visible()){
            ThemeSettingsActivity a=c.get();render(a,"gradient129-"+mode+"-off");a.root.findViewWithTag("theme_color_2").performClick();((Switch)a.root.findViewWithTag("theme_gradient_toggle")).setChecked(true);render(a,"gradient129-"+mode+"-on");View root=a.root;a.root.findViewWithTag("theme_style").performClick();PopupWindow popup=ReflectionHelpers.getField(a,"stylePopup");popup.getContentView().findViewWithTag("style_option_ambient").performClick();assertSame(root,a.root);render(a,"gradient129-"+mode+"-ambient");((Switch)a.root.findViewWithTag("theme_gradient_toggle")).setChecked(false);assertEquals(View.VISIBLE,root.findViewWithTag("theme_gradient_details").getVisibility());solid(ThemePalette.current().primaryColors());
        }AppearanceSettings.reset(context);}
    }
}
