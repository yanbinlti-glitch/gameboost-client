package cn.xiaoduola.gameboost;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.animation.LinearInterpolator;
import android.widget.FrameLayout;
import android.widget.TextView;

/** Fixed-geometry native control. The activity supplies all connection actions. */
final class AccelerationButtonView extends FrameLayout {
    static final int FRAME_SIZE_DP=340, FRAME_WIDTH_DP=320;
    static final int DISC_DIAMETER_DP=256, BUTTON_WIDTH_DP=136, BUTTON_HEIGHT_DP=40;
    private final float preferredDiameterDp;
    private Bitmap swordShadow;
    private final RectF shadowBounds=new RectF(-50,-116,50,104);
    private final Path shadowSilhouette=new Path();
    private final Shader discShade=new RadialGradient(150,137,111,new int[]{0,0x203B5A8C,0},new float[]{0,.88f,1},Shader.TileMode.CLAMP);
    private final RectF discHighlight=new RectF(45,27,255,237);
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path blade=new Path(), bladeShadow=new Path(), spark=new Path();
    private final Shader idleHalo, readyHalo, disc;
    private final Shader steel=new LinearGradient(-14,0,14,0,
            new int[]{0xFFF8FCFF,0xFFDDE5EF,0xFFFAFDFF,0xFF9CAABB,0xFF65758A},
            new float[]{0,.45f,.5f,.54f,1},Shader.TileMode.CLAMP);
    private final Shader leather=new LinearGradient(-6,0,6,0,
            new int[]{0xFF3D241A,0xFF8D5932,0xFF4D2E20},null,Shader.TileMode.CLAMP);
    private final Shader gold=new LinearGradient(-24,24,24,38,
            new int[]{0xFFFFE7A7,0xFFE2B563,0xFFAB752B},null,Shader.TileMode.CLAMP);
    private final Shader pommel=new RadialGradient(-2,74,9,
            new int[]{0xFFFFE8AF,0xFFD2A24F,0xFF996526},null,Shader.TileMode.CLAMP);
    private final LinearGradient shine=new LinearGradient(0,-12,0,12,
            new int[]{0,0xDBFFFFFF,0},null,Shader.TileMode.CLAMP);
    private final Matrix shineMatrix=new Matrix();
    private final TextView label, stop;
    private final GradientDrawable buttonMaterial;
    private DemoConnection.State state=DemoConnection.State.IDLE;
    private ValueAnimator animator;
    private float phase;
    private boolean hostActive;
    private Runnable stopAction=()->{};

    AccelerationButtonView(Context c){
        super(c);
        preferredDiameterDp=Math.min(c.getResources().getConfiguration().screenWidthDp*.66f,256f);
        ThemePalette p=ThemePalette.current();
        idleHalo=halo(p.dark);
        readyHalo=new RadialGradient(150,132,132,
                new int[]{0,0x1234D399,0x8034D399,0x4834D399,0},
                new float[]{0,.60f,.80f,.90f,1},Shader.TileMode.CLAMP);
        disc=new RadialGradient(150,132,106,
                "mono".equals(p.options.style())?(p.dark?new int[]{0xFF2E2E2E,0xFF242424,0xFF1B1B1B}:new int[]{0xFFFFFFFF,0xFFF8F8F8,0xFFECECEC}):p.dark?new int[]{0xFF232E3F,0xFF1D2736,0xFF151D2A}
                        :new int[]{0xFFFFFFFF,0xFFF8FBFF,0xFFE9F3FF},
                new float[]{0,.48f,1},Shader.TileMode.CLAMP);
        blade.moveTo(0,-96);blade.lineTo(-14,-70);blade.lineTo(-12,26);
        blade.lineTo(12,26);blade.lineTo(14,-70);blade.close();
        shadowSilhouette.set(blade);shadowSilhouette.addRoundRect(-24,24,24,37,2,2,Path.Direction.CW);shadowSilhouette.addRoundRect(-6,34,6,70,2,2,Path.Direction.CW);shadowSilhouette.addCircle(0,74,7.5f,Path.Direction.CW);
        bladeShadow.set(blade);bladeShadow.offset(2.3f,2.6f);
        setWillNotDraw(false);setClipChildren(false);setClipToPadding(false);
        setClickable(true);setFocusable(true);

        label=SoftUi.text(c,"开始加速",15,0xFFFFFFFF,true);
        label.setTag("power_label");label.setIncludeFontPadding(false);label.setGravity(Gravity.CENTER);
        label.setMaxLines(1);label.setAutoSizeTextTypeUniformWithConfiguration(8,15,1,android.util.TypedValue.COMPLEX_UNIT_SP);
        label.setPadding(dp(7),0,dp(7),0);
        buttonMaterial=(GradientDrawable)GlassStyle.boostButton(c,false);buttonMaterial.setCornerRadius(dp(20));
        label.setBackground(buttonMaterial);GlassStyle.buttonShadow(label,false);
        label.setOnClickListener(v->performClick());
        addView(label,new FrameLayout.LayoutParams(dp(BUTTON_WIDTH_DP),dp(BUTTON_HEIGHT_DP)));

        stop=SoftUi.text(c,"停止加速",11,p.muted,false);
        stop.setTag("home_stop");stop.setGravity(Gravity.CENTER);
        stop.setMaxLines(1);stop.setAutoSizeTextTypeUniformWithConfiguration(6,11,1,android.util.TypedValue.COMPLEX_UNIT_SP);
        stop.setVisibility(INVISIBLE);stop.setContentDescription("停止当前游戏加速");
        stop.setOnClickListener(v->{if(state==DemoConnection.State.CONNECTED)stopAction.run();});
        addView(stop,new FrameLayout.LayoutParams(dp(BUTTON_WIDTH_DP),dp(22)));
        setState(state);
    }

    private Shader halo(boolean dark){
        ThemePalette p=ThemePalette.current();if(!p.defaultColors())return new RadialGradient(150,132,132,new int[]{0,ThemePalette.alpha(p.accent,.09f),ThemePalette.alpha(p.accent,.50f),ThemePalette.alpha(p.accent,.30f),0},new float[]{0,.60f,.80f,.90f,1},Shader.TileMode.CLAMP);
        return new RadialGradient(150,132,132,
                dark?new int[]{0,0x183B8BFF,0x8034D399,0x503B8BFF,0}
                        :new int[]{0,0x1859A8FF,0x8859A8FF,0x5059A8FF,0},
                new float[]{0,.60f,.80f,.90f,1},Shader.TileMode.CLAMP);
    }
    TextView actionView(){return label;}
    void setStopAction(Runnable action){stopAction=action;}
    void setState(DemoConnection.State next){
        if(state!=next){stopAnimation();state=next;phase=0;
            buttonMaterial.setColors(GlassStyle.boostColors(next==DemoConnection.State.CONNECTED));}
        label.setTextColor(state==DemoConnection.State.CONNECTED||ThemePalette.current().defaultColors()?0xFFFFFFFF:ThemePalette.current().onAccent);
        label.setText(state==DemoConnection.State.CONNECTING?"连接中..."
                :state==DemoConnection.State.STOPPING?"正在停止..."
                :state==DemoConnection.State.CONNECTED?"打开游戏":"开始加速");
        GlassStyle.buttonShadow(label,state==DemoConnection.State.CONNECTED);
        stop.setVisibility(state==DemoConnection.State.CONNECTED?VISIBLE:INVISIBLE);
        setContentDescription(state==DemoConnection.State.CONNECTED?"加速就绪，点击打开游戏"
                :state==DemoConnection.State.CONNECTING?"连接中，点击取消连接":state==DemoConnection.State.STOPPING?"正在停止，请稍候":"开始加速");
        syncAnimation();invalidate();
    }
    void setHostActive(boolean active){hostActive=active;syncAnimation();}
    private int dp(float n){return SoftUi.dp(getContext(),n);}
    int preferredHeightPx(){return dp((float)Math.ceil(preferredDiameterDp*238f/212f+52));}
    private float artScale(int width,int height){
        float density=getResources().getDisplayMetrics().density;
        return Math.max(0,Math.min(preferredDiameterDp*density/212f,Math.min(width/264f,(height-dp(52))/238f)));
    }
    private float artTop(int height,float scale){return (height-(238*scale+dp(52)))/2f;}
    @Override protected void onMeasure(int w,int h){
        super.onMeasure(w,h);
        label.measure(MeasureSpec.makeMeasureSpec(dp(BUTTON_WIDTH_DP),MeasureSpec.EXACTLY),MeasureSpec.makeMeasureSpec(dp(BUTTON_HEIGHT_DP),MeasureSpec.EXACTLY));
        stop.measure(MeasureSpec.makeMeasureSpec(dp(BUTTON_WIDTH_DP),MeasureSpec.EXACTLY),MeasureSpec.makeMeasureSpec(dp(22),MeasureSpec.EXACTLY));
    }
    @Override protected void onLayout(boolean changed,int left,int top,int right,int bottom){
        float scale=artScale(getWidth(),getHeight());
        float discBottom=artTop(getHeight(),scale)+238*scale;
        int start=(getWidth()-label.getMeasuredWidth())/2,buttonTop=Math.round(discBottom-dp(20));
        int stopTop=buttonTop+label.getMeasuredHeight()+dp(10);
        label.layout(start,buttonTop,start+label.getMeasuredWidth(),buttonTop+label.getMeasuredHeight());
        stop.layout(start,stopTop,start+stop.getMeasuredWidth(),stopTop+stop.getMeasuredHeight());
    }
    @Override protected void onSizeChanged(int w,int h,int oldw,int oldh){super.onSizeChanged(w,h,oldw,oldh);prepareSwordShadow();}
    private void prepareSwordShadow(){
        if(swordShadow!=null){swordShadow.recycle();swordShadow=null;}
        if(ThemePalette.current().dark||getWidth()==0||getHeight()==0)return;
        float scale=artScale(getWidth(),getHeight());if(scale<=0)return;
        swordShadow=Bitmap.createBitmap(Math.max(1,(int)Math.ceil(100*scale)),Math.max(1,(int)Math.ceil(220*scale)),Bitmap.Config.ARGB_8888);
        Canvas bitmap=new Canvas(swordShadow);bitmap.scale(scale,scale);bitmap.translate(50,116);
        Paint shade=new Paint(Paint.ANTI_ALIAS_FLAG);shade.setColor(0x283B5A8C);shade.setMaskFilter(new BlurMaskFilter(dp(5)/scale,BlurMaskFilter.Blur.NORMAL));bitmap.drawPath(shadowSilhouette,shade);
    }
    private void drawSwordShadow(Canvas c,float angle,float offset,float scale){
        if(swordShadow==null)return;c.save();c.translate(150+offset+dp(3)/scale,139+dp(6)/scale);c.rotate(angle);
        paint.setShader(null);paint.setColor(0xFFFFFFFF);paint.setFilterBitmap(true);c.drawBitmap(swordShadow,null,shadowBounds,paint);c.restore();
    }
    private void syncAnimation(){
        if(!hostActive||!isAttachedToWindow()||!isShown()||getWindowVisibility()!=VISIBLE
                ||!UiMotion.enabled()||state==DemoConnection.State.STOPPING){stopAnimation();return;}
        if(animator!=null)return;
        animator=ValueAnimator.ofFloat(0,1);animator.setDuration(state==DemoConnection.State.CONNECTING?1600:4200);
        animator.setRepeatCount(ValueAnimator.INFINITE);animator.setInterpolator(new LinearInterpolator());
        animator.addUpdateListener(a->{if(!UiMotion.enabled()){stopAnimation();invalidate();return;}phase=(float)a.getAnimatedValue();invalidate();});
        animator.start();
    }
    private void stopAnimation(){if(animator!=null){animator.cancel();animator.removeAllUpdateListeners();animator=null;}}
    @Override protected void onAttachedToWindow(){super.onAttachedToWindow();if(swordShadow==null)prepareSwordShadow();syncAnimation();}
    @Override protected void onDetachedFromWindow(){stopAnimation();if(swordShadow!=null){swordShadow.recycle();swordShadow=null;}super.onDetachedFromWindow();}
    @Override protected void onWindowVisibilityChanged(int visibility){super.onWindowVisibilityChanged(visibility);syncAnimation();}
    @Override protected void onVisibilityChanged(View v,int visibility){super.onVisibilityChanged(v,visibility);if(label!=null)syncAnimation();}

    @Override protected void onDraw(Canvas c){
        super.onDraw(c);float s=artScale(getWidth(),getHeight());c.save();
        c.translate(getWidth()/2f-150*s,artTop(getHeight(),s));c.scale(s,s);
        boolean ready=state==DemoConnection.State.CONNECTED,working=state==DemoConnection.State.CONNECTING;
        shader(ready?readyHalo:idleHalo);c.drawCircle(150,132,132,paint);
        if(!ThemePalette.current().dark){shader(discShade);c.drawCircle(150,137,111,paint);}
        shader(disc);c.drawCircle(150,132,106,paint);
        paint.setShader(null);paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(1.5f);
        paint.setColor(ThemePalette.current().dark?0x335D8CA3:0xCCFFFFFF);
        c.drawCircle(150,132,105.25f,paint);if(!ThemePalette.current().dark){paint.setColor(0xFFFFFFFF);paint.setStrokeWidth(dp(1.5f)/s);c.drawArc(discHighlight,195,150,false,paint);}paint.setStyle(Paint.Style.FILL);
        float breathe=UiMotion.enabled()?(float)Math.sin(phase*Math.PI*2):0;
        float angle=ready?43:working?combat(phase):41+breathe*1.3f;
        float spread=working?(phase<.33f?phase/.33f*20:phase<.47f?(1-(phase-.33f)/.14f)*20:0):0;
        if(!ThemePalette.current().dark){drawSwordShadow(c,-angle,-3-spread,s);drawSwordShadow(c,angle,3+spread,s);}
        sword(c,-angle,-3-spread,ready);sword(c,angle,3+spread,ready);
        if(working&&phase>.44f&&phase<.83f){
            float progress=(phase-.44f)/.39f;
            paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(2*(1-progress));
            paint.setColor(ThemePalette.alpha(0xFFF4C765,.65f*(1-progress)));
            c.drawCircle(150,132,16+progress*92,paint);paint.setStyle(Paint.Style.FILL);
            for(int i=0;i<14;i++){double a=i*2.399;float distance=7+progress*(28+i%4*13);
                star(c,150+(float)Math.cos(a)*distance,132+(float)Math.sin(a)*distance,
                        2.5f*(1-progress)+.6f,ThemePalette.alpha(0xFFFFD676,1-progress));}
        }else{
            star(c,165,67,4.4f,0xFFE6B953);star(c,124,78,2.5f,0xFFE6B953);
            star(c,221,127,3.8f,0xFFE6B953);star(c,86,158,2.6f,0xFFE6B953);
        }
        c.restore();
    }
    private void shader(Shader value){paint.setShader(value);paint.setAlpha(255);}
    private static float combat(float t){if(t<.33f)return 32-38*t/.33f;if(t<.47f)return -6+56*(t-.33f)/.14f;if(t<.62f)return 50-7*(t-.47f)/.15f;return 43-11*(t-.62f)/.38f;}
    private void sword(Canvas c,float angle,float offset,boolean highlight){
        c.save();c.translate(150+offset,139);c.rotate(angle);
        paint.setShader(null);if(ThemePalette.current().dark){paint.setColor(0x24122336);c.drawPath(bladeShadow,paint);}
        shader(steel);c.drawPath(blade,paint);paint.setShader(null);
        paint.setColor(0xEFFBFEFF);paint.setStrokeWidth(1);c.drawLine(0,-94,0,24,paint);
        paint.setColor(0x80708096);c.drawLine(12,-67,11,24,paint);
        shader(leather);c.drawRoundRect(-6,34,6,70,2,2,paint);
        paint.setShader(null);paint.setColor(0xCC392117);paint.setStrokeWidth(1.3f);
        for(int y=38;y<69;y+=5)c.drawLine(-6,y+3,6,y,paint);
        // A thick, straight rectangular crossguard, with separate bevel and side face.
        shader(gold);c.drawRoundRect(-24,24,24,35,2,2,paint);
        paint.setShader(null);paint.setColor(0xFFFBE1A0);c.drawRoundRect(-22,24.5f,22,27,1,1,paint);
        paint.setColor(0xFF9D6C2B);c.drawRoundRect(-23,33,23,37,1,1,paint);
        shader(pommel);c.drawCircle(0,74,7.5f,paint);paint.setShader(null);
        paint.setColor(0x90FFF1C4);c.drawCircle(-2,72,2,paint);
        if(highlight){float y=-96+phase*126;shineMatrix.setTranslate(0,y);shine.setLocalMatrix(shineMatrix);
            shader(shine);c.save();c.clipPath(blade);c.drawRect(-15,y-12,15,y+12,paint);c.restore();paint.setShader(null);}
        c.restore();
    }
    private void star(Canvas c,float x,float y,float r,int color){
        paint.setColor(color);spark.reset();spark.moveTo(x,y-r*1.4f);
        spark.quadTo(x+r*.25f,y-r*.25f,x+r,y);spark.quadTo(x+r*.25f,y+r*.25f,x,y+r*1.4f);
        spark.quadTo(x-r*.25f,y+r*.25f,x-r,y);spark.quadTo(x-r*.25f,y-r*.25f,x,y-r*1.4f);c.drawPath(spark,paint);
    }
}
