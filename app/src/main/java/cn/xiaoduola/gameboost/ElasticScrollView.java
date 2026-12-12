package cn.xiaoduola.gameboost;

import android.content.Context;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.widget.ScrollView;

/** Native scrolling and flinging, with a bounded rubber-band at either edge; never refreshes data. */
final class ElasticScrollView extends ScrollView {
    private final int slop;
    private final ElasticStretch stretch=new ElasticStretch(this);
    private float downX,downY,lastY,pull;
    private int pointer=-1,restoreY=-1,fixedTop;
    private boolean tracking,stretching,feedback=true,topFeedback=true;
    ElasticScrollView(Context context){super(context);slop=ViewConfiguration.get(context).getScaledTouchSlop();setOverScrollMode(OVER_SCROLL_NEVER);setSmoothScrollingEnabled(true);}
    void restorePosition(int y){restoreY=Math.max(0,y);requestLayout();}
    void contentTopInset(int pixels){fixedTop=Math.max(0,pixels);stretch.topInset(fixedTop);}
    void refreshPull(float distance){stretch.pull(distance,true);}
    float grabRefreshPull(){return Math.max(0,stretch.grab());}
    void releaseRefreshPull(){stretch.release();}
    @Override protected int computeScrollDeltaToGetChildRectOnScreen(android.graphics.Rect rect){
        int delta=super.computeScrollDeltaToGetChildRectOnScreen(rect);if(fixedTop==0||getChildCount()==0)return delta;
        int lower=rect.bottom-getScrollY()-getHeight()+getPaddingBottom(),upper=rect.top-getScrollY()-fixedTop;
        if(lower<=upper)delta=Math.max(lower,Math.min(upper,delta));else if(rect.top<getScrollY()+fixedTop)delta=upper;
        int range=Math.max(0,getChildAt(0).getHeight()-getHeight()+getPaddingTop()+getPaddingBottom());return Math.max(-getScrollY(),Math.min(range-getScrollY(),delta));
    }
    void edgeFeedback(boolean enabled){feedback=enabled;if(!enabled)resetStretch();}
    void topEdgeFeedback(boolean enabled){topFeedback=enabled;}
    @Override protected void onLayout(boolean changed,int l,int t,int r,int b){super.onLayout(changed,l,t,r,b);if(restoreY>=0){int y=restoreY;restoreY=-1;scrollTo(0,y);}}
    private View body(){return getChildCount()==0?null:getChildAt(0);}
    private void begin(MotionEvent e){pointer=e.getPointerId(0);downX=e.getX();downY=lastY=e.getY();tracking=true;stretching=false;pull=0;}
    private boolean outward(float dy){return dy>0&&topFeedback&&!canScrollVertically(-1)||dy<0&&!canScrollVertically(1);}
    @Override public boolean onInterceptTouchEvent(MotionEvent e){
        if(e.getActionMasked()==MotionEvent.ACTION_DOWN)begin(e);
        if(e.getActionMasked()==MotionEvent.ACTION_MOVE&&tracking&&feedback&&UiMotion.enabled()){
            int i=e.findPointerIndex(pointer);if(i>=0){float dy=e.getY(i)-downY,dx=Math.abs(e.getX(i)-downX);if(Math.abs(dy)>slop&&Math.abs(dy)>dx&&outward(dy)){onTouchEvent(e);return true;}}
        }
        return super.onInterceptTouchEvent(e);
    }
    @Override public boolean onTouchEvent(MotionEvent e){
        int action=e.getActionMasked();
        if(action==MotionEvent.ACTION_DOWN){begin(e);super.onTouchEvent(e);return true;}
        int i=e.findPointerIndex(pointer);
        if(action==MotionEvent.ACTION_POINTER_DOWN||action==MotionEvent.ACTION_CANCEL||i<0){tracking=false;pointer=-1;release();super.onTouchEvent(e);return true;}
        if(action==MotionEvent.ACTION_MOVE&&tracking){
            float y=e.getY(i),dy=y-lastY;lastY=y;
            if(feedback&&UiMotion.enabled()&&(stretching||Math.abs(y-downY)>slop&&Math.abs(y-downY)>Math.abs(e.getX(i)-downX)&&outward(dy))){
                float limit=Math.min(SoftUi.dp(getContext(),80),getHeight()*.14f);
                if(!stretching){stretching=true;float held=stretch.grab();if(held*dy>0)pull=Math.copySign((float)(-Math.max(1,limit)*Math.log(Math.max(.001f,1-Math.min(Math.abs(held),limit*.999f)/Math.max(1,limit)))/.55f),held);MotionEvent cancel=MotionEvent.obtain(e);cancel.setAction(MotionEvent.ACTION_CANCEL);super.onTouchEvent(cancel);cancel.recycle();}
                float before=pull;pull+=dy;
                if(before!=0&&before*pull<0){pull=0;stretching=false;resetStretch();MotionEvent restart=MotionEvent.obtain(e);restart.setAction(MotionEvent.ACTION_DOWN);super.onTouchEvent(restart);restart.recycle();return true;}
                float distance=(float)(limit*(1-Math.exp(-Math.abs(pull)*.55f/Math.max(1,limit))));
                stretch.pull(Math.copySign(distance,pull),false);return true;
            }
        }
        if(action==MotionEvent.ACTION_UP){boolean wasStretching=stretching;tracking=false;pointer=-1;release();if(wasStretching){performClick();return true;}}
        return super.onTouchEvent(e);
    }
    private void release(){boolean owned=stretching;stretching=false;pull=0;if(owned)stretch.release();}
    void resetStretch(){tracking=false;stretching=false;pointer=-1;pull=0;stretch.reset();}
    @Override public boolean performClick(){super.performClick();return true;}
    @Override protected void onDetachedFromWindow(){resetStretch();super.onDetachedFromWindow();}
    @Override protected void onSizeChanged(int w,int h,int oldw,int oldh){super.onSizeChanged(w,h,oldw,oldh);if(oldw>0&&(oldw!=w||oldh!=h))resetStretch();}
}
