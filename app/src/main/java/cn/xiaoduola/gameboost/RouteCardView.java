package cn.xiaoduola.gameboost;

import android.animation.ValueAnimator;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.graphics.text.LineBreaker;
import android.os.Bundle;
import android.text.Layout;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.StaticLayout;
import android.text.style.ReplacementSpan;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.LinearInterpolator;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Larger route identity and a stable exit row inside the combined network panel. */
final class RouteCardView extends LinearLayout {

    private final LinearLayout heading,exitRow;
    private final NameLine titleLine;
    private final View selector;
    private final BreathingDot stateDot;
    private final TextView name,ip;
    private final ExitSpinner spinner;
    private String routeName="未选择线路";
    private int lastInnerWidth=-1;
    private float lastFontScale=-1;
    private boolean canRefresh;

    public RouteCardView(Context context){this(context,()->{});}

    RouteCardView(Context context,Runnable selectRoute){
        super(context);
        setTag("route_card");setOrientation(VERTICAL);setGravity(Gravity.CENTER_VERTICAL);
        setEmbedded(false);
        heading=new LinearLayout(context);heading.setGravity(Gravity.CENTER_VERTICAL);heading.setClipChildren(false);
        name=label("",21,ThemePalette.current().text,false);name.setTag("route_name");
        stateDot=new BreathingDot(context);stateDot.setTag("route_state_dot");
        titleLine=new NameLine(context,name,stateDot);
        heading.addView(titleLine,new LayoutParams(0,-2,1));
        selector=selector(selectRoute);
        LayoutParams selectParams=new LayoutParams(dp(102),-2);selectParams.setMarginStart(dp(8));
        heading.addView(selector,selectParams);addView(heading,new LayoutParams(-1,-2));

        exitRow=new LinearLayout(context);exitRow.setGravity(Gravity.CENTER_VERTICAL);
        exitRow.setMinimumHeight(dp(34));exitRow.setPadding(0,dp(6),0,dp(6));exitRow.setTag("route_exit");exitRow.setFocusable(true);
        exitRow.setOnClickListener(view->{if(canRefresh)ProbeRunner.refreshExit();else selectRoute.run();});
        ip=label("",14,ThemePalette.current().muted,false);ip.setTag("route_ip");
        exitRow.addView(ip,new LayoutParams(0,-2,1));
        spinner=new ExitSpinner(context);spinner.setTag("route_exit_loading");
        LayoutParams spinParams=new LayoutParams(dp(18),dp(18));spinParams.setMarginStart(dp(8));
        exitRow.addView(spinner,spinParams);addView(exitRow,new LayoutParams(-1,-2));
        setFocusable(true);setOnClickListener(view->selectRoute.run());
        setConnection(routeName,false);setExit(getContext().getString(R.string.exit_unchecked),false);
    }

    /** The enclosing network panel owns one continuous glass surface. */
    void setEmbedded(boolean embedded){
        setBackground(embedded?null:GlassStyle.surface(getContext(),18,GlassStyle.NORMAL));
        setPadding(dp(14),embedded?dp(3):dp(7),dp(14),embedded?dp(2):dp(7));
        lastInnerWidth=-1;
    }

    void setConnection(String selectedName,boolean paired){
        String next=paired&&selectedName!=null&&!selectedName.isEmpty()?selectedName:"未选择线路";
        boolean changed=!next.equals(routeName);
        if(changed){routeName=next;lastInnerWidth=-1;requestLayout();}
        if(changed||!next.contentEquals(name.getText()))name.setText(spacedFlag(next));
        setContentDescription("当前线路："+routeName+"，点击切换线路");
    }

    void setExit(String value,boolean connected){
        canRefresh=connected;
        boolean ready=connected&&isIpv4(value);
        String result=!connected?getContext().getString(R.string.exit_unchecked)
                :ready?value+"（已就绪）":value==null||value.isEmpty()?"检测中":value;
        ip.setText(getContext().getString(R.string.exit_ip_value,result));
        stateDot.setConnected(connected);
        spinner.setLoading(connected&&!ready);
        exitRow.setContentDescription(ip.getText()+(connected?"，点击重新检测":"，点击切换线路"));
    }

    private static boolean isIpv4(String value){
        if(value==null||!value.matches("[0-9]{1,3}(\\.[0-9]{1,3}){3}"))return false;
        for(String part:value.split("\\."))if(Integer.parseInt(part)>255)return false;
        return true;
    }

    @Override protected void onMeasure(int widthSpec,int heightSpec){
        int innerWidth=Math.max(dp(60),MeasureSpec.getSize(widthSpec)-getPaddingLeft()-getPaddingRight());
        float fontScale=getResources().getConfiguration().fontScale;
        if(innerWidth!=lastInnerWidth||fontScale!=lastFontScale){
            lastInnerWidth=innerWidth;lastFontScale=fontScale;
            boolean stacked=innerWidth<dp(240)||fontScale>1.3f;
            heading.setOrientation(stacked?VERTICAL:HORIZONTAL);
            LayoutParams titleParams=new LayoutParams(stacked?-1:0,-2,stacked?0:1);
            if(!stacked){titleParams.gravity=Gravity.BOTTOM;titleParams.bottomMargin=dp(7);}
            titleLine.setLayoutParams(titleParams);
            selector.measure(MeasureSpec.makeMeasureSpec(innerWidth,MeasureSpec.AT_MOST),
                    MeasureSpec.makeMeasureSpec(0,MeasureSpec.UNSPECIFIED));
            int selectorWidth=Math.min(innerWidth,Math.max(dp(102),selector.getMeasuredWidth()));
            LayoutParams selection=new LayoutParams(stacked?-2:selectorWidth,-2);
            selection.gravity=Gravity.END;selection.setMarginStart(stacked?0:dp(8));selector.setLayoutParams(selection);
            reserveExitHeight(Math.max(dp(40),innerWidth-dp(26)));
        }
        super.onMeasure(widthSpec,heightSpec);
    }

    @SuppressLint("InlinedApi")
    private void reserveExitHeight(int width){
        String[] samples={"出口 IP：未检测","出口 IP：255.255.255.255（已就绪）","出口 IP：检测未就绪","出口 IP：检测失败"};
        int rows=1;
        for(String sample:samples){
            Layout text=StaticLayout.Builder.obtain(sample,0,sample.length(),ip.getPaint(),width)
                    .setIncludePad(false).setBreakStrategy(LineBreaker.BREAK_STRATEGY_SIMPLE).build();
            rows=Math.max(rows,text.getLineCount());
        }
        TextView probe=label("",14,ThemePalette.current().muted,false);probe.setLines(rows);
        probe.setLayoutParams(new LayoutParams(width,-2));int height=0;
        for(String sample:samples){
            probe.setText(sample);probe.measure(MeasureSpec.makeMeasureSpec(width,MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(0,MeasureSpec.UNSPECIFIED));height=Math.max(height,probe.getMeasuredHeight());
        }
        ip.setLines(rows);ip.setLayoutParams(new LayoutParams(0,height,1));
    }

    private View selector(Runnable action){
        LinearLayout control=new LinearLayout(getContext());control.setTag("route_switch");control.setGravity(Gravity.CENTER);
        control.setMinimumHeight(dp(48));control.setMinimumWidth(dp(102));
        TextView text=label("切换线路",15,ThemePalette.current().accent,false);text.setMaxLines(1);text.setGravity(Gravity.CENTER);control.addView(text);
        control.addView(new IconView(getContext(),"chevron",ThemePalette.current().accent),new LayoutParams(dp(15),dp(15)));
        GradientDrawable mask=new GradientDrawable();mask.setColor(ThemePalette.tonal(ThemePalette.C_00173B3D));mask.setCornerRadius(dp(12));
        control.setBackground(new RippleDrawable(ColorStateList.valueOf(ThemePalette.tonal(ThemePalette.C_3350E8C1)),mask,null));
        control.setContentDescription("切换主平台分发的线路");control.setOnClickListener(view->action.run());control.setFocusable(true);
        return control;
    }

    /** Change only glyph advance; the administrator's exact UTF-16 name stays intact. */
    private CharSequence spacedFlag(String value){
        int end=0,count=0;
        while(end<value.length()){
            int point=value.codePointAt(end);if(point<0x1F1E6||point>0x1F1FF)break;
            end+=Character.charCount(point);count++;
        }
        if(count<2||end==value.length())return value;
        int flagEnd=end;
        while(end<value.length()){
            int point=value.codePointAt(end);
            if(!Character.isWhitespace(point)&&!Character.isSpaceChar(point))break;
            end+=Character.charCount(point);
        }
        if(end==value.length())return value;
        SpannableString styled=new SpannableString(value);
        styled.setSpan(new FlagSpacingSpan(flagEnd,dp(6)),0,end,Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return styled;
    }

    private static final class FlagSpacingSpan extends ReplacementSpan{
        private final int flagEnd,gap;
        FlagSpacingSpan(int flagEnd,int gap){this.flagEnd=flagEnd;this.gap=gap;}
        @Override public int getSize(Paint paint,CharSequence text,int start,int end,Paint.FontMetricsInt metrics){
            if(metrics!=null)paint.getFontMetricsInt(metrics);
            return (int)Math.ceil(paint.measureText(text,start,flagEnd))+gap;
        }
        @Override public void draw(Canvas canvas,CharSequence text,int start,int end,float x,int top,int y,int bottom,Paint paint){
            canvas.drawText(text,start,flagEnd,x,y,paint);
        }
    }

    @SuppressLint("InlinedApi")
    private TextView label(String text,int size,int color,boolean bold){
        TextView view=new TextView(getContext());view.setText(text);view.setTextSize(size);view.setTextColor(color);
        view.setIncludeFontPadding(false);view.setTypeface(Typeface.create("sans-serif",bold?Typeface.BOLD:Typeface.NORMAL));
        view.setBreakStrategy(LineBreaker.BREAK_STRATEGY_SIMPLE);return view;
    }

    /** The dot follows the last rendered glyph, rather than the remaining weighted cell. */
    private final class NameLine extends ViewGroup{
        private final TextView title;private final View dot;
        NameLine(Context context,TextView title,View dot){
            super(context);this.title=title;this.dot=dot;setClipChildren(false);setClipToPadding(false);
            addView(title,new ViewGroup.LayoutParams(-2,-2));addView(dot,new ViewGroup.LayoutParams(dp(6),dp(6)));
        }
        @Override protected void onMeasure(int widthSpec,int heightSpec){
            int available=MeasureSpec.getSize(widthSpec),dotSize=dp(6),gap=dp(6);
            title.measure(MeasureSpec.makeMeasureSpec(Math.max(1,available-dotSize-gap),MeasureSpec.AT_MOST),
                    MeasureSpec.makeMeasureSpec(0,MeasureSpec.UNSPECIFIED));
            dot.measure(MeasureSpec.makeMeasureSpec(dotSize,MeasureSpec.EXACTLY),MeasureSpec.makeMeasureSpec(dotSize,MeasureSpec.EXACTLY));
            setMeasuredDimension(resolveSize(title.getMeasuredWidth()+gap+dotSize,widthSpec),
                    resolveSize(Math.max(title.getMeasuredHeight(),dotSize),heightSpec));
        }
        @Override protected void onLayout(boolean changed,int l,int t,int r,int b){
            int titleTop=(getHeight()-title.getMeasuredHeight())/2;
            title.layout(0,titleTop,title.getMeasuredWidth(),titleTop+title.getMeasuredHeight());
            Layout text=title.getLayout();int x=title.getMeasuredWidth()+dp(6),center=getHeight()/2;
            if(text!=null&&text.getLineCount()>0){
                int last=text.getLineCount()-1;
                x=title.getLeft()+title.getTotalPaddingLeft()+(int)Math.ceil(text.getLineRight(last))+dp(6);
                center=titleTop+title.getTotalPaddingTop()+(text.getLineTop(last)+text.getLineBottom(last))/2;
            }
            int dotWidth=dot.getMeasuredWidth(),dotHeight=dot.getMeasuredHeight();x=Math.min(Math.max(0,x),Math.max(0,getWidth()-dotWidth));
            dot.layout(x,Math.max(0,center-dotHeight/2),x+dotWidth,Math.max(0,center-dotHeight/2)+dotHeight);
        }
    }

    /** Fixed geometry with a softly breathing halo; it is not an online-status probe. */
    private static final class BreathingDot extends View{
        private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
        private final float unit;
        private final Shader halo;
        private final Activity host;
        private ValueAnimator animator;
        private boolean attached,hostResumed;
        private float phase=.25f;
        private final Application.ActivityLifecycleCallbacks lifecycle=new Application.ActivityLifecycleCallbacks(){
            @Override public void onActivityCreated(Activity a,Bundle state){}
            @Override public void onActivityStarted(Activity a){}
            @Override public void onActivityResumed(Activity a){if(a==host){hostResumed=true;syncAnimation();}}
            @Override public void onActivityPaused(Activity a){if(a==host){hostResumed=false;syncAnimation();}}
            @Override public void onActivityStopped(Activity a){}
            @Override public void onActivitySaveInstanceState(Activity a,Bundle state){}
            @Override public void onActivityDestroyed(Activity a){if(a==host){hostResumed=false;syncAnimation();}}
        };
        BreathingDot(Context context){
            super(context);unit=context.getResources().getDisplayMetrics().density;host=ExitSpinner.findActivity(context);
            halo=new RadialGradient(3*unit,3*unit,8*unit,new int[]{ThemePalette.tonal(ThemePalette.C_B650F8CB),ThemePalette.tonal(ThemePalette.C_4850E8C1),ThemePalette.tonal(ThemePalette.C_0050E8C1)},
                    new float[]{0,.4f,1},Shader.TileMode.CLAMP);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }
        void setConnected(boolean connected){setVisibility(connected?VISIBLE:INVISIBLE);syncAnimation();}
        @Override protected void onAttachedToWindow(){
            super.onAttachedToWindow();attached=true;hostResumed=true;
            if(host!=null)host.getApplication().registerActivityLifecycleCallbacks(lifecycle);syncAnimation();
        }
        @Override protected void onDetachedFromWindow(){
            attached=false;stopAnimation();if(host!=null)host.getApplication().unregisterActivityLifecycleCallbacks(lifecycle);
            super.onDetachedFromWindow();
        }
        @Override public void onWindowFocusChanged(boolean focus){super.onWindowFocusChanged(focus);syncAnimation();}
        @Override protected void onWindowVisibilityChanged(int visibility){super.onWindowVisibilityChanged(visibility);syncAnimation();}
        @Override protected void onVisibilityChanged(View changed,int visibility){super.onVisibilityChanged(changed,visibility);syncAnimation();}
        private void syncAnimation(){
            if(!attached||!hostResumed||!isShown()||getWindowVisibility()!=VISIBLE||!hasWindowFocus()||!ValueAnimator.areAnimatorsEnabled()){
                stopAnimation();return;
            }
            if(animator!=null)return;
            animator=ValueAnimator.ofFloat(0,1);animator.setDuration(2600);animator.setRepeatCount(ValueAnimator.INFINITE);
            animator.setInterpolator(new LinearInterpolator());animator.addUpdateListener(value->{phase=(float)value.getAnimatedValue();invalidateGlow();});animator.start();
        }
        private void stopAnimation(){if(animator!=null){animator.cancel();animator.removeAllUpdateListeners();animator=null;}phase=.25f;invalidateGlow();}
        private void invalidateGlow(){invalidate();if(getParent() instanceof View)((View)getParent()).invalidate();}
        @Override protected void onDraw(Canvas canvas){
            super.onDraw(canvas);float light=.5f-.5f*(float)Math.cos(phase*Math.PI*2);
            paint.setShader(halo);paint.setAlpha(110+Math.round(110*light));canvas.drawCircle(3*unit,3*unit,8*unit,paint);
            paint.setShader(null);paint.setColor(ThemePalette.current().accent);paint.setAlpha(175+Math.round(80*light));canvas.drawCircle(3*unit,3*unit,2.5f*unit,paint);
            paint.setColor(ThemePalette.tonal(ThemePalette.C_FFC0FFE8));paint.setAlpha(100+Math.round(90*light));canvas.drawCircle(2.6f*unit,2.6f*unit,1.1f*unit,paint);
        }
    }

    /** A visual wait indicator only: it never sends or retries a probe request. */
    private static final class ExitSpinner extends View{
        private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF ring=new RectF();
        private final Activity host;
        private ValueAnimator animator;
        private boolean loading,attached,hostResumed;
        private float phase;
        private final Application.ActivityLifecycleCallbacks lifecycle=new Application.ActivityLifecycleCallbacks(){
            @Override public void onActivityCreated(Activity a,Bundle state){}
            @Override public void onActivityStarted(Activity a){}
            @Override public void onActivityResumed(Activity a){if(a==host){hostResumed=true;syncAnimation();}}
            @Override public void onActivityPaused(Activity a){if(a==host){hostResumed=false;syncAnimation();}}
            @Override public void onActivityStopped(Activity a){}
            @Override public void onActivitySaveInstanceState(Activity a,Bundle state){}
            @Override public void onActivityDestroyed(Activity a){if(a==host){hostResumed=false;syncAnimation();}}
        };
        ExitSpinner(Context context){
            super(context);host=findActivity(context);paint.setColor(ThemePalette.current().accent);paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(Math.max(1,context.getResources().getDisplayMetrics().density*1.6f));paint.setStrokeCap(Paint.Cap.ROUND);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);setVisibility(INVISIBLE);
        }
        void setLoading(boolean value){loading=value;setVisibility(value?VISIBLE:INVISIBLE);syncAnimation();}
        @Override protected void onAttachedToWindow(){
            super.onAttachedToWindow();attached=true;hostResumed=true;
            if(host!=null)host.getApplication().registerActivityLifecycleCallbacks(lifecycle);syncAnimation();
        }
        @Override protected void onDetachedFromWindow(){
            attached=false;stopAnimation();if(host!=null)host.getApplication().unregisterActivityLifecycleCallbacks(lifecycle);
            super.onDetachedFromWindow();
        }
        @Override public void onWindowFocusChanged(boolean focus){super.onWindowFocusChanged(focus);syncAnimation();}
        @Override protected void onWindowVisibilityChanged(int visibility){super.onWindowVisibilityChanged(visibility);syncAnimation();}
        @Override protected void onVisibilityChanged(View changed,int visibility){super.onVisibilityChanged(changed,visibility);syncAnimation();}
        @Override protected void onSizeChanged(int w,int h,int oldw,int oldh){
            super.onSizeChanged(w,h,oldw,oldh);float inset=paint.getStrokeWidth();ring.set(inset,inset,w-inset,h-inset);
        }
        private void syncAnimation(){
            if(!loading||!attached||!hostResumed||!isShown()||getWindowVisibility()!=VISIBLE||!hasWindowFocus()||!ValueAnimator.areAnimatorsEnabled()){
                stopAnimation();return;
            }
            if(animator!=null)return;
            animator=ValueAnimator.ofFloat(0,1);animator.setDuration(1000);animator.setRepeatCount(ValueAnimator.INFINITE);
            animator.setInterpolator(new LinearInterpolator());animator.addUpdateListener(value->{phase=(float)value.getAnimatedValue();invalidate();});animator.start();
        }
        private void stopAnimation(){if(animator!=null){animator.cancel();animator.removeAllUpdateListeners();animator=null;}phase=0;invalidate();}
        @Override protected void onDraw(Canvas canvas){super.onDraw(canvas);canvas.drawArc(ring,phase*360-90,265,false,paint);}
        private static Activity findActivity(Context context){
            while(context instanceof ContextWrapper){if(context instanceof Activity)return (Activity)context;Context next=((ContextWrapper)context).getBaseContext();if(next==context)break;context=next;}
            return context instanceof Activity?(Activity)context:null;
        }
    }

    private int dp(float value){return Math.round(value*getResources().getDisplayMetrics().density);}
}
