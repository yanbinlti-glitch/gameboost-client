package cn.xiaoduola.gameboost;

import android.content.Context;
import android.graphics.Typeface;
import android.view.*;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.*;

/** Persistent, vsync-driven navigation with an interruptible spring and direct finger tracking. */
final class FloatingTabBar extends FrameLayout implements Choreographer.FrameCallback {
    interface SelectionListener { boolean select(int index); }
    private static final String[] LABELS={"加速","游戏","小工具","我的"};
    private static final String[] SYMBOLS={"bolt","game","toolbox","person"};
    private final View pill;
    private final LinearLayout row;
    private final LinearLayout[] entries=new LinearLayout[4];
    private final IconView[] icons=new IconView[4];
    private final TextView[] words=new TextView[4];
    private final int slop;
    private final SelectionListener listener;
    private final Choreographer choreographer=Choreographer.getInstance();
    private int selected,preview,pointer=-1;
    private float position,target,velocity,downX,downY;
    private boolean touching,dragging,aborted,springRunning;
    private long lastFrame;

    public FloatingTabBar(Context context){this(context,0,null);}
    FloatingTabBar(Context context,int initial,SelectionListener listener){
        super(context);this.listener=listener;selected=preview=Math.max(0,Math.min(3,initial));position=target=selected;
        slop=ViewConfiguration.get(context).getScaledTouchSlop();setClipChildren(false);setClipToPadding(false);
        setBackground(GlassStyle.surface(context,ThemePalette.current().options.fixed()?0:29,GlassStyle.NAV));GlassStyle.softShadow(this,ThemePalette.current().dark?3:14);
        setClickable(true);setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        pill=new View(context);pill.setTag("nav_selection");int fill=ThemePalette.current().defaultColors()?ThemePalette.current().dark?0xFF263F61:0xFFE0EAFF:ThemePalette.mix(ThemePalette.current().surface,ThemePalette.current().accent,ThemePalette.current().dark?.25f:.13f);
        pill.setBackground(GlassStyle.gradient(context,24,new int[]{fill,fill},0,0));pill.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        addView(pill,new FrameLayout.LayoutParams(1,1));
        row=new LinearLayout(context);row.setGravity(Gravity.CENTER_VERTICAL);row.setClipChildren(false);row.setClipToPadding(false);addView(row,new FrameLayout.LayoutParams(-1,-1));
        for(int i=0;i<4;i++){
            final int index=i;LinearLayout entry=new LinearLayout(context);entries[i]=entry;entry.setOrientation(LinearLayout.VERTICAL);entry.setGravity(Gravity.CENTER);entry.setTag("nav_"+i);entry.setFocusable(true);entry.setClickable(true);
            IconView icon=new IconView(context,SYMBOLS[i],ThemePalette.current().muted);icons[i]=icon;icon.setSelectionGlowEnabled(false);entry.addView(icon,new LinearLayout.LayoutParams(dp(22),dp(22)));
            TextView text=SoftUi.text(context,LABELS[i],10,ThemePalette.current().muted,false);words[i]=text;text.setTag("nav_label_"+i);text.setGravity(Gravity.CENTER);text.setPadding(0,dp(3),0,0);text.setMaxLines(1);text.setAutoSizeTextTypeUniformWithConfiguration(7,10,1,android.util.TypedValue.COMPLEX_UNIT_SP);text.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);entry.addView(text,new LinearLayout.LayoutParams(-1,-2));
            entry.setContentDescription(LABELS[i]);entry.setOnClickListener(v->commit(index));
            entry.setAccessibilityDelegate(new AccessibilityDelegate(){@Override public void onInitializeAccessibilityNodeInfo(View host,AccessibilityNodeInfo info){super.onInitializeAccessibilityNodeInfo(host,info);info.setClassName("android.widget.Button");info.setSelected(index==selected);info.setCollectionItemInfo(AccessibilityNodeInfo.CollectionItemInfo.obtain(0,1,index,1,false,index==selected));}});
            row.addView(entry,new LinearLayout.LayoutParams(0,-1,1));
        }
        updateDescriptions();updateVisuals();
    }
    private int dp(float n){return SoftUi.dp(getContext(),n);}
    void select(int index){
        int next=Math.max(0,Math.min(3,index));
        if(next==selected)return;selected=next;updateDescriptions();
        if(!touching)settle(next);
    }
    private void commit(int index){
        int old=selected;selected=Math.max(0,Math.min(3,index));updateDescriptions();settle(selected);
        if(listener!=null&&!listener.select(selected)){selected=old;updateDescriptions();settle(old);}
    }
    private void updateDescriptions(){for(int i=0;i<4;i++)entries[i].setContentDescription(LABELS[i]+(i==selected?"，当前页面":"，切换页面"));}
    private void updateVisuals(){
        if(row==null)return;float cell=(getWidth()-dp(12))/4f;pill.setTranslationX(position*Math.max(0,cell));
        int nearest=Math.max(0,Math.min(3,Math.round(position)));
        for(int i=0;i<4;i++){
            float weight=Math.max(0,1-Math.abs(position-i));int color=ThemePalette.mix(ThemePalette.current().muted,ThemePalette.current().accent,weight);
            icons[i].setColor(color);icons[i].setSelected(i==nearest);words[i].setTextColor(color);
            words[i].setTypeface(Typeface.create(UiTypography.type(UiTypography.face(ThemePalette.current().options.font())),i==nearest?Typeface.BOLD:Typeface.NORMAL));entries[i].setSelected(i==selected);
        }
        invalidate();
    }
    @Override protected void onMeasure(int widthSpec,int heightSpec){
        int width=MeasureSpec.getSize(widthSpec),height=resolveSize(dp(58),heightSpec);setMeasuredDimension(width,height);
        int inner=Math.max(0,width-dp(12)),h=Math.max(0,height-dp(10));
        row.measure(MeasureSpec.makeMeasureSpec(inner,MeasureSpec.EXACTLY),MeasureSpec.makeMeasureSpec(h,MeasureSpec.EXACTLY));
        pill.measure(MeasureSpec.makeMeasureSpec(Math.max(1,Math.round(inner/4f-dp(4))),MeasureSpec.EXACTLY),MeasureSpec.makeMeasureSpec(h,MeasureSpec.EXACTLY));
    }
    @Override protected void onLayout(boolean changed,int l,int t,int r,int b){
        int x=dp(6),y=dp(5);row.layout(x,y,x+row.getMeasuredWidth(),y+row.getMeasuredHeight());pill.layout(x+dp(2),y,x+dp(2)+pill.getMeasuredWidth(),y+pill.getMeasuredHeight());updateVisuals();
    }
    private boolean canMove(){return UiMotion.enabled()&&isAttachedToWindow()&&isShown()&&getWindowVisibility()==VISIBLE;}
    private void settle(float destination){
        target=destination;
        if(!canMove()){stopSpring();position=target;velocity=0;updateVisuals();return;}
        if(!springRunning){springRunning=true;lastFrame=0;choreographer.postFrameCallback(this);}
    }
    @Override public void doFrame(long nanos){
        if(!springRunning)return;
        if(!canMove()){stopSpring();position=target;velocity=0;updateVisuals();return;}
        float dt=lastFrame==0?1f/60f:Math.max(0,Math.min(.032f,(nanos-lastFrame)/1_000_000_000f));lastFrame=nanos;advanceSpring(dt);
        if(Math.abs(position-target)<.002f&&Math.abs(velocity)<.02f){position=target;velocity=0;springRunning=false;updateVisuals();}
        else choreographer.postFrameCallback(this);
    }
    private void advanceSpring(float seconds){
        float remaining=Math.min(.032f,Math.max(0,seconds));
        while(remaining>0){float dt=Math.min(remaining,1f/240f);velocity+=((target-position)*380-velocity*34)*dt;position+=velocity*dt;remaining-=dt;}
        if(position<0){position=0;velocity=Math.max(0,velocity);}if(position>3){position=3;velocity=Math.min(0,velocity);}updateVisuals();
    }
    private void stopSpring(){choreographer.removeFrameCallback(this);springRunning=false;lastFrame=0;}
    private float fingerPosition(float x){return Math.max(0,Math.min(3,(x-dp(6))/Math.max(1,(getWidth()-dp(12))/4f)-.5f));}
    private boolean insideRelease(float x,float y){return x>=-dp(24)&&x<=getWidth()+dp(24)&&y>=-dp(24)&&y<=getHeight()+dp(24);}
    private void press(boolean down){
        pill.animate().cancel();if(!UiMotion.enabled()){pill.setScaleX(1);pill.setScaleY(1);return;}
        pill.animate().scaleX(down?1.025f:1).scaleY(down?1.04f:1).setDuration(down?100:220).setInterpolator(new android.view.animation.DecelerateInterpolator()).start();
    }
    @Override public boolean onInterceptTouchEvent(android.view.MotionEvent event){return true;}
    @Override public boolean onTouchEvent(android.view.MotionEvent event){
        switch(event.getActionMasked()){
            case android.view.MotionEvent.ACTION_DOWN:
                if(!isEnabled())return false;touching=true;dragging=false;aborted=false;pointer=event.getPointerId(0);downX=event.getX();downY=event.getY();preview=Math.round(fingerPosition(downX));settle(preview);press(true);if(getParent()!=null)getParent().requestDisallowInterceptTouchEvent(true);return true;
            case android.view.MotionEvent.ACTION_POINTER_DOWN:
                aborted=true;dragging=false;settle(selected);press(false);return true;
            case android.view.MotionEvent.ACTION_MOVE:
                if(!touching||aborted)return true;int at=event.findPointerIndex(pointer);if(at<0){aborted=true;settle(selected);return true;}
                float x=event.getX(at),y=event.getY(at),dx=Math.abs(x-downX),dy=Math.abs(y-downY);
                if(!dragging&&dy>slop&&dy>dx){aborted=true;settle(selected);press(false);return true;}
                if(!dragging&&dx>slop&&dx>=dy)dragging=true;
                if(dragging){stopSpring();velocity=0;position=fingerPosition(x);int hover=Math.round(position);if(hover!=preview){preview=hover;performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);}updateVisuals();}return true;
            case android.view.MotionEvent.ACTION_UP:
                if(!touching)return true;int up=event.findPointerIndex(pointer);boolean accept=!aborted&&up>=0&&insideRelease(event.getX(up),event.getY(up));int next=up>=0?Math.round(fingerPosition(event.getX(up))):selected;
                touching=false;dragging=false;pointer=-1;press(false);if(getParent()!=null)getParent().requestDisallowInterceptTouchEvent(false);
                if(accept){commit(next);performClick();}else settle(selected);return true;
            case android.view.MotionEvent.ACTION_CANCEL:
                cancelInteraction();return true;
            default:return touching;
        }
    }
    @Override public boolean performClick(){super.performClick();return true;}
    void cancelInteraction(){touching=false;dragging=false;aborted=true;pointer=-1;stopSpring();position=target=selected;velocity=0;press(false);updateVisuals();if(getParent()!=null)getParent().requestDisallowInterceptTouchEvent(false);}
    @Override protected void onDetachedFromWindow(){cancelInteraction();pill.animate().cancel();pill.setScaleX(1);pill.setScaleY(1);super.onDetachedFromWindow();}
    @Override protected void onWindowVisibilityChanged(int visibility){super.onWindowVisibilityChanged(visibility);if(pill!=null&&visibility!=VISIBLE)cancelInteraction();}
}
