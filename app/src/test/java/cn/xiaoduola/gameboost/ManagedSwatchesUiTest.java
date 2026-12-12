package cn.xiaoduola.gameboost;

import android.animation.ValueAnimator;
import android.app.AlertDialog;
import android.content.Context;
import android.graphics.*;
import android.os.Bundle;
import android.os.Looper;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.util.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.shadows.ShadowAlertDialog;
import org.robolectric.util.ReflectionHelpers;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35,qualifiers="w393dp-h852dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class ManagedSwatchesUiTest {
    private Context context;
    @Before public void setup(){context=RuntimeEnvironment.getApplication();AppearanceSettings.reset(context);ThemePalette.appearance(context,"light");ReflectionHelpers.setStaticField(ValueAnimator.class,"sDurationScale",0f);}
    @After public void cleanup(){AppearanceSettings.reset(context);ReflectionHelpers.setStaticField(ValueAnimator.class,"sDurationScale",1f);}
    private void layout(View view,int w,int h){Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(16));view.measure(View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(h,View.MeasureSpec.EXACTLY));view.layout(0,0,w,h);NativeRender.prepare(view);}
    private void write(Bitmap image,String name)throws Exception{String folder=System.getProperty("gb.qa.output");if(folder!=null)try(var output=new FileOutputStream(new File(folder,name+".png"))){image.compress(Bitmap.CompressFormat.PNG,100,output);}}
    private void render(View view,int w,int h,String name)throws Exception{layout(view,w,h);Bitmap image=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);NativeRender.draw(view,new Canvas(image));write(image,name);image.recycle();}
    private void modal(ThemeSettingsActivity a,ColorPickerDialog dialog,String name)throws Exception{View page=a.getWindow().getDecorView(),sheet=dialog.getWindow().getDecorView();layout(page,393,852);layout(sheet,393,740);Bitmap image=Bitmap.createBitmap(393,852,Bitmap.Config.ARGB_8888);Canvas canvas=new Canvas(image);NativeRender.draw(page,canvas);canvas.drawColor(Math.round(dialog.getWindow().getAttributes().dimAmount*255)<<24);canvas.translate(0,852-sheet.getHeight()+sheet.getTranslationY());NativeRender.draw(sheet,canvas);write(image,name);image.recycle();}
    private void full(ThemeSettingsActivity a,String name)throws Exception{layout(a.getWindow().getDecorView(),393,852);render(a.getWindow().getDecorView(),393,a.content.getMeasuredHeight()+105,name);}
    private ColorPickerDialog picker(ThemeSettingsActivity a){ColorPickerDialog dialog=ReflectionHelpers.getField(a,"picker");layout(dialog.getWindow().getDecorView(),393,740);return dialog;}
    private void hex(ColorPickerDialog dialog,String value){((EditText)dialog.getWindow().getDecorView().findViewWithTag("color_hex")).setText(value);}
    private void drag(SeekBar bar,int percent){float x=bar.getPaddingLeft()+(bar.getWidth()-bar.getPaddingLeft()-bar.getPaddingRight())*percent/100f;long now=android.os.SystemClock.uptimeMillis();for(int action:new int[]{MotionEvent.ACTION_DOWN,MotionEvent.ACTION_UP}){MotionEvent e=MotionEvent.obtain(now,now,action,x,bar.getHeight()/2f,0);bar.dispatchTouchEvent(e);e.recycle();}}
    private View saved(ThemeSettingsActivity a,ThemeSwatches.Swatch swatch){return a.root.findViewWithTag(swatch.gradient()?"theme_gradient_custom_"+swatch.id():String.format(Locale.ROOT,"theme_color_custom_%06X",swatch.start()&0xFFFFFF));}
    @Test public void weightedRampPersistsAndBothExtremesAreSolid(){
        int[] first=GradientColors.ramp(Color.RED,Color.BLUE,80),second=GradientColors.ramp(Color.RED,Color.BLUE,20);int a=GradientColors.sample(first,.5f),b=GradientColors.sample(second,.5f);assertTrue(Color.red(a)>Color.red(b));assertTrue(Color.blue(a)<Color.blue(b));assertArrayEquals(new int[]{Color.BLUE,Color.BLUE},GradientColors.ramp(Color.RED,Color.BLUE,0));assertArrayEquals(new int[]{Color.RED,Color.RED},GradientColors.ramp(Color.RED,Color.BLUE,100));
        AppearanceSettings.selectColors(context,0xFF3555CC,0xFFC52B77,75,true,null);Bundle snapshot=context.getContentResolver().call(android.net.Uri.parse("content://"+context.getPackageName()+".theme"),"palette",null,null);assertEquals(75,AppearanceSettings.from(snapshot.getBundle("custom")).gradientRatio());assertEquals(17,ThemePalette.current().primaryColors().length);AppearanceSettings.put(context,"gradient_ratio",900);assertEquals(100,ThemePalette.current().options.gradientRatio());
    }
    @Test public void legacyColorsMigrateAndOnlySavedEntriesAreMutable(){
        context.getSharedPreferences(AppearanceSettings.STORE,0).edit().putString("custom_colors","8748EB,invalid,8748eb,16A59D").apply();assertEquals(2,ThemeSwatches.read(context).size());ThemeSwatches.Swatch old=ThemeSwatches.read(context).get(0);ThemeSwatches.Swatch edited=ThemeSwatches.save(context,old.id(),0xFF223355,0xFF884477,73,true);assertEquals(old.id(),edited.id());assertEquals(2,ThemeSwatches.read(context).size());ThemeSwatches.delete(context,"base_0");assertEquals(2,ThemeSwatches.read(context).size());ThemeSwatches.delete(context,edited.id());assertEquals(1,ThemeSwatches.read(context).size());assertFalse(context.getSharedPreferences(AppearanceSettings.STORE,0).contains("custom_colors"));
        for(int i=0;i<ThemeSwatches.LIMIT-1;i++)ThemeSwatches.save(context,null,0xFF000000+i,0xFF334455,50,true);assertEquals(ThemeSwatches.LIMIT,ThemeSwatches.read(context).size());org.junit.Assert.assertThrows(IllegalStateException.class,()->ThemeSwatches.save(context,null,0xFFFFEE11,0xFF118877,50,true));assertEquals(ThemeSwatches.LIMIT,ThemeSwatches.read(context).size());ThemeSwatches.Swatch current=ThemeSwatches.read(context).get(0);ThemeSwatches.save(context,null,current.start(),current.end(),current.ratio(),true);assertEquals(ThemeSwatches.LIMIT,ThemeSwatches.read(context).size());
    }
    @Test public void gradientEditorSavesToTheLeftAndBasicSwatchesCannotBeDeleted()throws Exception{
        try(var c=Robolectric.buildActivity(ThemeSettingsActivity.class).setup().visible()){
            ThemeSettingsActivity a=c.get();layout(a.getWindow().getDecorView(),393,852);View root=a.root,card=root.findViewWithTag("theme_gradient_card");assertNull(card.findViewWithTag("theme_gradient_start"));assertNull(card.findViewWithTag("theme_gradient_end"));for(int i=0;i<9;i++)assertFalse(root.findViewWithTag("theme_color_"+i).performLongClick());
            View add=root.findViewWithTag("theme_gradient_add");assertEquals(6,((ViewGroup)add.getParent()).indexOfChild(add));add.performClick();ColorPickerDialog dialog=picker(a);hex(dialog,"#3355CC");dialog.getWindow().getDecorView().findViewWithTag("gradient_editor_end").performClick();hex(dialog,"#D42E79");SeekBar slider=dialog.getWindow().getDecorView().findViewWithTag("gradient_ratio_slider");drag(slider,75);assertEquals(75,slider.getProgress(),1);assertFalse(ThemePalette.current().options.gradient());assertTrue(ThemeSwatches.read(context).isEmpty());modal(a,dialog,"swatches130-gradient-editor-light");dialog.getWindow().getDecorView().findViewWithTag("color_save").performClick();
            assertSame(root,a.root);assertSame(card,root.findViewWithTag("theme_gradient_card"));ThemeSwatches.Swatch swatch=ThemeSwatches.read(context).get(0);assertTrue(swatch.gradient());assertEquals(slider.getProgress(),swatch.ratio());assertNotNull(saved(a,swatch));assertTrue(ThemePalette.current().options.gradient());assertTrue(((Switch)root.findViewWithTag("theme_gradient_toggle")).isChecked());layout(a.getWindow().getDecorView(),393,852);View tile=saved(a,swatch);assertTrue(tile.getLeft()<root.findViewWithTag("theme_gradient_add").getLeft());full(a,"swatches130-saved-light");
            root.findViewWithTag("theme_color_7").performClick();assertFalse(ThemePalette.current().options.gradient());assertFalse(((Switch)root.findViewWithTag("theme_gradient_toggle")).isChecked());saved(a,swatch).performClick();assertTrue(ThemePalette.current().options.gradient());assertTrue(((Switch)root.findViewWithTag("theme_gradient_toggle")).isChecked());assertEquals(swatch.ratio(),ThemePalette.current().options.gradientRatio());((Switch)root.findViewWithTag("theme_gradient_toggle")).setChecked(false);assertEquals(View.VISIBLE,root.findViewWithTag("theme_gradient_details").getVisibility());assertEquals(swatch.end(),ThemePalette.current().options.gradientEnd());
        }
    }
    @Test public void longPressEditingReplacesThePresetAndDeletionNeedsConfirmation(){
        ThemeSwatches.Swatch custom=ThemeSwatches.save(context,null,0xFF8748EB,0xFF8748EB,50,false);ThemeSwatches.select(context,custom);
        try(var c=Robolectric.buildActivity(ThemeSettingsActivity.class).setup().visible()){
            ThemeSettingsActivity a=c.get();layout(a.getWindow().getDecorView(),393,852);saved(a,custom).performLongClick();PopupWindow menu=ReflectionHelpers.getField(a,"swatchMenu");menu.getContentView().findViewWithTag("swatch_edit").performClick();ColorPickerDialog dialog=picker(a);hex(dialog,"#A52C73");dialog.getWindow().getDecorView().findViewWithTag("color_save").performClick();assertEquals(1,ThemeSwatches.read(context).size());ThemeSwatches.Swatch updated=ThemeSwatches.read(context).get(0);assertEquals(custom.id(),updated.id());assertEquals(0xFFA52C73,updated.start());assertNotNull(saved(a,updated));layout(a.getWindow().getDecorView(),393,852);
            saved(a,updated).performLongClick();menu=ReflectionHelpers.getField(a,"swatchMenu");menu.getContentView().findViewWithTag("swatch_delete").performClick();AlertDialog confirm=ShadowAlertDialog.getLatestAlertDialog();assertTrue(confirm.isShowing());assertEquals(1,ThemeSwatches.read(context).size());confirm.getButton(AlertDialog.BUTTON_NEGATIVE).performClick();Shadows.shadowOf(Looper.getMainLooper()).idle();assertEquals(1,ThemeSwatches.read(context).size());
            saved(a,updated).performLongClick();menu=ReflectionHelpers.getField(a,"swatchMenu");menu.getContentView().findViewWithTag("swatch_delete").performClick();confirm=ShadowAlertDialog.getLatestAlertDialog();int applied=ThemePalette.current().options.seed();confirm.getButton(AlertDialog.BUTTON_POSITIVE).performClick();Shadows.shadowOf(Looper.getMainLooper()).idle();assertTrue(ThemeSwatches.read(context).isEmpty());assertEquals(applied,ThemePalette.current().options.seed());assertNull(saved(a,updated));
        }
    }
    @Test public void selectionTintsCanvasAndCardsAcrossPagesAndBothAppearances()throws Exception{
        HashSet<Integer> canvases=new HashSet<>(),cards=new HashSet<>();
        for(int color:new int[]{0xFFFFCF15,0xFF32BF59,0xFFF52362}){AppearanceSettings.selectColors(context,color,0xFF22C59B,50,false,null);ThemePalette p=ThemePalette.current();canvases.add(p.bg);cards.add(p.surface);assertTrue(ThemePalette.luminance(p.bg)>.75);assertTrue(ThemePalette.luminance(p.surface)>.90);try(var c=Robolectric.buildActivity(ThemeSettingsActivity.class).setup().visible()){full(c.get(),String.format(Locale.ROOT,"swatches130-canvas-%06X",color&0xFFFFFF));}}
        assertEquals(3,canvases.size());assertEquals(3,cards.size());
        ThemePalette.appearance(context,"dark");ThemeSwatches.Swatch swatch=ThemeSwatches.save(context,null,0xFF3355CC,0xFFD42E79,75,true);ThemeSwatches.select(context,swatch);try(var c=Robolectric.buildActivity(ThemeSettingsActivity.class).setup().visible()){full(c.get(),"swatches130-saved-dark");c.get().root.findViewWithTag("theme_gradient_add").performClick();ColorPickerDialog dialog=picker(c.get());modal(c.get(),dialog,"swatches130-gradient-editor-dark");dialog.dismiss();}
        ThemePalette.appearance(context,"light");AppearanceSettings.selectColors(context,0xFFF52362,0xFF22C59B,50,false,null);try(var c=Robolectric.buildActivity(MainActivity.class).create().start().visible()){render(c.get().getWindow().getDecorView(),393,852,"swatches130-home-pink");}try(var c=Robolectric.buildActivity(AboutActivity.class).create().start().visible()){render(c.get().getWindow().getDecorView(),393,852,"swatches130-about-pink");}
    }
    @Test public void editorRatioAndBothColorsSurviveRecreationWithoutCommitting(){
        Bundle saved=new Bundle();try(var c=Robolectric.buildActivity(ThemeSettingsActivity.class).setup().visible()){
            c.get().root.findViewWithTag("theme_gradient_add").performClick();ColorPickerDialog dialog=picker(c.get());hex(dialog,"#3555CC");dialog.getWindow().getDecorView().findViewWithTag("gradient_editor_end").performClick();hex(dialog,"#C52B77");drag(dialog.getWindow().getDecorView().findViewWithTag("gradient_ratio_slider"),25);dialog.getWindow().getDecorView().findViewWithTag("color_tabs").findViewWithTag("segment_2").performClick();c.get().onSaveInstanceState(saved);
        }
        try(var c=Robolectric.buildActivity(ThemeSettingsActivity.class).create(saved).start().resume().visible()){
            ColorPickerDialog dialog=picker(c.get());assertEquals("#C52B77",((EditText)dialog.getWindow().getDecorView().findViewWithTag("color_hex")).getText().toString());assertEquals(25,((SeekBar)dialog.getWindow().getDecorView().findViewWithTag("gradient_ratio_slider")).getProgress(),1);dialog.getWindow().getDecorView().findViewWithTag("color_cancel").performClick();assertFalse(ThemePalette.current().options.gradient());assertTrue(ThemeSwatches.read(context).isEmpty());
        }
    }
    private void withinWidth(View view){if(view.getVisibility()!=View.VISIBLE)return;if(view instanceof ViewGroup group)for(int i=0;i<group.getChildCount();i++){View child=group.getChildAt(i);assertTrue(child.getClass()+" left",child.getLeft()>=-1);assertTrue(child.getClass()+" right",child.getRight()<=view.getWidth()+1);withinWidth(child);}}
    @Test public void narrowAndLandscapeGradientEditorsKeepTheirControlsWithinTheViewport(){
        for(int[] size:new int[][]{{320,640},{852,393}}){RuntimeEnvironment.setQualifiers("w"+size[0]+"dp-h"+size[1]+"dp-mdpi");AppearanceSettings.put(context,"percent",150);try(var c=Robolectric.buildActivity(ThemeSettingsActivity.class).setup().visible()){
            ThemeSettingsActivity a=c.get();layout(a.getWindow().getDecorView(),size[0],size[1]);withinWidth(a.content);a.root.findViewWithTag("theme_gradient_add").performClick();ColorPickerDialog dialog=ReflectionHelpers.getField(a,"picker");WindowManager.LayoutParams attributes=dialog.getWindow().getAttributes();View sheet=dialog.getWindow().getDecorView();layout(sheet,attributes.width,attributes.height);withinWidth(sheet);assertNotNull(sheet.findViewWithTag("gradient_ratio_slider"));assertTrue(sheet.findViewWithTag("color_save").getHeight()>=42);dialog.dismiss();
        }}
    }
}
