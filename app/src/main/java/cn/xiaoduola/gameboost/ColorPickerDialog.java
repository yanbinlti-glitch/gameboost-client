package cn.xiaoduola.gameboost;

import android.animation.*;
import android.content.Context;
import android.view.*;
import android.view.animation.PathInterpolator;

/** Only the color editor uses this bottom-sheet entry; other dialog motion is unchanged. */
final class ColorPickerDialog extends MotionDialog {
    static final long ENTER_MS=320,EXIT_MS=220;
    private ValueAnimator animator;
    private ViewTreeObserver.OnPreDrawListener pending;
    private boolean closing;
    ColorPickerDialog(Context context){super(context);}
    @Override boolean windowMotion(){return false;}
    @Override public void show(){
        closing=false;super.show();Window window=getWindow();if(window==null)return;window.setWindowAnimations(0);View decor=window.getDecorView();decor.animate().cancel();decor.setAlpha(1);decor.setScaleX(1);decor.setScaleY(1);
        if(!UiMotion.enabled()){decor.setTranslationY(0);return;}
        decor.setTranslationY(getContext().getResources().getDisplayMetrics().heightPixels);dim(0);
        pending=()->{removePending();if(isShowing()&&!closing)animate(false);return true;};decor.getViewTreeObserver().addOnPreDrawListener(pending);
    }
    private void dim(float value){Window window=getWindow();if(window!=null){WindowManager.LayoutParams attrs=window.getAttributes();attrs.dimAmount=value;window.setAttributes(attrs);}}
    private void animate(boolean exit){
        stopAnimator();View decor=getWindow().getDecorView();float height=Math.max(1,decor.getHeight()),start=exit?decor.getTranslationY():height;
        if(!UiMotion.enabled()){if(exit)super.dismissImmediately();else{decor.setTranslationY(0);dim(.25f);}return;}
        float initialDim=getWindow().getAttributes().dimAmount;ValueAnimator value=ValueAnimator.ofFloat(0,1);animator=value;value.setDuration(exit?EXIT_MS:ENTER_MS);value.setInterpolator(new PathInterpolator(.2f,.85f,.2f,1));value.addUpdateListener(a->{float t=(float)a.getAnimatedValue();if(!UiMotion.enabled()){if(exit)dismissImmediately();else{stopAnimator();decor.setTranslationY(0);dim(.25f);}return;}decor.setTranslationY(exit?start+(height-start)*t:height*(1-t));dim(exit?initialDim*(1-t):.25f*t);});value.addListener(new AnimatorListenerAdapter(){@Override public void onAnimationEnd(Animator a){if(animator!=a)return;animator=null;decor.setTranslationY(0);if(exit)ColorPickerDialog.super.dismissImmediately();}});value.start();
    }
    private void removePending(){if(pending!=null&&getWindow()!=null&&getWindow().getDecorView().getViewTreeObserver().isAlive())getWindow().getDecorView().getViewTreeObserver().removeOnPreDrawListener(pending);pending=null;}
    private void stopAnimator(){ValueAnimator value=animator;animator=null;if(value!=null){value.removeAllUpdateListeners();value.removeAllListeners();value.cancel();}}
    @Override public void dismiss(){if(closing)return;closing=true;removePending();if(!UiMotion.enabled()||!isShowing()||getWindow()==null){dismissImmediately();return;}animate(true);}
    @Override void dismissImmediately(){removePending();stopAnimator();if(getWindow()!=null){getWindow().getDecorView().animate().cancel();getWindow().getDecorView().setTranslationY(0);}super.dismissImmediately();}
    @Override public void onDetachedFromWindow(){removePending();stopAnimator();super.onDetachedFromWindow();}
}
