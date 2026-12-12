package cn.xiaoduola.gameboost;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.FrameLayout;
import android.widget.ScrollView;

/** Owns the top refresh rubber-band; the native scroll view keeps its bottom edge feedback. */
final class PullRefreshLayout extends FrameLayout {
    private final ScrollView scroll;
    private final Indicator indicator;
    private final int touchSlop, threshold;
    private Runnable onRefresh;
    private float startX, startY, distance,carriedPull;
    private int pointerId = -1;
    private boolean pulling, refreshing;

    PullRefreshLayout(Context context, ScrollView scroll) {
        super(context);
        if(!ThemePalette.current().dark){setClipChildren(false);setClipToPadding(false);scroll.setClipChildren(false);scroll.setClipToPadding(false);}
        this.scroll = scroll;
        touchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
        threshold = dp(62);
        addView(scroll, new LayoutParams(-1, -1));
        indicator = new Indicator(context);
        indicator.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        indicator.setVisibility(INVISIBLE);
        addView(indicator, new LayoutParams(dp(34), dp(34), Gravity.TOP | Gravity.CENTER_HORIZONTAL));
    }

    void setOnRefreshListener(Runnable listener) {
        onRefresh = listener;
        if(scroll instanceof ElasticScrollView elastic)elastic.topEdgeFeedback(listener==null);
        setImportantForAccessibility(listener == null ? IMPORTANT_FOR_ACCESSIBILITY_AUTO
                : IMPORTANT_FOR_ACCESSIBILITY_YES);
        if (listener == null) {
            cancelPull();
            finishRefresh();
        }
    }

    boolean isRefreshing() {
        return refreshing;
    }
    void feedbackTop(int pixels){LayoutParams params=(LayoutParams)indicator.getLayoutParams();if(params.topMargin!=pixels){params.topMargin=pixels;indicator.setLayoutParams(params);}}

    void finishRefresh() {
        if (!refreshing) return;
        refreshing = false;indicator.animate().cancel();
        if(UiMotion.enabled())indicator.animate().alpha(0).translationY(-dp(34)).setDuration(180).withEndAction(()->{if(!refreshing)indicator.setVisibility(INVISIBLE);}).start();else indicator.setVisibility(INVISIBLE);
    }

    @Override public boolean onInterceptTouchEvent(MotionEvent event) {
        if (onRefresh == null || refreshing) return false;
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN -> {
                pointerId = scroll.canScrollVertically(-1) ? -1 : event.getPointerId(0);
                startX = event.getX();
                startY = event.getY();
                carriedPull=0;
            }
            case MotionEvent.ACTION_MOVE -> {
                int index = event.findPointerIndex(pointerId);
                if (index < 0) return false;
                float dy = event.getY(index) - startY;
                float dx = Math.abs(event.getX(index) - startX);
                if (scroll.canScrollVertically(-1) || dy < -touchSlop || (dx > touchSlop && dx > dy)) {
                    pointerId = -1;
                } else if (dy > touchSlop && dy > dx) {
                    if(scroll instanceof ElasticScrollView elastic){float held=Math.min(dp(94)*.999f,elastic.grabRefreshPull()/.7f);carriedPull=(float)(-dp(94)*Math.log(Math.max(.001f,1-held/dp(94)))/.65f);}
                    pulling = true;
                    moveIndicator(dy);
                    return true;
                }
            }
            case MotionEvent.ACTION_POINTER_DOWN, MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> pointerId = -1;
        }
        return false;
    }

    @Override public boolean onTouchEvent(MotionEvent event) {
        if (!pulling) return false;
        int index = event.findPointerIndex(pointerId);
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_MOVE -> {
                if (index >= 0) moveIndicator(event.getY(index) - startY);
                else cancelPull();
            }
            case MotionEvent.ACTION_UP -> {
                if (index >= 0) moveIndicator(event.getY(index) - startY);
                boolean released = index >= 0 && distance >= threshold;
                cancelPull();
                if (released) startRefresh();
            }
            case MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_POINTER_DOWN -> cancelPull();
        }
        return true;
    }

    private void moveIndicator(float dy) {
        distance = (float)(dp(94)*(1-Math.exp(-Math.max(0,dy-touchSlop)*.65f/dp(94))));
        float visualDistance=(float)(dp(94)*(1-Math.exp(-Math.max(0,dy+carriedPull-touchSlop)*.65f/dp(94))));
        View body=scroll.getChildCount()==0?null:scroll.getChildAt(0);
        if(scroll instanceof ElasticScrollView elastic)elastic.refreshPull(visualDistance*.7f);
        else if(body!=null){body.animate().cancel();body.setTranslationY(UiMotion.enabled()?distance*.7f:0);}
        indicator.setTranslationY(Math.min(dp(26), distance - dp(34)));
        indicator.animate().cancel();indicator.setAlpha(1);indicator.setVisibility(VISIBLE);
        indicator.invalidate();
    }

    private void cancelPull() {
        pointerId = -1;
        pulling = false;
        distance = 0;
        carriedPull=0;
        releaseContent();
        if (!refreshing){indicator.animate().cancel();if(UiMotion.enabled())indicator.animate().alpha(0).translationY(-dp(34)).setDuration(180).withEndAction(()->{if(!refreshing&&!pulling)indicator.setVisibility(INVISIBLE);}).start();else indicator.setVisibility(INVISIBLE);}
    }
    private void releaseContent(){
        if(scroll instanceof ElasticScrollView elastic){elastic.releaseRefreshPull();return;}
        View body=scroll.getChildCount()==0?null:scroll.getChildAt(0);if(body==null)return;body.animate().cancel();
        if(UiMotion.enabled())body.animate().translationY(0).setDuration(320).setInterpolator(new android.view.animation.OvershootInterpolator(.25f)).start();else body.setTranslationY(0);
    }
    @Override protected void onDetachedFromWindow(){
        pointerId=-1;pulling=false;refreshing=false;distance=0;indicator.animate().cancel();indicator.setVisibility(INVISIBLE);
        if(scroll instanceof ElasticScrollView elastic)elastic.resetStretch();else if(scroll.getChildCount()>0){View body=scroll.getChildAt(0);body.animate().cancel();body.setTranslationY(0);}super.onDetachedFromWindow();
    }

    private boolean startRefresh() {
        if (onRefresh == null || refreshing) return false;
        cancelPull();
        refreshing = true;
        indicator.animate().cancel();indicator.setAlpha(1);indicator.setVisibility(VISIBLE);if(UiMotion.enabled())indicator.animate().translationY(dp(14)).setDuration(180).start();else indicator.setTranslationY(dp(14));
        indicator.invalidate();
        onRefresh.run();
        return true;
    }

    @Override public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        if (onRefresh != null && !refreshing) {
            info.addAction(new AccessibilityNodeInfo.AccessibilityAction(R.id.action_pull_refresh, "刷新"));
        }
    }

    @Override public boolean performAccessibilityAction(int action, Bundle args) {
        return action == R.id.action_pull_refresh ? startRefresh() : super.performAccessibilityAction(action, args);
    }

    private int dp(int value) {
        return Math.round(getResources().getDisplayMetrics().density * value);
    }

    private final class Indicator extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

        Indicator(Context context) {
            super(context);
        }

        @Override protected void onDraw(Canvas canvas) {
            float center = getWidth() / 2f;
            float radius = center - dp(8);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(ThemePalette.tonal(ThemePalette.C_F21D2E41));
            canvas.drawCircle(center, center, center, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(dp(2));
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setColor(ThemePalette.tonal(ThemePalette.C_4050E8C1));
            canvas.drawCircle(center, center, radius, paint);
            paint.setColor(ThemePalette.current().accent);
            boolean animate = refreshing && ValueAnimator.areAnimatorsEnabled();
            float rotation = animate ? 360f * (SystemClock.uptimeMillis() % 950) / 950f : 0;
            float sweep = refreshing ? 100 : Math.min(1f, distance / threshold) * 345f;
            canvas.drawArc(center - radius, center - radius, center + radius, center + radius,
                    rotation - 90, sweep, false, paint);
            if (animate && isShown()) postInvalidateOnAnimation();
        }
    }
}
