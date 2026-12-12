package cn.xiaoduola.gameboost;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;
import java.util.WeakHashMap;

/** Shared motion without consuming touches or changing existing gesture handlers. */
final class UiMotion {
    private static final WeakHashMap<View,View> pressed=new WeakHashMap<>();
    private static final WeakHashMap<View,android.graphics.PointF> pressOrigins=new WeakHashMap<>();
    static void bindPress(View view){view.setOnTouchListener((v,event)->{touch(v,event);return false;});}
    static boolean enabled(){return ValueAnimator.areAnimatorsEnabled();}
    // Leave window animations and animation-scale handling to the system/OEM theme.
    static void prepare(Activity a){}
    static void closed(Activity a){}
    static void windowResumed(Activity a){View decor=a.getWindow().getDecorView();decor.animate().cancel();decor.setAlpha(1);decor.setTranslationX(0);decor.setTranslationY(0);}
    static void enter(View view){view.animate().cancel();view.setTranslationX(0);view.setTranslationY(0);if(!enabled()){view.setAlpha(1);return;}view.setAlpha(.85f);view.animate().alpha(1).setDuration(180).setInterpolator(new DecelerateInterpolator()).start();}
    static void touch(Activity host,MotionEvent e){touch(host.getWindow().getDecorView(),e);}
    static void clear(View root){pressOrigins.remove(root);View v=pressed.remove(root);if(v!=null){v.animate().cancel();v.setScaleX(1);v.setScaleY(1);}}
    static void touch(View root,MotionEvent e){
        if(e.getActionMasked()==MotionEvent.ACTION_DOWN){clear(root);View target=target(root,e.getRawX(),e.getRawY());if(target!=null&&!(target instanceof android.widget.EditText)){pressed.put(root,target);pressOrigins.put(root,new android.graphics.PointF(e.getRawX(),e.getRawY()));scale(target,.97f,false);}}
        else if(e.getActionMasked()==MotionEvent.ACTION_MOVE){android.graphics.PointF origin=pressOrigins.get(root);if(origin!=null){float dx=e.getRawX()-origin.x,dy=e.getRawY()-origin.y,slop=android.view.ViewConfiguration.get(root.getContext()).getScaledTouchSlop();if(dx*dx+dy*dy>slop*slop){pressOrigins.remove(root);View view=pressed.remove(root);if(view!=null)scale(view,1,false);}}}
        else if(e.getActionMasked()==MotionEvent.ACTION_UP||e.getActionMasked()==MotionEvent.ACTION_CANCEL||e.getActionMasked()==MotionEvent.ACTION_POINTER_DOWN){pressOrigins.remove(root);View view=pressed.remove(root);if(view!=null)scale(view,1,true);}
    }
    private static void scale(View v,float value,boolean spring){if(!enabled()){v.animate().cancel();v.setScaleX(1);v.setScaleY(1);return;}v.animate().scaleX(value).scaleY(value).setDuration(spring?210:100).setInterpolator(spring?new OvershootInterpolator(.6f):new DecelerateInterpolator()).start();}
    private static View target(View v,float x,float y){if(v instanceof FloatingTabBar||v instanceof PageTransitionHost host&&host.isTransitioning())return null;if(!v.isShown())return null;int[] at=new int[2];v.getLocationOnScreen(at);if(x<at[0]||y<at[1]||x>at[0]+v.getWidth()||y>at[1]+v.getHeight())return null;if(v instanceof FrostedPageLayout page&&page.overHeader(x,y))return target(page.headerForPress(),x,y);if(v instanceof ViewGroup group)for(int i=group.getChildCount()-1;i>=0;i--){View child=target(group.getChildAt(i),x,y);if(child!=null)return child;}return v.isClickable()&&v.isEnabled()&&!"pinned_toolbar".equals(v.getTag())?v:null;}
}
