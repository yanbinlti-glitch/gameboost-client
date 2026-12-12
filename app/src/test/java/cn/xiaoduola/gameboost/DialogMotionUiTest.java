package cn.xiaoduola.gameboost;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.Matrix;
import android.view.View;
import android.view.WindowManager;
import android.view.animation.Animation;
import android.view.animation.AnimationUtils;
import android.view.animation.Transformation;
import android.widget.TextView;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import org.robolectric.util.ReflectionHelpers;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35,qualifiers="w393dp-h852dp-mdpi")
public class DialogMotionUiTest {
    @After public void reset(){ReflectionHelpers.setStaticField(ValueAnimator.class,"sDurationScale",1f);}
    @Test public void alertHasFinalCardGeometryBeforeItsWindowIsShown(){
        ReflectionHelpers.setStaticField(ValueAnimator.class,"sDurationScale",1f);
        try(var c=Robolectric.buildActivity(Activity.class).setup().visible()){
            AtomicInteger shows=new AtomicInteger(),dismisses=new AtomicInteger();
            AlertDialog dialog=new PaletteDialogBuilder(c.get()).setTitle("恢复默认设置？").setMessage("配色与字体将恢复默认。").setNegativeButton("取消",null).setPositiveButton("恢复",null).create();
            var w=dialog.getWindow();View actions=w.getDecorView().findViewWithTag("palette_dialog_actions");assertNotNull(actions);assertFalse(dialog.isShowing());assertEquals(353,w.getAttributes().width);assertEquals(.28f,w.getAttributes().dimAmount,0);assertTrue((w.getAttributes().flags&WindowManager.LayoutParams.FLAG_DIM_BEHIND)!=0);assertEquals(R.style.GameBoost_DialogMotion,w.getAttributes().windowAnimations);
            dialog.setOnShowListener(d->{PaletteDialogBuilder.style(dialog);shows.incrementAndGet();});dialog.setOnDismissListener(d->dismisses.incrementAndGet());dialog.show();Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();assertEquals(1,shows.get());assertSame(actions,w.getDecorView().findViewWithTag("palette_dialog_actions"));assertEquals(353,w.getAttributes().width);assertEquals(1f,w.getDecorView().getAlpha(),0);assertEquals(0f,w.getDecorView().getTranslationY(),0);
            dialog.getButton(AlertDialog.BUTTON_NEGATIVE).performClick();Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();dialog.dismiss();Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();assertFalse(dialog.isShowing());assertEquals(1,dismisses.get());
        }
    }
    @Test public void customAndAlertWindowsUseOneTransitionAndRespectReducedMotion(){
        try(var c=Robolectric.buildActivity(Activity.class).setup().visible()){
            for(boolean on:new boolean[]{true,false}){
                ReflectionHelpers.setStaticField(ValueAnimator.class,"sDurationScale",on?1f:0f);
                MotionDialog dialog=new MotionDialog(c.get());dialog.setContentView(new TextView(c.get()));dialog.show();var decor=dialog.getWindow().getDecorView();assertEquals(on?R.style.GameBoost_DialogMotion:0,dialog.getWindow().getAttributes().windowAnimations);assertEquals(1f,decor.getAlpha(),0);assertEquals(1f,decor.getScaleX(),0);assertEquals(0f,decor.getTranslationY(),0);dialog.dismissImmediately();assertFalse(dialog.isShowing());assertEquals(0,dialog.getWindow().getAttributes().windowAnimations);
                AlertDialog alert=new PaletteDialogBuilder(c.get()).setMessage("已是最新版本").setPositiveButton("知道了",null).create();assertEquals(on?R.style.GameBoost_DialogMotion:0,alert.getWindow().getAttributes().windowAnimations);alert.show();alert.cancel();Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();assertFalse(alert.isShowing());
            }
        }
    }
    @Test public void windowResourcesFadeAndScaleMonotonicallyAboutTheCardCenter(){
        var context=RuntimeEnvironment.getApplication();
        try(var attrs=context.obtainStyledAttributes(R.style.GameBoost_DialogMotion,new int[]{android.R.attr.windowEnterAnimation,android.R.attr.windowExitAnimation})){
            assertEquals(R.anim.dialog_card_enter,attrs.getResourceId(0,0));assertEquals(R.anim.dialog_card_exit,attrs.getResourceId(1,0));
        }
        for(boolean enter:new boolean[]{true,false}){
            Animation animation=AnimationUtils.loadAnimation(context,enter?R.anim.dialog_card_enter:R.anim.dialog_card_exit);animation.initialize(320,180,320,180);animation.setStartTime(0);long duration=animation.computeDurationHint();assertEquals(enter?260:190,duration);float previous=enter?0:1;
            for(int step=0;step<=20;step++){
                Transformation frame=new Transformation();animation.getTransformation(duration*step/20,frame);float alpha=frame.getAlpha();assertTrue(alpha>=0&&alpha<=1);assertTrue(enter?alpha>=previous:alpha<=previous);previous=alpha;float[] matrix=new float[9];frame.getMatrix().getValues(matrix);assertTrue(matrix[Matrix.MSCALE_X]>=.919f&&matrix[Matrix.MSCALE_X]<=1.001f);float[] center={160,90};frame.getMatrix().mapPoints(center);assertEquals(160,center[0],.01f);assertEquals(90,center[1],.01f);
            }
            assertEquals(enter?1:0,previous,.001f);
        }
    }
}
