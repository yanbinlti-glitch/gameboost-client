package cn.xiaoduola.gameboost;

import android.animation.*;
import android.content.Context;
import android.view.*;
import android.widget.*;

/** Local picker segments keep the dialog and its keyboard/focus stable while changing panels. */
@android.annotation.SuppressLint("ViewConstructor") // Programmatic titles and selection are required.
final class ThemeSegmentControl extends FrameLayout {
    interface Selected {void select(int index);}
    private final View pill;
    private final LinearLayout row;
    private final TextView[] labels;
    private final Selected listener;
    private ValueAnimator animator;
    private int selected;
    private float position;
    ThemeSegmentControl(Context c,String[] titles,int initial,Selected listener){
        super(c);this.listener=listener;selected=initial;position=initial;setPadding(dp(3),dp(3),dp(3),dp(3));setClipChildren(false);setClipToPadding(false);setBackground(GlassStyle.surface(c,24,GlassStyle.NORMAL));
        pill=new View(c);pill.setBackground(GlassStyle.gradient(c,22,ThemePalette.current().primaryColors(),0,0));pill.setTag("segment_selection");pill.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);addView(pill);
        row=new LinearLayout(c);addView(row);labels=new TextView[titles.length];for(int i=0;i<titles.length;i++){final int index=i;TextView label=SoftUi.text(c,titles[i],14,ThemePalette.current().text,false);labels[i]=label;label.setGravity(Gravity.CENTER);label.setPadding(dp(2),dp(6),dp(2),dp(6));label.setMinHeight(dp(38));label.setTag("segment_"+i);label.setOnClickListener(v->select(index));UiMotion.bindPress(label);row.addView(label,new LinearLayout.LayoutParams(0,-1,1));}colors();
    }
    private int dp(float n){return SoftUi.dp(getContext(),n);}
    private void colors(){for(int i=0;i<labels.length;i++){labels[i].setSelected(i==selected);labels[i].setTypeface(labels[i].getTypeface(),i==selected?android.graphics.Typeface.BOLD:android.graphics.Typeface.NORMAL);labels[i].setTextColor(i==selected?ThemePalette.current().onAccent:ThemePalette.current().text);labels[i].setContentDescription(labels[i].getText()+(i==selected?"，已选":""));}}
    private void position(){pill.setTranslationX(position*(getWidth()-dp(6))/labels.length);}
    private void select(int index){if(index==selected)return;selected=index;colors();if(animator!=null){animator.cancel();animator=null;}if(UiMotion.enabled()&&isAttachedToWindow()){ValueAnimator value=ValueAnimator.ofFloat(position,index);animator=value;value.setDuration(240);value.setInterpolator(new android.view.animation.PathInterpolator(.2f,.8f,.2f,1));value.addUpdateListener(a->{if(!UiMotion.enabled()){value.cancel();position=selected;}else position=(float)a.getAnimatedValue();position();});value.addListener(new AnimatorListenerAdapter(){@Override public void onAnimationEnd(Animator a){if(animator==a)animator=null;}});value.start();}else{position=index;position();}listener.select(index);}
    @Override protected void onMeasure(int w,int h){int width=MeasureSpec.getSize(w);row.measure(MeasureSpec.makeMeasureSpec(Math.max(0,width-dp(6)),MeasureSpec.EXACTLY),MeasureSpec.makeMeasureSpec(dp(70),MeasureSpec.AT_MOST));int height=resolveSize(row.getMeasuredHeight()+dp(6),h);setMeasuredDimension(width,height);row.measure(MeasureSpec.makeMeasureSpec(Math.max(0,width-dp(6)),MeasureSpec.EXACTLY),MeasureSpec.makeMeasureSpec(Math.max(0,height-dp(6)),MeasureSpec.EXACTLY));pill.measure(MeasureSpec.makeMeasureSpec(Math.max(1,(width-dp(6))/labels.length),MeasureSpec.EXACTLY),MeasureSpec.makeMeasureSpec(Math.max(1,height-dp(6)),MeasureSpec.EXACTLY));}
    @Override protected void onLayout(boolean changed,int l,int t,int r,int b){row.layout(dp(3),dp(3),getWidth()-dp(3),getHeight()-dp(3));pill.layout(dp(3),dp(3),dp(3)+pill.getMeasuredWidth(),getHeight()-dp(3));position();}
    @Override protected void onDetachedFromWindow(){if(animator!=null){animator.cancel();animator=null;}position=selected;super.onDetachedFromWindow();}
}
