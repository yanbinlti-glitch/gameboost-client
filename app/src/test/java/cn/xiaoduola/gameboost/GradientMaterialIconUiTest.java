package cn.xiaoduola.gameboost;

import android.animation.ValueAnimator;
import android.content.*;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.util.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.util.ReflectionHelpers;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35,qualifiers="w393dp-h852dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class GradientMaterialIconUiTest {
    private Context context;
    @Before public void setup(){context=RuntimeEnvironment.getApplication();AppearanceSettings.reset(context);ThemePalette.appearance(context,"light");ReflectionHelpers.setStaticField(ValueAnimator.class,"sDurationScale",0f);}
    @After public void cleanup(){AppearanceSettings.reset(context);ReflectionHelpers.setStaticField(ValueAnimator.class,"sDurationScale",1f);}
    private void colors(int ratio){AppearanceSettings.selectColors(context,0xFF235BDD,0xFFEC2A78,ratio,true,null);}
    private void layout(View view,int w,int h){Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(16));view.measure(View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(h,View.MeasureSpec.EXACTLY));view.layout(0,0,w,h);NativeRender.prepare(view);}
    private void write(Bitmap image,String name)throws Exception{String folder=System.getProperty("gb.qa.output");if(folder!=null)try(var output=new FileOutputStream(new File(folder,name+".png"))){image.compress(Bitmap.CompressFormat.PNG,100,output);}}
    private Bitmap render(View view,int w,int h,String name)throws Exception{layout(view,w,h);Bitmap image=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);NativeRender.draw(view,new Canvas(image));if(name!=null)write(image,name);return image;}
    private int[] ramp(View view){return ((GradientDrawable)view.getBackground()).getColors();}
    private int ink(View badge){return ((IconView)((FrameLayout)badge).getChildAt(0)).color();}
    @Test public void canvasCardsAndInsetsUseBothColorsAndRestoreTheirSolidMaterial(){
        for(String mode:new String[]{"light","dark"}){ThemePalette.appearance(context,mode);colors(50);ThemePalette p=ThemePalette.current();assertNotEquals(p.canvasColors()[0],p.canvasColors()[1]);assertNotEquals(p.cardColors()[0],p.cardColors()[1]);assertArrayEquals(p.canvasColors(),((GradientDrawable)GlassStyle.background(context)).getColors());assertArrayEquals(p.cardColors(),((GradientDrawable)GlassStyle.surface(context,20,GlassStyle.NORMAL)).getColors());assertArrayEquals(p.wellColors(),((GradientDrawable)GlassStyle.inset(context,12)).getColors());
            colors(80);int first=GradientColors.sample(ThemePalette.current().canvasColors(),.5f);colors(20);assertNotEquals(first,GradientColors.sample(ThemePalette.current().canvasColors(),.5f));AppearanceSettings.put(context,"gradient",false);int[] background=((GradientDrawable)GlassStyle.background(context)).getColors();assertEquals(background[0],background[1]);assertEquals(ThemePalette.current().bg,background[0]);
        }
    }
    @Test public void retainedFunctionalIconsAndTheirTilesStayOriginalAcrossThemeColors(){
        for(String mode:new String[]{"light","dark"}){AppearanceSettings.reset(context);ThemePalette.appearance(context,mode);String[] names={"key","envelope","chat","devices","settings","info"};int[] original=new int[names.length];int[][] tiles=new int[names.length][];for(int i=0;i<names.length;i++){View badge=SoftUi.badge(context,names[i]);original[i]=ink(badge);tiles[i]=ramp(badge);}
            colors(70);AppearanceSettings.put(context,"keep_icons",true);for(int i=0;i<names.length;i++){View badge=SoftUi.badge(context,names[i]);assertEquals(names[i],original[i],ink(badge));assertArrayEquals(tiles[i],ramp(badge));}
            AppearanceSettings.selectColors(context,0xFF36A969,0xFFC28B23,25,true,null);for(int i=0;i<names.length;i++){View badge=SoftUi.badge(context,names[i]);assertEquals(original[i],ink(badge));assertArrayEquals(tiles[i],ramp(badge));}
            AppearanceSettings.put(context,"keep_icons",false);assertNotEquals(original[0],ink(SoftUi.badge(context,"key")));Switch control=new Switch(context);control.setChecked(true);new PaletteWidgets().apply(control);assertEquals(ThemePalette.current().accent,control.getThumbTintList().getColorForState(new int[]{android.R.attr.state_checked},0));
        }
    }
    @Test public void iconPreferenceSyncsAndSurvivesSwatchSelectionWithoutEnteringThePreset(){
        colors(75);AppearanceSettings.put(context,"keep_icons",true);Bundle snapshot=context.getContentResolver().call(android.net.Uri.parse("content://"+context.getPackageName()+".theme"),"palette",null,null);assertTrue(AppearanceSettings.from(snapshot.getBundle("custom")).keepIcons());try(var host=Robolectric.buildActivity(android.app.Activity.class).setup().visible()){ThemeApplication.systemBars(host.get());assertEquals(Color.TRANSPARENT,host.get().getWindow().getStatusBarColor());AppearanceSettings.put(context,"gradient",false);ThemeApplication.systemBars(host.get());assertArrayEquals(ThemePalette.current().canvasColors(),((GradientDrawable)Shadows.shadowOf(host.get().getWindow()).getBackgroundDrawable()).getColors());AppearanceSettings.put(context,"gradient",true);}
        Bundle legacy=AppearanceSettings.DEFAULT.bundle();legacy.remove("keep_icons");assertFalse(AppearanceSettings.from(legacy).keepIcons());ThemeSwatches.Swatch swatch=ThemeSwatches.save(context,null,0xFF3355CC,0xFFAC3378,30,true);ThemeSwatches.select(context,swatch);assertTrue(ThemePalette.current().options.keepIcons());
        try(var c=Robolectric.buildActivity(ThemeSettingsActivity.class).setup().visible()){ThemeSettingsActivity a=c.get();layout(a.root,393,852);View root=a.root;Object material=root.findViewWithTag("theme_preview_card").getBackground();Switch toggle=root.findViewWithTag("theme_keep_icons");assertTrue(toggle.isChecked());toggle.setChecked(false);assertFalse(ThemePalette.current().options.keepIcons());assertSame(root,a.root);assertSame(material,root.findViewWithTag("theme_preview_card").getBackground());assertTrue(((Switch)root.findViewWithTag("theme_gradient_toggle")).isChecked());assertNull(root.getForeground());assertEquals(0,a.getWindow().getStatusBarColor());toggle.setChecked(true);a.root.findViewWithTag("theme_color_add").performClick();ColorPickerDialog dialog=ReflectionHelpers.getField(a,"picker");((EditText)dialog.getWindow().getDecorView().findViewWithTag("color_hex")).setText("#8748EB");dialog.getWindow().getDecorView().findViewWithTag("color_save").performClick();assertTrue(ThemePalette.current().options.keepIcons());assertFalse(ThemePalette.current().options.gradient());}
    }
    @Test public void nativeProfileAndSettingsShowGradientMaterialsWithOriginalIcons()throws Exception{
        for(String mode:new String[]{"light","dark"})for(boolean keep:new boolean[]{false,true}){AppearanceSettings.reset(context);ThemePalette.appearance(context,mode);colors(65);AppearanceSettings.put(context,"keep_icons",keep);Intent intent=new Intent(context,MainActivity.class).putExtra("tab",3);
            try(var c=Robolectric.buildActivity(MainActivity.class,intent).create().start().visible()){Bitmap image=render(c.get().getWindow().getDecorView(),393,852,"material131-profile-"+mode+"-"+(keep?"original":"themed"));image.recycle();assertNotNull(c.get().getWindow().getDecorView().findViewWithTag("functional_icon_badge_envelope"));}
            if(keep)try(var c=Robolectric.buildActivity(ThemeSettingsActivity.class).setup().visible()){ThemeSettingsActivity a=c.get();layout(a.getWindow().getDecorView(),393,852);Bitmap image=render(a.getWindow().getDecorView(),393,a.content.getMeasuredHeight()+105,"material131-settings-"+mode);image.recycle();}
        }
    }
    @Test public void frostedHeaderRetainsTheHorizontalGradientWhenScrolled()throws Exception{
        colors(50);try(var c=Robolectric.buildActivity(FrostedHeaderUiTest.ListPage.class).setup().visible()){FrostedHeaderUiTest.ListPage page=c.get();View decor=page.getWindow().getDecorView();layout(decor,393,740);View title=decor.findViewWithTag("page_title");int top=title.getTop();((ScrollView)page.content.getParent()).scrollTo(0,220);Bitmap image=render(decor,393,740,"material131-gradient-header");View fog=decor.findViewWithTag("header_fog");Bitmap sampled=ReflectionHelpers.getField(fog,"bitmap");assertNotNull(sampled);assertNotEquals(sampled.getPixel(1,1),sampled.getPixel(sampled.getWidth()-2,1));assertEquals(top,title.getTop());image.recycle();}
    }
    @Test public void gradientMaterialRetargetKeepsTheSameDrawableAndNoForegroundOverlay(){
        try(var c=Robolectric.buildActivity(ThemeSettingsActivity.class).setup().visible()){ThemeSettingsActivity a=c.get();layout(a.getWindow().getDecorView(),393,852);View root=a.root,card=root.findViewWithTag("theme_preview_card");Object background=root.getBackground(),face=card.getBackground();colors(70);ReflectionHelpers.callInstanceMethod(a,"colorsChanged");assertSame(background,root.getBackground());assertSame(face,card.getBackground());assertArrayEquals(ThemePalette.current().canvasColors(),ramp(root));assertArrayEquals(ThemePalette.current().cardColors(),ramp(card));assertTrue(ThemeWindowMaterial.managed(a));java.util.Map<android.view.Window,PaletteGradientDrawable> windows=ReflectionHelpers.getStaticField(ThemeWindowMaterial.class,"materials");assertArrayEquals(ThemePalette.current().canvasColors(),windows.get(a.getWindow()).getColors());assertSame(windows.get(a.getWindow()),Shadows.shadowOf(a.getWindow()).getBackgroundDrawable());assertNull(root.getForeground());assertEquals(1,root.getAlpha(),0);}
    }
}
