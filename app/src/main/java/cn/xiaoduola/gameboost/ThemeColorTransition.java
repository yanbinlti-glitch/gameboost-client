package cn.xiaoduola.gameboost;

import android.animation.*;
import android.graphics.*;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.LayerDrawable;
import android.view.*;
import android.view.animation.PathInterpolator;

/** Editor-only color dissolve. It never moves, scales, intercepts or relays touches. */
final class ThemeColorTransition {
    static final long DURATION_MS=240;
    private View host;
    private Bitmap bitmap;
    private BitmapDrawable overlay;
    private Drawable previousForeground,activeForeground;
    private ValueAnimator animator;
    private ViewTreeObserver.OnPreDrawListener pending;
    private final View.OnAttachStateChangeListener attachment=new View.OnAttachStateChangeListener(){@Override public void onViewAttachedToWindow(View v){}@Override public void onViewDetachedFromWindow(View v){clear();}};
    static Bitmap capture(View view){
        if(!UiMotion.enabled()||view==null||view.getWidth()==0||view.getHeight()==0||!view.isAttachedToWindow())return null;
        double scale=Math.min(1,Math.sqrt(1_500_000d/((double)view.getWidth()*view.getHeight())));
        Bitmap frame=null;try{frame=Bitmap.createBitmap(Math.max(1,(int)(view.getWidth()*scale)),Math.max(1,(int)(view.getHeight()*scale)),Bitmap.Config.ARGB_8888);Canvas canvas=new Canvas(frame);canvas.scale((float)scale,(float)scale);view.draw(canvas);return frame;}catch(OutOfMemoryError lowMemory){if(frame!=null)frame.recycle();return null;}
    }
    void play(View view,Bitmap frame){
        clear();if(frame==null)return;if(!UiMotion.enabled()||!view.isAttachedToWindow()){frame.recycle();return;}
        host=view;bitmap=frame;overlay=new BitmapDrawable(view.getResources(),frame);overlay.setFilterBitmap(true);overlay.setGravity(Gravity.FILL);overlay.setBounds(0,0,view.getWidth(),view.getHeight());previousForeground=view.getForeground();activeForeground=previousForeground==null?overlay:new LayerDrawable(new Drawable[]{previousForeground,overlay});view.setForeground(activeForeground);view.addOnAttachStateChangeListener(attachment);
        pending=()->{removePending();if(host==view){overlay.setBounds(0,0,view.getWidth(),view.getHeight());start();}return true;};view.getViewTreeObserver().addOnPreDrawListener(pending);view.invalidate();
    }
    private void start(){if(!UiMotion.enabled()){clear();return;}ValueAnimator value=ValueAnimator.ofInt(255,0);animator=value;value.setDuration(DURATION_MS);value.setInterpolator(new PathInterpolator(.2f,0,.2f,1));value.addUpdateListener(a->{if(!UiMotion.enabled())clear();else if(overlay!=null)overlay.setAlpha((int)a.getAnimatedValue());});value.addListener(new AnimatorListenerAdapter(){@Override public void onAnimationEnd(Animator a){if(animator==a)clear();}});value.start();}
    private void removePending(){if(host!=null&&pending!=null&&host.getViewTreeObserver().isAlive())host.getViewTreeObserver().removeOnPreDrawListener(pending);pending=null;}
    void clear(){removePending();ValueAnimator value=animator;animator=null;if(value!=null){value.removeAllUpdateListeners();value.removeAllListeners();value.cancel();}if(host!=null){host.removeOnAttachStateChangeListener(attachment);if(host.getForeground()==activeForeground)host.setForeground(previousForeground);}overlay=null;previousForeground=null;activeForeground=null;host=null;// A published bitmap may still be held by RenderThread; let its native references retire safely.
        bitmap=null;}
}
