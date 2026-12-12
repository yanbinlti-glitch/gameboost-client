package cn.xiaoduola.gameboost;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.view.View;

/** Hardware-drawn brand reveal; only the small blurred logo is rasterized once. */
final class LaunchSplashView extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);
    private final Typeface titleFont=Typeface.create("sans-serif-medium",Typeface.NORMAL);
    private final Typeface bodyFont=Typeface.create("sans-serif",Typeface.NORMAL);
    private final RectF logoBounds=new RectF(-96,-96,96,96);
    private Bitmap logoBitmap;
    private final Path[] bell=BrandBellView.outline();
    private final Shader bellGradient=new LinearGradient(24,20,82,84,
            new int[]{0xFF5365F6,0xFF237FF4,0xFF36C6EC},new float[]{0,.5f,1},Shader.TileMode.CLAMP);
    private final float density;
    private final float[][] particles = {
            {-94,-42,1.8f}, {-67,-85,1.2f}, {18,-102,1.6f}, {89,-57,2.1f},
            {100,25,1.3f}, {62,87,1.7f}, {-26,100,1.1f}, {-98,49,1.5f}
    };
    private final Shader lightHalo = new RadialGradient(0,0,1,
            new int[]{0x242B7BFF,0x1036C6EC,0x0036C6EC},new float[]{0,.55f,1},Shader.TileMode.CLAMP);
    private final Shader darkHalo = new RadialGradient(0,0,1,
            new int[]{0x243B8BFF,0x0C36C6EC,0x0036C6EC},new float[]{0,.55f,1},Shader.TileMode.CLAMP);
    private final Shader darkBase = new LinearGradient(-64,-64,64,64,
            0xFF171E29,0xFF222E40,Shader.TileMode.CLAMP);
    private Runnable firstDraw;
    private ValueAnimator animator;
    private float progress,sceneAlpha;
    private boolean motionBegun;

    LaunchSplashView(Context context) {
        super(context);
        density=getResources().getDisplayMetrics().density;
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    void afterFirstDraw(Runnable action) { firstDraw=action; }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if(logoBitmap==null&&getWidth()>0&&getHeight()>0)prepareLogo();
    }

    /** Start only after both the first app frame and the system splash handoff. */
    void beginMotion(){
        if(motionBegun||!isAttachedToWindow())return;
        motionBegun=true;
        if(!UiMotion.enabled()){progress=1f;invalidate();return;}
        progress=0f;
        animator=ValueAnimator.ofFloat(0f,1f);
        animator.setDuration(1250);
        animator.setInterpolator(new android.view.animation.LinearInterpolator());
        animator.addUpdateListener(value->{progress=(float)value.getAnimatedValue();invalidate();});
        animator.start();
    }

    void stopMotion(){if(animator!=null){animator.removeAllUpdateListeners();animator.cancel();animator=null;}}

    @Override protected void onSizeChanged(int w,int h,int oldw,int oldh){
        super.onSizeChanged(w,h,oldw,oldh);if(w>0&&h>0)prepareLogo();
    }

    private float sceneUnit(){float fontScale=getResources().getConfiguration().fontScale;return Math.min(density,Math.min(getWidth()/Math.max(280,180*fontScale),getHeight()/(250+140*fontScale)));}

    private void prepareLogo(){
        int pixels=Math.max(1,(int)Math.ceil(192*sceneUnit()));
        Bitmap next=Bitmap.createBitmap(pixels,pixels,Bitmap.Config.ARGB_8888);
        Canvas artwork=new Canvas(next);artwork.scale(pixels/192f,pixels/192f);artwork.translate(96,96);
        ThemePalette palette=ThemePalette.current();paint.setColor(0xFFFFFFFF);paint.setAlpha(255);
        paint.setShader(palette.dark?darkBase:null);
        paint.setShadowLayer(17,0,8,palette.dark?0x252B5B97:0x283B74BC);
        artwork.drawRoundRect(-64,-64,64,64,32,32,paint);paint.clearShadowLayer();paint.setShader(null);
        // Do not recycle a bitmap that may still be referenced by the RenderThread.
        logoBitmap=next;
    }

    private void drawLogo(Canvas canvas,ThemePalette palette){
        paint.setColor(0xFFFFFFFF);paint.setAlpha(Math.round(255*sceneAlpha));
        paint.setShader(palette.dark?darkBase:null);
        canvas.drawRoundRect(-64,-64,64,64,32,32,paint);
        paint.setShader(null);
        int glyph=canvas.save();canvas.translate(-64,-64);canvas.scale(128f/108,128f/108);
        canvas.translate(9.72f,9.72f);canvas.scale(.82f,.82f);paint.setShader(bellGradient);
        for(Path path:bell)canvas.drawPath(path,paint);
        paint.setShader(null);canvas.restoreToCount(glyph);
    }

    @Override protected void onDetachedFromWindow() {
        stopMotion();logoBitmap=null;
        firstDraw=null;
        super.onDetachedFromWindow();
    }

    @Override protected void onDraw(Canvas canvas) {
        ThemePalette palette=ThemePalette.current();
        // Respect the view's translated bounds when shadow parents do not clip children.
        paint.setShader(null);paint.setColor(palette.bg);
        canvas.drawRect(0,0,getWidth(),getHeight(),paint);
        paint.setAlpha(255);
        // Match the system's plain starting window until the handoff. Never draw
        // a full-size logo first and then reset it when the app animation begins.
        float reveal=Math.min(1,progress*1250/220f);
        sceneAlpha=!motionBegun?0:1-(float)Math.pow(1-reveal,3);
        if(sceneAlpha==0){notifyFirstDraw();return;}
        paint.setAlpha(Math.round(255*sceneAlpha));
        float w=getWidth(),h=getHeight();
        // Keep the whole composition inside short landscape and narrow windows.
        float fontScale=getResources().getConfiguration().fontScale;
        float unit=sceneUnit();
        float cx=w/2f,cy=h*.39f;
        int scene=canvas.save();
        canvas.translate(cx,cy);
        canvas.scale(unit,unit);
        int glow=canvas.save();
        canvas.scale(155,155);
        paint.setShader(palette.dark?darkHalo:lightHalo);
        canvas.drawCircle(0,0,1,paint);
        paint.setShader(null);
        canvas.restoreToCount(glow);
        for(int i=0;i<particles.length;i++){
            float[] point=particles[i];
            float drift=(float)Math.sin(progress*Math.PI+i*.8)*2.4f;
            paint.setColor(i%2==0?0xFF4A99FA:0xFF45BFD5);
            paint.setAlpha(Math.round((palette.dark?85:80)*sceneAlpha));
            canvas.drawCircle(point[0]+drift*.5f,point[1]-drift,point[2],paint);
        }
        paint.setAlpha(Math.round(255*sceneAlpha));
        // Keep the reveal at its final size, then retain the existing shallow breath.
        float scale=progress<.5f?1f:1f+.006f*(float)Math.sin((progress-.5f)*2*Math.PI);
        int logo=canvas.save();
        canvas.scale(scale,scale);
        paint.setColor(0xFFFFFFFF);
        paint.setAlpha(Math.round(255*sceneAlpha));
        if(logoBitmap!=null)canvas.drawBitmap(logoBitmap,null,logoBounds,paint);
        // Keep the face and bell as GPU vector paths, sharp at every density and scale.
        drawLogo(canvas,palette);
        canvas.restoreToCount(logo);
        float titleY=104+26*(fontScale-1);
        text(canvas,"小哆啦",0,titleY,24,palette.text,true);
        text(canvas,"游戏加速",0,titleY+29*fontScale,14,palette.muted,false);
        canvas.restoreToCount(scene);
        int footer=canvas.save();
        canvas.translate(cx,h*.9f);
        canvas.scale(unit,unit);
        text(canvas,"小哆啦 · GameBoost",0,0,11,ThemePalette.alpha(palette.muted,.65f),false);
        canvas.restoreToCount(footer);
        notifyFirstDraw();
    }

    private void notifyFirstDraw(){if(firstDraw!=null){Runnable action=firstDraw;firstDraw=null;post(action);}}

    private void text(Canvas canvas,String value,float x,float y,float size,int color,boolean bold){
        paint.setColor(color);
        paint.setAlpha(Math.round(android.graphics.Color.alpha(color)*sceneAlpha));
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setTypeface(bold?titleFont:bodyFont);
        paint.setTextSize(size*getResources().getConfiguration().fontScale);
        canvas.drawText(value,x,y,paint);
    }
}
