package cn.xiaoduola.gameboost;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.transition.Scene;
import android.transition.Transition;
import android.transition.AutoTransition;
import android.transition.TransitionManager;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewTreeObserver;
import android.view.animation.PathInterpolator;
import android.widget.FrameLayout;

/** System transitions for inline subpages; horizontal viewport motion only for tabs. */
final class PageTransitionHost extends FrameLayout {
    private View current, outgoing;
    private ValueAnimator animator;
    private ViewTreeObserver.OnPreDrawListener pending;
    private int direction;
    private Transition systemTransition;
    PageTransitionHost(Context context){super(context);setBackground(GlassStyle.background(context));setClipChildren(false);setClipToPadding(false);setTag("page_transition_host");}
    void show(View next,int travel){
        showTab(next,travel);
    }
    void push(View next){showSystemPage(next);}
    void pop(View next){showSystemPage(next);}
    private void showSystemPage(View next){
        finishTransition();outgoing=current;current=next;
        next.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_AUTO);
        next.setLayoutParams(new LayoutParams(-1,-1));
        if(outgoing==null||!UiMotion.enabled()||!isAttachedToWindow()||!isLaidOut()){
            addView(next);finishTransition();return;
        }
        if(outgoing instanceof android.view.ViewGroup group)group.setTransitionGroup(true);
        if(next instanceof android.view.ViewGroup group)group.setTransitionGroup(true);
        outgoing.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        // Framework default transition: no app duration, interpolator, or geometry override.
        Transition transition=new AutoTransition();
        transition.addTarget(outgoing);transition.addTarget(next);systemTransition=transition;
        transition.addListener(new Transition.TransitionListener(){
            @Override public void onTransitionStart(Transition t){}
            @Override public void onTransitionEnd(Transition t){complete();}
            @Override public void onTransitionCancel(Transition t){complete();}
            @Override public void onTransitionPause(Transition t){}
            @Override public void onTransitionResume(Transition t){}
            private void complete(){if(systemTransition==transition){systemTransition=null;if(outgoing!=null){reset(outgoing);outgoing=null;}if(current!=null)reset(current);}}
        });
        TransitionManager.go(new Scene(this,next),transition);
    }
    private void showTab(View next,int travel){
        finishTransition();outgoing=current;current=next;direction=Integer.signum(travel);
        addView(next,new LayoutParams(-1,-1));
        if(outgoing==null||direction==0||!UiMotion.enabled()||!isAttachedToWindow()){finishTransition();return;}
        outgoing.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        // Keep the incoming page off screen until its first measured frame, including scroll restoration.
        int width=Math.max(getWidth(),getResources().getDisplayMetrics().widthPixels);
        next.setTranslationX(ThemePalette.current().options.fade()?0:direction*width);if(ThemePalette.current().options.fade())next.setAlpha(0);
        pending=()->{removePending();if(current==next&&outgoing!=null){if(UiMotion.enabled())startTransition();else finishTransition();}return true;};
        getViewTreeObserver().addOnPreDrawListener(pending);invalidate();
    }
    private void startTransition(){
        int width=getWidth();if(width<=0){finishTransition();return;}
        current.setTranslationY(0);outgoing.setTranslationY(0);current.setAlpha(1);outgoing.setAlpha(1);
        animator=ValueAnimator.ofFloat(0,1);animator.setDuration(300);animator.setInterpolator(new PathInterpolator(.22f,.8f,.22f,1));
        animator.addUpdateListener(a->{if(!UiMotion.enabled())finishTransition();else applyProgress((float)a.getAnimatedValue());});
        animator.addListener(new AnimatorListenerAdapter(){@Override public void onAnimationEnd(Animator a){if(animator==a){animator=null;finishTransition();}}});
        applyProgress(0);animator.start();
    }
    private void applyProgress(float fraction){
        if(current==null||outgoing==null)return;
        if(ThemePalette.current().options.fade()){current.setTranslationX(0);outgoing.setTranslationX(0);current.setAlpha(fraction);outgoing.setAlpha(1-fraction);return;}
        float distance=getWidth()*direction;
        current.setTranslationX(distance*(1-fraction));outgoing.setTranslationX(-distance*fraction);
    }
    private void removePending(){if(pending!=null){if(getViewTreeObserver().isAlive())getViewTreeObserver().removeOnPreDrawListener(pending);pending=null;}}
    void finishTransition(){
        systemTransition=null;TransitionManager.endTransitions(this);
        removePending();ValueAnimator running=animator;animator=null;if(running!=null)running.cancel();
        if(outgoing!=null){reset(outgoing);removeView(outgoing);outgoing=null;}
        if(current!=null){reset(current);current.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_AUTO);}
    }
    private void reset(View view){view.setTranslationX(0);view.setTranslationY(0);view.setScaleX(1);view.setScaleY(1);view.setAlpha(1);}
    boolean isTransitioning(){return animator!=null||pending!=null||systemTransition!=null;}
    @Override protected void dispatchDraw(Canvas canvas){
        if(!isTransitioning()){super.dispatchDraw(canvas);return;}
        int save=canvas.save();canvas.clipRect(0,0,getWidth(),getHeight()+SoftUi.dp(getContext(),14));super.dispatchDraw(canvas);canvas.restoreToCount(save);
    }
    @Override public boolean onInterceptTouchEvent(MotionEvent e){return isTransitioning()||super.onInterceptTouchEvent(e);}
    @Override public boolean onTouchEvent(MotionEvent e){if(isTransitioning()){if(e.getActionMasked()==MotionEvent.ACTION_UP)performClick();return true;}return super.onTouchEvent(e);}
    @Override public boolean performClick(){super.performClick();return true;}
    @Override protected void onSizeChanged(int w,int h,int oldw,int oldh){super.onSizeChanged(w,h,oldw,oldh);if(oldw>0&&(oldw!=w||oldh!=h))finishTransition();}
    @Override protected void onDetachedFromWindow(){finishTransition();super.onDetachedFromWindow();}
}
