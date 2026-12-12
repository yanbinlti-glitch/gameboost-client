package cn.xiaoduola.gameboost;

import android.animation.ValueAnimator;
import android.app.Dialog;
import android.content.Context;
import android.graphics.*;
import android.graphics.drawable.BitmapDrawable;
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
public class ThemeDetailMotionUiTest {
    private Context context;
    @Before public void setup(){context=RuntimeEnvironment.getApplication();AppearanceSettings.reset(context);ThemePalette.appearance(context,"light");motion(false);}
    @After public void cleanup(){AppearanceSettings.reset(context);motion(true);org.robolectric.shadows.ShadowChoreographer.setPaused(false);}
    private void motion(boolean enabled){ReflectionHelpers.setStaticField(ValueAnimator.class,"sDurationScale",enabled?1f:0f);}
    private void frames(){motion(true);org.robolectric.shadows.ShadowChoreographer.setPaused(true);org.robolectric.shadows.ShadowChoreographer.setFrameDelay(java.time.Duration.ofMillis(16));}
    private void layout(View v,int width,int height){org.robolectric.Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(16));v.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(height,View.MeasureSpec.EXACTLY));v.layout(0,0,width,height);v.setAlpha(1);NativeRender.prepare(v);}
    private void write(Bitmap image,String name)throws Exception{String path=System.getProperty("gb.qa.output");if(path!=null){File file=new File(path,name+".png");file.getParentFile().mkdirs();try(var out=new FileOutputStream(file)){image.compress(Bitmap.CompressFormat.PNG,100,out);}}}
    private void capture(View view,int w,int h,String name)throws Exception{layout(view,w,h);Bitmap image=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);NativeRender.draw(view,new Canvas(image));write(image,name);image.recycle();}
    private void modal(ThemeSettingsActivity a,ColorPickerDialog dialog,String name)throws Exception{
        View background=a.getWindow().getDecorView(),content=dialog.getWindow().getDecorView();Bitmap image=Bitmap.createBitmap(393,852,Bitmap.Config.ARGB_8888);Canvas canvas=new Canvas(image);NativeRender.draw(background,canvas);canvas.drawColor(Math.round(dialog.getWindow().getAttributes().dimAmount*255)<<24);canvas.translate((393-content.getWidth())/2f,852-content.getHeight()+content.getTranslationY());NativeRender.draw(content,canvas);write(image,name);image.recycle();
    }
    private void focusColors(ThemeSettingsActivity a){layout(a.getWindow().getDecorView(),393,852);View add=a.content.findViewWithTag("theme_color_add");Rect rect=new Rect(0,0,add.getWidth(),add.getHeight());a.content.offsetDescendantRectToMyCoords(add,rect);((ScrollView)a.content.getParent()).scrollTo(0,Math.max(0,rect.top-280));layout(a.getWindow().getDecorView(),393,852);}
    private void pickerLayout(ColorPickerDialog d){layout(d.getWindow().getDecorView(),393,740);d.getWindow().getDecorView().getViewTreeObserver().dispatchOnPreDraw();}
    @Test public void detailThumbnailsAreCroppedAndTheReferenceIconsArePresent()throws Exception{
        for(String mode:new String[]{"light","dark"}){ThemePalette.appearance(context,mode);try(var c=Robolectric.buildActivity(ThemeSettingsActivity.class).setup().visible()){
            ThemeSettingsActivity a=c.get();View decor=a.getWindow().getDecorView();capture(decor,393,852,"theme128-"+mode+"-top");capture(decor,393,a.content.getMeasuredHeight()+105,"theme128-"+mode+"-full");assertNotNull(decor.findViewWithTag("theme_style_arrows"));assertNotNull(decor.findViewWithTag("theme_color_sampler"));
            for(String name:new String[]{"theme_nav_floating","theme_nav_fixed","theme_tabs_slide","theme_tabs_fade"}){LinearLayout row=decor.findViewWithTag(name);FrameLayout badge=(FrameLayout)row.getChildAt(0);ThemePreviewView preview=(ThemePreviewView)badge.getChildAt(0);assertTrue((int)ReflectionHelpers.getField(preview,"detail")>0);assertEquals(46,badge.getWidth());assertEquals(36,badge.getHeight());}
        }}
    }
    @Test public void pickerTabChangesRetainWindowDraftAndInputFocus()throws Exception{
        try(var c=Robolectric.buildActivity(ThemeSettingsActivity.class).setup().visible()){
            ThemeSettingsActivity a=c.get();focusColors(a);a.content.findViewWithTag("theme_color_add").performClick();ColorPickerDialog dialog=ReflectionHelpers.getField(a,"picker");pickerLayout(dialog);EditText input=dialog.getWindow().getDecorView().findViewWithTag("color_hex");input.setText("#8748EB");input.requestFocus();
            for(int index:new int[]{1,2,0,2}){View tabs=dialog.getWindow().getDecorView().findViewWithTag("color_tabs");tabs.findViewWithTag("segment_"+index).performClick();pickerLayout(dialog);assertSame(dialog,ReflectionHelpers.getField(a,"picker"));assertSame(input,dialog.getWindow().getDecorView().findViewWithTag("color_hex"));assertEquals("#8748EB",input.getText().toString());assertTrue(input.hasFocus());assertEquals(0,dialog.getWindow().getDecorView().getTranslationY(),0);modal(a,dialog,"theme128-picker-tab-"+index);}
            dialog.dismiss();assertFalse(dialog.isShowing());assertEquals(0,ThemePalette.current().options.seed());
        }
    }
    @Test public void colorChangesRetainTheSameCardsAndNeverOverlayTheirShadows()throws Exception{
        frames();try(var c=Robolectric.buildActivity(ThemeSettingsActivity.class).setup().visible()){
            ThemeSettingsActivity a=c.get();layout(a.getWindow().getDecorView(),393,852);View root=a.root,card=root.findViewWithTag("theme_preview_card"),swatches=root.findViewWithTag("theme_swatches");ScrollView scroll=(ScrollView)a.content.getParent();scroll.scrollTo(0,320);int y=scroll.getScrollY();a.content.findViewWithTag("theme_color_2").performClick();assertSame(root,a.root);assertSame(card,a.root.findViewWithTag("theme_preview_card"));assertSame(swatches,a.root.findViewWithTag("theme_swatches"));assertNull(root.getForeground());ThemeRecolor fade=ReflectionHelpers.getField(a,"recolor");ValueAnimator animator=ReflectionHelpers.getField(fade,"animator");assertNotNull(animator);
            for(int i=0;i<36;i++){animator.setCurrentFraction(Math.min(1,i/60f/.28f));Bitmap frame=Bitmap.createBitmap(393,852,Bitmap.Config.ARGB_8888);NativeRender.draw(a.getWindow().getDecorView(),new Canvas(frame));write(frame,String.format(java.util.Locale.ROOT,"palette129/frame-%03d",i));frame.recycle();}
            assertEquals(0,root.getTranslationY(),0);assertEquals(1,root.getScaleY(),0);assertEquals(1,root.getAlpha(),0);assertEquals(y,scroll.getScrollY());motion(false);animator.setCurrentFraction(.7f);assertNull(ReflectionHelpers.getField(fade,"animator"));assertNull(root.getForeground());
        }
    }
    @Test public void sheetAndTabAnimationsAreInterruptibleAndRespectReducedMotion()throws Exception{
        frames();try(var c=Robolectric.buildActivity(ThemeSettingsActivity.class).setup().visible()){
            ThemeSettingsActivity a=c.get();focusColors(a);a.content.findViewWithTag("theme_color_add").performClick();ColorPickerDialog dialog=ReflectionHelpers.getField(a,"picker");pickerLayout(dialog);View decor=dialog.getWindow().getDecorView();ValueAnimator entry=ReflectionHelpers.getField(dialog,"animator");assertNotNull(entry);entry.setCurrentFraction(.15f);assertTrue(decor.getTranslationY()>0&&decor.getTranslationY()<decor.getHeight());entry.setCurrentFraction(1);
            View tabs=decor.findViewWithTag("color_tabs");tabs.findViewWithTag("segment_2").performClick();pickerLayout(dialog);assertSame(dialog,ReflectionHelpers.getField(a,"picker"));ValueAnimator segment=ReflectionHelpers.getField(tabs,"animator");assertNotNull(segment);segment.setCurrentFraction(.3f);View pill=tabs.findViewWithTag("segment_selection");assertTrue(pill.getTranslationX()>0&&pill.getTranslationX()<tabs.getWidth()*2/3f);ThemeColorTransition fade=ReflectionHelpers.getField(a,"pickerContents");assertNotNull("panel pending="+ReflectionHelpers.getField(fade,"pending")+" host="+ReflectionHelpers.getField(fade,"host"),ReflectionHelpers.getField(fade,"animator"));
            dialog.dismiss();ValueAnimator exit=ReflectionHelpers.getField(dialog,"animator");assertNotNull(exit);exit.setCurrentFraction(.4f);assertTrue(decor.getTranslationY()>0);dialog.dismissImmediately();assertFalse(dialog.isShowing());assertNull(ReflectionHelpers.getField(dialog,"animator"));assertNull(ReflectionHelpers.getField(fade,"bitmap"));
            motion(false);a.content.findViewWithTag("theme_color_add").performClick();dialog=ReflectionHelpers.getField(a,"picker");pickerLayout(dialog);assertNull(ReflectionHelpers.getField(dialog,"animator"));assertEquals(0,dialog.getWindow().getDecorView().getTranslationY(),0);dialog.dismiss();assertFalse(dialog.isShowing());
        }
    }
    @Test public void nativeMotionFramesUseTheRealSheetAndPanelAnimators()throws Exception{
        frames();try(var c=Robolectric.buildActivity(ThemeSettingsActivity.class).setup().visible()){
            ThemeSettingsActivity a=c.get();focusColors(a);a.content.findViewWithTag("theme_color_add").performClick();ColorPickerDialog dialog=ReflectionHelpers.getField(a,"picker");pickerLayout(dialog);ValueAnimator entry=ReflectionHelpers.getField(dialog,"animator");
            int frame=0;for(int i=0;i<36;i++){entry.setCurrentFraction(Math.min(1,i/60f/(ColorPickerDialog.ENTER_MS/1000f)));modal(a,dialog,String.format(java.util.Locale.ROOT,"motion128/frame-%03d",frame++));}
            dialog.getWindow().getDecorView().findViewWithTag("color_tabs").findViewWithTag("segment_2").performClick();pickerLayout(dialog);ThemeColorTransition panel=ReflectionHelpers.getField(a,"pickerContents");assertNotNull("panel pending="+ReflectionHelpers.getField(panel,"pending")+" host="+ReflectionHelpers.getField(panel,"host"),ReflectionHelpers.getField(panel,"animator"));ValueAnimator panelAnimator=ReflectionHelpers.getField(panel,"animator");View tabs=dialog.getWindow().getDecorView().findViewWithTag("color_tabs");ValueAnimator segment=ReflectionHelpers.getField(tabs,"animator");
            for(int i=0;i<36;i++){float progress=Math.min(1,i/60f/.24f);panelAnimator.setCurrentFraction(progress);segment.setCurrentFraction(progress);modal(a,dialog,String.format(java.util.Locale.ROOT,"motion128/frame-%03d",frame++));}
            dialog.dismiss();ValueAnimator exit=ReflectionHelpers.getField(dialog,"animator");for(int i=0;i<16;i++){exit.setCurrentFraction(Math.min(.999f,i/60f/(ColorPickerDialog.EXIT_MS/1000f)));modal(a,dialog,String.format(java.util.Locale.ROOT,"motion128/frame-%03d",frame++));}dialog.dismissImmediately();assertFalse(dialog.isShowing());
        }
    }
}
