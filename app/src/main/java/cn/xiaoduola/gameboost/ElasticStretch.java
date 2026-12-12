package cn.xiaoduola.gameboost;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.view.View;
import android.view.animation.OvershootInterpolator;
import android.widget.ScrollView;

/** A viewport-anchored stretch: long lists deform only as much as short lists. */
final class ElasticStretch {
    static final int RELEASE_MS=380;
    private final ScrollView scroll;
    private ValueAnimator animator;
    private float distance;
    private int edge=1,topInset;
    private boolean refresh;
    ElasticStretch(ScrollView scroll){this.scroll=scroll;}
    void topInset(int pixels){topInset=Math.max(0,pixels);}
    float grab(){cancel();return distance;}
    void pull(float pixels,boolean refreshing){
        cancel();if(!UiMotion.enabled()){reset();return;}
        edge=pixels<0?-1:1;refresh=refreshing;apply(pixels);
    }
    private View body(){return scroll.getChildCount()==0?null:scroll.getChildAt(0);}
    private void apply(float pixels){
        distance=pixels;View body=body();if(body==null)return;
        float height=Math.max(SoftUi.dp(scroll.getContext(),260),scroll.getHeight()-scroll.getPaddingTop()-scroll.getPaddingBottom()-topInset);
        float strain=Math.max(-.0048f,Math.min(.03f,edge*pixels*.24f/height));
        float anchor=scroll.getScrollY()+(edge>0?scroll.getPaddingTop()+topInset:scroll.getHeight()-scroll.getPaddingBottom());
        body.setPivotY(Math.max(0,Math.min(body.getHeight(),anchor)));body.setScaleY(1+strain);
        // Refresh needs space for its indicator; ordinary overscroll stays close to its edge.
        body.setTranslationY(pixels*(refresh?.75f:.08f));
    }
    void release(){
        cancel();if(!UiMotion.enabled()||Math.abs(distance)<.01f){reset();return;}
        animator=ValueAnimator.ofFloat(distance,0);animator.setDuration(RELEASE_MS);animator.setInterpolator(new OvershootInterpolator(.3f));
        animator.addUpdateListener(a->{if(!UiMotion.enabled())reset();else apply((float)a.getAnimatedValue());});
        animator.addListener(new AnimatorListenerAdapter(){@Override public void onAnimationEnd(Animator a){if(animator==a){animator=null;apply(0);}}});animator.start();
    }
    private void cancel(){ValueAnimator running=animator;animator=null;if(running!=null)running.cancel();}
    void reset(){cancel();apply(0);}
}
