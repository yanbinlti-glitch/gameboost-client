package cn.xiaoduola.gameboost;

import android.animation.ValueAnimator;
import android.app.Dialog;
import android.content.Context;
import android.graphics.*;
import android.os.Bundle;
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
public class AppearanceCustomizationTest {
    private Context context;
    @Before public void setup(){context=RuntimeEnvironment.getApplication();context.getSharedPreferences("theme_custom",0).edit().clear().commit();context.getSharedPreferences("theme_palette",0).edit().clear().commit();ThemePalette.appearance(context,"light");ReflectionHelpers.setStaticField(ValueAnimator.class,"sDurationScale",0f);}
    @After public void cleanup(){context.getSharedPreferences("theme_custom",0).edit().clear().commit();context.getSharedPreferences("theme_palette",0).edit().clear().commit();ThemePalette.reload(context);ReflectionHelpers.setStaticField(ValueAnimator.class,"sDurationScale",1f);}
    private void layout(View view,int w,int h){view.measure(View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(h,View.MeasureSpec.EXACTLY));view.layout(0,0,w,h);view.setAlpha(1);NativeRender.prepare(view);}
    private void write(Bitmap image,String name)throws Exception{String path=System.getProperty("gb.qa.output");if(path!=null)try(var out=new FileOutputStream(new File(path,name+".png"))){image.compress(Bitmap.CompressFormat.PNG,100,out);}}
    private void render(View view,int width,int height,String name)throws Exception{layout(view,width,height);Bitmap image=Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888);NativeRender.draw(view,new Canvas(image));write(image,name);image.recycle();}
    private String text(View view){String result=view instanceof TextView t?t.getText().toString():"";if(view instanceof ViewGroup g)for(int i=0;i<g.getChildCount();i++)result+="\n"+text(g.getChildAt(i));return result;}
    private void within(View view){if(view.getVisibility()!=View.VISIBLE)return;if(view instanceof ViewGroup group)for(int i=0;i<group.getChildCount();i++){View child=group.getChildAt(i);assertTrue(child.getClass()+" left",child.getLeft()>=-1);assertTrue(child.getClass()+" right: "+child.getRight()+" > "+view.getWidth(),child.getRight()<=view.getWidth()+1);within(child);}}
    @Test public void preferencesPersistAndPublishOnlyWhenValuesChange(){
        long revision=ThemePalette.revision();ThemePalette.reload(context);assertEquals(revision,ThemePalette.revision());AppearanceSettings.put(context,"seed",0xFFAF30D8);assertEquals(0xFFAF30D8,ThemePalette.current().options.seed());assertFalse(ThemePalette.followsGame(context));long changed=ThemePalette.revision();AppearanceSettings.put(context,"seed",0xFFAF30D8);assertEquals(changed,ThemePalette.revision());ThemePalette.reload(context);assertEquals(changed,ThemePalette.revision());assertEquals(AppearanceSettings.read(context),ThemePalette.current().options);
        ThemePalette.appearance(context,"dark");assertTrue(ThemePalette.luminance(ThemePalette.current().bg)<.03);assertNotEquals(ThemePalette.current().bg,ThemePalette.current().surface);assertTrue(ThemePalette.current().dark);ThemePalette.appearance(context,"light");AppearanceSettings.reset(context);assertEquals(AppearanceSettings.DEFAULT,ThemePalette.current().options);assertEquals("system",ThemePalette.appearance(context));
    }
    @Test public void appearanceModeChangesNotifyOtherPagesEvenWhenResolvedColorsMatch(){
        ThemePalette.appearance(context,"light");int background=ThemePalette.current().bg;long before=ThemePalette.revision();ThemePalette.appearance(context,"system");assertEquals(background,ThemePalette.current().bg);assertTrue(ThemePalette.revision()>before);long after=ThemePalette.revision();ThemePalette.reload(context);assertEquals(after,ThemePalette.revision());
    }
    @Test public void colorStylesRemainDistinctAndSemanticColorsDoNotChange(){
        AppearanceSettings.put(context,"seed",0xFFE66A21);int bright=ThemePalette.current().accent;AppearanceSettings.put(context,"style","soft");assertNotEquals(bright,ThemePalette.current().accent);AppearanceSettings.put(context,"style","ambient");assertNotEquals(0xFFEEF2F7,ThemePalette.current().bg);AppearanceSettings.put(context,"style","mono");int neutral=ThemePalette.current().accent;assertTrue(Math.abs(Color.red(neutral)-Color.green(neutral))<30);assertEquals(0xFFE34D63,ThemePalette.ERROR);assertEquals(0xFFE5A735,ThemePalette.GAME_COC);
        AppearanceSettings.put(context,"percent",900);assertEquals(150,ThemePalette.current().options.percent());
    }
    @Test public void providerExportsFullPresentationWithoutAccountData(){
        AppearanceSettings.put(context,"seed",0xFF8A35C6);AppearanceSettings.put(context,"percent",125);AppearanceSettings.put(context,"fixed",true);Bundle bundle=context.getContentResolver().call(android.net.Uri.parse("content://"+context.getPackageName()+".theme"),"palette",null,null);assertNotNull(bundle);assertEquals(AppearanceSettings.read(context),AppearanceSettings.from(bundle.getBundle("custom")));assertFalse(bundle.containsKey("token"));assertFalse(bundle.containsKey("email"));
    }
    @Test public void replacementPageContainsAllOptionsAndRemovesTheOldGameSwitch()throws Exception{
        for(String mode:new String[]{"light","dark"}){ThemePalette.appearance(context,mode);try(var c=Robolectric.buildActivity(ThemeSettingsActivity.class).create().start().visible()){
            ThemeSettingsActivity a=c.get();View decor=a.getWindow().getDecorView();render(decor,393,852,"custom126-"+mode+"-top");assertNull(decor.findViewWithTag("theme_follow"));assertNull(decor.findViewWithTag("theme_coc"));for(String label:new String[]{"主题模式","主题色彩","配色风格","底栏","选项卡动画","字体","文本缩放"})assertTrue(label,text(decor).contains(label));
            assertNotNull(decor.findViewWithTag("theme_color_add"));render(decor,393,a.content.getMeasuredHeight()+110,"custom126-"+mode+"-full");within(a.content);
            a.content.findViewWithTag("theme_nav_fixed").performClick();assertTrue(ThemePalette.current().options.fixed());a.content.findViewWithTag("theme_tabs_fade").performClick();assertTrue(ThemePalette.current().options.fade());assertNull(a.content.findViewWithTag("theme_glass_2"));assertNull(a.content.findViewWithTag("theme_black_pure"));
        }AppearanceSettings.reset(context);}
    }
    private void modal(ThemeSettingsActivity a,String name)throws Exception{View background=a.getWindow().getDecorView();layout(background,393,852);Dialog dialog=ReflectionHelpers.getField(a,"picker");View view=dialog.getWindow().getDecorView();int width=dialog.getWindow().getAttributes().width,height=dialog.getWindow().getAttributes().height;layout(view,width,height);Bitmap image=Bitmap.createBitmap(393,852,Bitmap.Config.ARGB_8888);Canvas canvas=new Canvas(image);NativeRender.draw(background,canvas);canvas.drawColor(0x40000000);canvas.translate((393-width)/2f,852-height);NativeRender.draw(view,canvas);write(image,name);image.recycle();}
    @Test public void pickerSharesOneDraftAcrossModesAndOnlyConfirmationCommits()throws Exception{
        for(String mode:new String[]{"light","dark"}){ThemePalette.appearance(context,mode);try(var c=Robolectric.buildActivity(ThemeSettingsActivity.class).create().start().visible()){
            ThemeSettingsActivity a=c.get();a.content.findViewWithTag("theme_color_add").performClick();Dialog dialog=ReflectionHelpers.getField(a,"picker");EditText hex=dialog.getWindow().getDecorView().findViewWithTag("color_hex");hex.setText("#8748EB");assertEquals(0,ThemePalette.current().options.seed());modal(a,"custom126-"+mode+"-color-grid");
            for(int tab=1;tab<=2;tab++){View tabs=dialog.getWindow().getDecorView().findViewWithTag("color_tabs");tabs.findViewWithTag("segment_"+tab).performClick();dialog=ReflectionHelpers.getField(a,"picker");assertEquals("#8748EB",((EditText)dialog.getWindow().getDecorView().findViewWithTag("color_hex")).getText().toString());modal(a,"custom126-"+mode+"-color-"+(tab==1?"spectrum":"sliders"));}
            dialog.getWindow().getDecorView().findViewWithTag("color_cancel").performClick();assertEquals(0,ThemePalette.current().options.seed());assertFalse(dialog.isShowing());a.content.findViewWithTag("theme_color_add").performClick();dialog=ReflectionHelpers.getField(a,"picker");hex=dialog.getWindow().getDecorView().findViewWithTag("color_hex");hex.setText("#ABC");dialog.getWindow().getDecorView().findViewWithTag("color_save").performClick();assertTrue(dialog.isShowing());assertNotNull(hex.getError());hex.setText("#8748EB");dialog.getWindow().getDecorView().findViewWithTag("color_save").performClick();assertEquals(0xFF8748EB,ThemePalette.current().options.seed());assertNotNull(a.content.findViewWithTag("theme_color_custom_8748EB"));assertTrue(AppearanceSettings.colors(context).contains(0xFF8748EB));assertFalse(dialog.isShowing());
        }AppearanceSettings.reset(context);}
    }
    @Test public void colorDraftSurvivesHostRecreationWithoutApplyingIt(){
        Bundle saved=new Bundle();try(var c=Robolectric.buildActivity(ThemeSettingsActivity.class).create().start().visible()){ThemeSettingsActivity a=c.get();a.content.findViewWithTag("theme_color_add").performClick();Dialog dialog=ReflectionHelpers.getField(a,"picker");((EditText)dialog.getWindow().getDecorView().findViewWithTag("color_hex")).setText("#16A59D");a.onSaveInstanceState(saved);}
        try(var c=Robolectric.buildActivity(ThemeSettingsActivity.class).create(saved).start().visible()){Dialog dialog=ReflectionHelpers.getField(c.get(),"picker");assertTrue(dialog.isShowing());assertEquals("#16A59D",((EditText)dialog.getWindow().getDecorView().findViewWithTag("color_hex")).getText().toString());assertEquals(0,ThemePalette.current().options.seed());c.stop().destroy();assertFalse(dialog.isShowing());}
    }
    @Test public void customTypeAndSizeUseActivityResourcesAndKeepNumericAlignment()throws Exception{
        AppearanceSettings.put(context,"font","serif");AppearanceSettings.put(context,"percent",125);try(var c=Robolectric.buildActivity(ThemeSettingsActivity.class).create().start().visible()){
            assertEquals(1.25f,c.get().getResources().getConfiguration().fontScale,.001f);View decor=c.get().getWindow().getDecorView();render(decor,393,852,"custom126-font125");TextView title=decor.findViewWithTag("page_title");assertEquals(android.graphics.Typeface.create("serif",android.graphics.Typeface.BOLD),title.getTypeface());TextView number=new TextView(c.get());number.setTypeface(android.graphics.Typeface.MONOSPACE);UiTypography.apply(number);assertEquals(android.graphics.Typeface.MONOSPACE,number.getTypeface());}
        try(var c=Robolectric.buildActivity(FontSettingsActivity.class).create().start().visible()){View decor=c.get().getWindow().getDecorView();render(decor,393,852,"custom126-fonts");EditText search=decor.findViewWithTag("font_search");search.setText("serif");assertTrue(text(c.get().content).contains("serif"));assertFalse(text(c.get().content).contains("casual"));}
    }
    @Test public void narrowAndLandscapeEditorsRemainScrollableAndInsideTheirWidth()throws Exception{
        for(int[] size:new int[][]{{320,640},{852,393}}){RuntimeEnvironment.setQualifiers("w"+size[0]+"dp-h"+size[1]+"dp-mdpi");AppearanceSettings.put(context,"percent",150);try(var c=Robolectric.buildActivity(ThemeSettingsActivity.class).create().start().visible()){View decor=c.get().getWindow().getDecorView();render(decor,size[0],size[1],"custom126-"+size[0]+"-font150");within(c.get().content);}}
    }
    @Test public void nativeColorSliderUpdatesTheDraftAndScaleSliderPersistsOnRelease(){
        try(var c=Robolectric.buildActivity(ThemeSettingsActivity.class).create().start().visible()){
            ThemeSettingsActivity a=c.get();a.content.findViewWithTag("theme_color_add").performClick();Dialog d=ReflectionHelpers.getField(a,"picker");d.getWindow().getDecorView().findViewWithTag("color_tabs").findViewWithTag("segment_2").performClick();d=ReflectionHelpers.getField(a,"picker");View decor=d.getWindow().getDecorView();layout(decor,393,740);SeekBar hue=decor.findViewWithTag("color_slider_0");int original=hue.getProgress();long now=android.os.SystemClock.uptimeMillis();float x=hue.getWidth()*.2f,y=hue.getHeight()/2f;for(int event:new int[]{MotionEvent.ACTION_DOWN,MotionEvent.ACTION_UP}){MotionEvent touch=MotionEvent.obtain(now,now,event,x,y,0);hue.dispatchTouchEvent(touch);touch.recycle();}assertNotEquals(original,hue.getProgress());assertEquals(0,ThemePalette.current().options.seed());d.getWindow().getDecorView().findViewWithTag("color_save").performClick();assertNotEquals(0,ThemePalette.current().options.seed());
        }
    }
    @Test public void customDashboardRetainsSafeGeometryAndFadeHasNoVerticalMotion()throws Exception{
        AppearanceSettings.put(context,"seed",0xFF8748EB);AppearanceSettings.put(context,"fixed",true);AppearanceSettings.put(context,"fade",true);
        for(String mode:new String[]{"light","dark"}){ThemePalette.appearance(context,mode);try(var c=Robolectric.buildActivity(MainActivity.class).create().start().visible()){
            View decor=c.get().getWindow().getDecorView();render(decor,393,852,"custom126-home-"+mode);View bar=decor.findViewWithTag("bottom_nav");assertEquals(58,bar.getHeight());assertEquals(393,bar.getWidth());assertEquals(0,((LinearLayout.LayoutParams)bar.getLayoutParams()).leftMargin);assertEquals(0,((LinearLayout.LayoutParams)bar.getLayoutParams()).bottomMargin);View metrics=decor.findViewWithTag("metrics_status");assertNotNull(metrics);
        }}
        ReflectionHelpers.setStaticField(ValueAnimator.class,"sDurationScale",1f);org.robolectric.shadows.ShadowChoreographer.setPaused(true);
        try(var c=Robolectric.buildActivity(android.app.Activity.class).setup()){
            PageTransitionHost host=new PageTransitionHost(c.get());c.get().setContentView(host);View one=new View(c.get()),two=new View(c.get());host.show(one,0);layout(c.get().getWindow().getDecorView(),393,852);host.show(two,1);layout(c.get().getWindow().getDecorView(),393,852);host.getViewTreeObserver().dispatchOnPreDraw();ValueAnimator animator=ReflectionHelpers.getField(host,"animator");assertNotNull(animator);animator.setCurrentFraction(.5f);assertEquals(0,two.getTranslationY(),0);assertEquals(0,two.getTranslationX(),0);assertTrue(two.getAlpha()>0&&two.getAlpha()<1);assertEquals(1,one.getAlpha()+two.getAlpha(),.001f);host.finishTransition();assertEquals(1,two.getAlpha(),0);
        }finally{org.robolectric.shadows.ShadowChoreographer.setPaused(false);}
    }
}
