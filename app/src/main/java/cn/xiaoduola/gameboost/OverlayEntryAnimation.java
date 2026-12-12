package cn.xiaoduola.gameboost;

import android.animation.*;
import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.graphics.*;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.os.Bundle;
import android.view.*;
import android.view.animation.LinearInterpolator;

/** A short touch-through brand entrance; never owns or delays the game launch. */
final class OverlayEntryAnimation implements AutoCloseable {
    static final long DURATION_MS=3000;
    static final float FLIGHT_START=.8f;
    private static final int RING_CYCLES=3;
    static final long LAUNCH_SETTLE_MS=400;
    private final WindowManager windows;
    private final EntryView view;
    private final WindowManager.LayoutParams params;
    private final Runnable completed;
    private final Application application;
    private ValueAnimator animator;
    private boolean attached,closed,observing,begun,completedNormally;
    private final Application.ActivityLifecycleCallbacks activities=new Application.ActivityLifecycleCallbacks(){
        @Override public void onActivityResumed(Activity activity){if(attached&&!closed)finish(false);}
        @Override public void onActivityCreated(Activity a,Bundle s){}@Override public void onActivityStarted(Activity a){}@Override public void onActivityPaused(Activity a){}@Override public void onActivityStopped(Activity a){}@Override public void onActivitySaveInstanceState(Activity a,Bundle s){}@Override public void onActivityDestroyed(Activity a){}
    };

    @android.annotation.SuppressLint("RtlHardcoded") // The destination is an existing physical overlay coordinate.
    OverlayEntryAnimation(Context context,Rect safe,float destinationX,float destinationY,Runnable completed){
        this.completed=completed;windows=context.getSystemService(WindowManager.class);application=context.getApplicationContext() instanceof Application app?app:null;
        view=new EntryView(context,safe,destinationX,destinationY);view.setTag("overlay_entry_animation");
        params=new WindowManager.LayoutParams(-1,-1,WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE|WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                |WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL|WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,PixelFormat.TRANSLUCENT);
        params.gravity=Gravity.TOP|Gravity.LEFT;params.setTitle("小哆啦 · 护航入场");params.alpha=.75f;
        if(Build.VERSION.SDK_INT>=30)params.setFitInsetsTypes(0);
        // Android 12+ limits obscuring opacity even for non-touchable overlay windows.
        if(Build.VERSION.SDK_INT>=31)try{android.hardware.input.InputManager input=context.getSystemService(android.hardware.input.InputManager.class);if(input!=null)params.alpha=Math.min(params.alpha,Math.max(0,input.getMaximumObscuringOpacityForTouch())*.95f);}catch(RuntimeException unavailable){params.alpha=0;}
    }
    boolean start(){
        if(closed||!UiMotion.enabled()||params.alpha<=0)return false;
        try{view.setVisibility(View.INVISIBLE);windows.addView(view,params);attached=true;
            if(application!=null){application.registerActivityLifecycleCallbacks(activities);observing=true;}
            animator=ValueAnimator.ofFloat(0,1);animator.setStartDelay(LAUNCH_SETTLE_MS);animator.setDuration(DURATION_MS);animator.setInterpolator(new LinearInterpolator());
            animator.addUpdateListener(value->{if(!UiMotion.enabled()){finish(false);return;}view.progress((float)value.getAnimatedValue());});
            animator.addListener(new AnimatorListenerAdapter(){@Override public void onAnimationStart(Animator animation){if(!closed){begun=true;view.setVisibility(View.VISIBLE);}}@Override public void onAnimationEnd(Animator animation){if(!closed)finish(true);}});animator.start();return true;
        }catch(RuntimeException unavailable){close();return false;}
    }
    private void finish(boolean success){if(closed)return;completedNormally=success;close();completed.run();}
    boolean begun(){return begun;}
    boolean completedNormally(){return completedNormally;}
    @Override public void close(){if(closed)return;closed=true;if(animator!=null){animator.cancel();animator=null;}if(observing){application.unregisterActivityLifecycleCallbacks(activities);observing=false;}if(attached){try{windows.removeViewImmediate(view);}catch(RuntimeException ignored){}attached=false;}}

    @android.annotation.SuppressLint("ViewConstructor") // Programmatic overlay; safe bounds and target are mandatory.
    static final class EntryView extends View {
        private final Rect safe;
        private final float targetX,targetY,density;
        private final Drawable logo;
        private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path logoClip=new Path();
        private final RadialGradient halo;
        private final LinearGradient blue;
        private float progress;
        EntryView(Context context,Rect safe,float targetX,float targetY){
            super(context);this.safe=new Rect(safe);this.targetX=targetX;this.targetY=targetY;density=getResources().getDisplayMetrics().density;
            logo=GlassStyle.brandIcon(context);
            halo=new RadialGradient(0,0,dp(112),new int[]{0x7049A6FF,0x3634D8DE,0x0034D8DE},new float[]{0,.55f,1},Shader.TileMode.CLAMP);
            blue=new LinearGradient(-dp(70),0,dp(70),0,0xFF3A7FFF,0xFF3CDACD,Shader.TileMode.CLAMP);
            paint.setTypeface(Typeface.create("sans-serif",Typeface.BOLD));
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);setFocusable(false);setClickable(false);
        }
        private float dp(float value){return value*density;}
        void progress(float value){progress=Math.max(0,Math.min(1,value));invalidate();}
        private static float ease(float value){float t=Math.max(0,Math.min(1,value));return 1-(1-t)*(1-t)*(1-t);}
        static float ringExpansion(float progress){float phase=Math.max(0,Math.min(1,progress/FLIGHT_START));return .5f+.5f*(float)Math.cos(Math.PI*2*RING_CYCLES*phase);}
        @Override protected void onDraw(Canvas canvas){
            super.onDraw(canvas);float p=progress,elapsed=p*DURATION_MS,flight=Math.max(0,Math.min(1,(p-FLIGHT_START)/(1-FLIGHT_START))),t=ease(flight),inverse=1-t;
            // Use this overlay's measured dimensions, not display bounds captured before rotation.
            float sourceX=getWidth()>0?getWidth()/2f:safe.exactCenterX(),sourceY=getHeight()>0?getHeight()/2f:safe.exactCenterY();
            float x=inverse*inverse*inverse*sourceX+3*inverse*inverse*t*(sourceX+(targetX-sourceX)*.18f)+3*inverse*t*t*targetX+t*t*t*targetX;
            float y=inverse*inverse*inverse*sourceY+3*inverse*inverse*t*(sourceY-dp(125))+3*inverse*t*t*(targetY+dp(82))+t*t*t*targetY;
            float entrance=ease(elapsed/180),size=dp(96)*(1-t)+dp(42)*t,energy=ringExpansion(p);
            canvas.save();canvas.translate(x,y);
            paint.setStyle(Paint.Style.FILL);paint.setShader(halo);paint.setAlpha(Math.round((170+85*energy)*entrance*(1-t)));canvas.drawCircle(0,0,dp(112),paint);paint.setShader(null);
            paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(dp(2));paint.setShader(blue);paint.setAlpha(Math.round((160+65*energy)*entrance*(1-t)));float radius=dp(58+26*energy);canvas.drawCircle(0,0,radius,paint);paint.setShader(null);
            for(int i=0;i<14;i++){double angle=i*2.399963+Math.sin(p*3)*.15;float distance=dp(62+(i%4)*9+18*energy);paint.setStyle(Paint.Style.FILL);paint.setColor(i%2==0?0xFF449BFF:0xFF39D6E3);paint.setAlpha(Math.round((100+100*energy)*entrance*(1-t)));canvas.drawCircle((float)Math.cos(angle)*distance,(float)Math.sin(angle)*distance,dp(i%3==0?2:1.2f),paint);}
            paint.setColor(ThemePalette.current().dark?ThemePalette.current().surface:0xFFFFFFFF);paint.setAlpha(Math.round(255*entrance));paint.setStyle(Paint.Style.FILL);paint.setShadowLayer(dp(12)*(1-t),0,dp(5),(ThemePalette.current().dark?0x252B5B97:0x55438DF2));canvas.drawCircle(0,0,size/2,paint);paint.clearShadowLayer();
            canvas.save();float rotation=p<FLIGHT_START?(float)Math.sin(p/FLIGHT_START*Math.PI*2*RING_CYCLES)*4*entrance:0;canvas.rotate(rotation);logoClip.reset();logoClip.addCircle(0,0,size/2,Path.Direction.CW);canvas.clipPath(logoClip);logo.setAlpha(Math.round(255*entrance));logo.setBounds(Math.round(-size/2),Math.round(-size/2),Math.round(size/2),Math.round(size/2));logo.draw(canvas);canvas.restore();
            float captionAlpha=entrance*Math.max(0,1-flight*4);if(captionAlpha>0){float labelY=dp(69);paint.setColor(ThemePalette.current().dark?ThemePalette.current().surfaceRaised:0xFFF4FAFF);paint.setAlpha(Math.round(235*captionAlpha));canvas.drawRoundRect(-dp(49),labelY-dp(14),dp(49),labelY+dp(14),dp(14),dp(14),paint);paint.setColor(ThemePalette.current().dark?ThemePalette.current().accent:0xFF2676DB);paint.setAlpha(Math.round(255*captionAlpha));paint.setTextSize(dp(12));paint.setTextAlign(Paint.Align.CENTER);canvas.drawText("护航就绪",0,labelY-(paint.ascent()+paint.descent())/2,paint);}
            canvas.restore();
        }
    }
}
