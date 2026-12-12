package cn.xiaoduola.gameboost;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Rect;
import android.os.Build;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.animation.PathInterpolator;
import android.widget.FrameLayout;
import java.util.Collections;

/** In-app store controls only. Does not create a system overlay or change WebView gestures. */
@android.annotation.SuppressLint({"ViewConstructor","RtlHardcoded"}) // Physical right edge requested; never inflated from XML.
final class StoreDockLayout extends FrameLayout implements AutoCloseable {
    private final View bar,action;
    private final FrameLayout peek;
    private final IconView arrow;
    private final int slop,minFling,maxFling;
    private int bottomGestureInset;
    private ValueAnimator animator;
    private VelocityTracker velocity;
    private float fraction=1,downX,downY,startFraction;
    private boolean fullscreen,expanded=true,tracking,dragging,startedHidden,closed;

    StoreDockLayout(Context context,View bar,View action){
        super(context);this.bar=bar;this.action=action;
        setTag("sc_store_bottom_controls");setPadding(dp(16),dp(8),dp(16),dp(8));setClipChildren(false);setClipToPadding(false);
        addView(bar,new LayoutParams(-1,-2));
        peek=new FrameLayout(context);peek.setTag("sc_store_dock_peek");peek.setContentDescription("向左拖出商店工具栏");peek.setFocusable(true);peek.setOnClickListener(v->restore(true));
        arrow=new IconView(context,"chevron",ThemePalette.current().accent);arrow.setRotation(180);
        LayoutParams indicator=new LayoutParams(dp(16),dp(16),Gravity.LEFT|Gravity.CENTER_VERTICAL);indicator.leftMargin=dp(3);peek.addView(arrow,indicator);
        addView(peek,new LayoutParams(dp(44),dp(56),Gravity.RIGHT|Gravity.CENTER_VERTICAL));
        ViewConfiguration config=ViewConfiguration.get(context);slop=config.getScaledTouchSlop();minFling=config.getScaledMinimumFlingVelocity();maxFling=config.getScaledMaximumFlingVelocity();
        applyPalette();
    }

    void applyPalette(){peek.setBackground(GlassStyle.surface(getContext(),28,GlassStyle.NORMAL));GlassStyle.softShadow(peek,6);arrow.setColor(ThemePalette.current().accent);present();}
    void fullscreen(boolean enabled){
        if(closed)return;cancelAnimation();endTracking();fullscreen=enabled;
        if(enabled){expanded=false;settle(false,true);}
        else{expanded=true;fraction=1;present();}
    }
    void restore(boolean animate){if(!closed&&fullscreen)settle(true,animate);}
    boolean isExpanded(){return expanded;}
    boolean isAnimating(){return animator!=null;}
    float expansion(){return fraction;}
    void bottomGestureInset(int inset){if(bottomGestureInset!=inset){bottomGestureInset=inset;requestLayout();present();}}

    private int dp(float value){return Math.round(value*getResources().getDisplayMetrics().density);}
    private float travel(){return Math.max(1,getWidth()-bar.getLeft());}
    private void present(){
        bar.setTranslationX(fullscreen?(1-fraction)*travel():0);
        bar.setVisibility(fullscreen&&fraction<=.0001f?INVISIBLE:VISIBLE);
        bar.setImportantForAccessibility(fullscreen&&fraction<=.0001f?IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS:IMPORTANT_FOR_ACCESSIBILITY_AUTO);
        peek.setVisibility(fullscreen&&fraction<.9999f?VISIBLE:GONE);
        peek.setTranslationX(getPaddingRight()+dp(22));peek.setTranslationY(fullscreen?-Math.max(0,bottomGestureInset-(getHeight()-peek.getBottom())):0);peek.setAlpha(.58f*(1-fraction));
        updateGestureExclusion();
    }
    private void updateGestureExclusion(){
        if(Build.VERSION.SDK_INT>=29){
            // Reserve only this small grab area, leaving normal back gestures everywhere else.
            if(fullscreen&&fraction<.9999f&&getWidth()>0){Rect rect=peekArea();setSystemGestureExclusionRects(Collections.singletonList(rect));}
            else setSystemGestureExclusionRects(Collections.emptyList());
        }
    }
    private Rect peekArea(){return new Rect(Math.max(0,getWidth()-dp(48)),Math.max(0,Math.round(peek.getY())-dp(4)),getWidth(),Math.min(getHeight(),Math.round(peek.getY())+peek.getHeight()+dp(4)));}
    private boolean contains(View view,float x,float y){
        if(view.getVisibility()!=VISIBLE)return false;int[] at=new int[2];view.getLocationOnScreen(at);
        int[] own=new int[2];getLocationOnScreen(own);
        return x>=Math.max(at[0],own[0])&&x<Math.min(at[0]+view.getWidth(),own[0]+getWidth())&&y>=at[1]&&y<at[1]+view.getHeight();
    }
    boolean controlsContain(MotionEvent event){
        if(closed||!isShown())return false;
        if(fullscreen&&fraction<.9999f){int[] at=new int[2];getLocationOnScreen(at);Rect area=peekArea();if(area.contains((int)(event.getRawX()-at[0]),(int)(event.getRawY()-at[1])))return true;}
        return contains(bar,event.getRawX(),event.getRawY());
    }
    boolean suppressesPress(MotionEvent event){return fullscreen&&controlsContain(event)&&(!expanded||!contains(action,event.getRawX(),event.getRawY()));}

    private void begin(MotionEvent event){
        cancelAnimation();endTracking();tracking=true;downX=event.getRawX();downY=event.getRawY();startFraction=fraction;startedHidden=!expanded;velocity=VelocityTracker.obtain();velocity.addMovement(event);
    }
    @Override public boolean onInterceptTouchEvent(MotionEvent event){
        if(!fullscreen||closed)return false;
        int type=event.getActionMasked();
        if(type==MotionEvent.ACTION_DOWN){if(!controlsContain(event))return false;begin(event);return startedHidden;}
        if(!tracking)return false;
        if(type==MotionEvent.ACTION_MOVE){
            float dx=event.getRawX()-downX,dy=event.getRawY()-downY;
            if(Math.abs(dx)>slop&&Math.abs(dx)>Math.abs(dy)){dragging=true;getParent().requestDisallowInterceptTouchEvent(true);return true;}
        }
        if(type==MotionEvent.ACTION_POINTER_DOWN)return true;
        if(type==MotionEvent.ACTION_UP||type==MotionEvent.ACTION_CANCEL){if(dragging||startedHidden)return true;endTracking();}
        return false;
    }
    @Override public boolean onTouchEvent(MotionEvent event){
        if(closed)return false;
        if(!fullscreen)return controlsContain(event)||super.onTouchEvent(event);
        int type=event.getActionMasked();
        if(type==MotionEvent.ACTION_DOWN){if(!tracking){if(!controlsContain(event))return false;begin(event);}return true;}
        if(!tracking)return false;
        if(velocity!=null)velocity.addMovement(event);
        float dx=event.getRawX()-downX,dy=event.getRawY()-downY;
        if(type==MotionEvent.ACTION_MOVE){
            if(!dragging&&Math.abs(dx)>slop&&Math.abs(dx)>Math.abs(dy))dragging=true;
            if(dragging){getParent().requestDisallowInterceptTouchEvent(true);fraction=Math.max(0,Math.min(1,startFraction-dx/travel()));present();}return true;
        }
        if(type==MotionEvent.ACTION_UP){
            boolean open=expanded;
            if(dragging){velocity.computeCurrentVelocity(1000,maxFling);float speed=velocity.getXVelocity();open=startedHidden?(dx<-dp(32)||speed<-minFling):!(dx>dp(48)||speed>minFling);}
            else if(startedHidden&&Math.abs(dx)<=slop&&Math.abs(dy)<=slop){endTracking();performClick();return true;}
            boolean restore=startedHidden&&!dragging?false:open;endTracking();settle(restore,true);return true;
        }
        if(type==MotionEvent.ACTION_CANCEL||type==MotionEvent.ACTION_POINTER_DOWN){boolean restore=!startedHidden;endTracking();settle(restore,true);return true;}
        return true;
    }
    @Override public boolean performClick(){super.performClick();restore(true);return true;}

    private void settle(boolean open,boolean animate){
        cancelAnimation();expanded=open;float destination=open?1:0;
        if(!animate||!UiMotion.enabled()||getWidth()==0||Math.abs(fraction-destination)<.0001f){fraction=destination;present();return;}
        ValueAnimator next=ValueAnimator.ofFloat(fraction,destination);animator=next;
        next.setDuration(Math.max(120,Math.round(260*Math.abs(fraction-destination))));next.setInterpolator(new PathInterpolator(.2f,0,0,1));
        next.addUpdateListener(a->{fraction=(float)a.getAnimatedValue();present();});
        next.addListener(new AnimatorListenerAdapter(){@Override public void onAnimationEnd(Animator a){if(animator!=next||closed)return;animator=null;fraction=destination;present();}});next.start();
    }
    private void cancelAnimation(){ValueAnimator old=animator;animator=null;if(old!=null){old.removeAllListeners();old.removeAllUpdateListeners();old.cancel();}}
    private void endTracking(){tracking=false;dragging=false;if(velocity!=null){velocity.recycle();velocity=null;}}
    void resized(){if(closed)return;cancelAnimation();endTracking();fraction=expanded?1:0;present();}
    @Override protected void onMeasure(int widthSpec,int heightSpec){
        super.onMeasure(widthSpec,heightSpec);
        if(fullscreen&&bottomGestureInset>0){int wanted=Math.max(getMeasuredHeight(),dp(64)+bottomGestureInset);int height=MeasureSpec.getMode(heightSpec)==MeasureSpec.UNSPECIFIED?wanted:Math.min(wanted,MeasureSpec.getSize(heightSpec));setMeasuredDimension(getMeasuredWidth(),height);}
    }
    @Override protected void onLayout(boolean changed,int left,int top,int right,int bottom){super.onLayout(changed,left,top,right,bottom);present();}
    @Override protected void onDetachedFromWindow(){cancelAnimation();endTracking();if(Build.VERSION.SDK_INT>=29)setSystemGestureExclusionRects(Collections.emptyList());super.onDetachedFromWindow();}
    @Override public void close(){closed=true;cancelAnimation();endTracking();if(Build.VERSION.SDK_INT>=29)setSystemGestureExclusionRects(Collections.emptyList());}
}
