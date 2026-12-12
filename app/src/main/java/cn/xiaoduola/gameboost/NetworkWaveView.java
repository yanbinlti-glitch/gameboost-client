package cn.xiaoduola.gameboost;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.*;
import android.view.View;
import android.view.animation.LinearInterpolator;

/** A smoothed envelope of effective IPv4 throughput. Zero traffic has only a quiet breath. */
final class NetworkWaveView extends View {
    private final float[] history=new float[48];
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path line=new Path(),fill=new Path(),clip=new Path();
    private Shader fillShader;private ValueAnimator animator;
    private boolean active,hostActive;private float phase,level,target;private int head;private long lastFrame;
    NetworkWaveView(Context context){super(context);setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);}
    void setActive(boolean value){if(active==value)return;active=value;if(!value){target=0;java.util.Arrays.fill(history,0);}syncAnimation();invalidate();}
    void setThroughput(long up,long down){long bytes=active?Math.max(0,up)+Math.max(0,down):0;target=(float)Math.min(1,Math.log1p(bytes/4096d)/Math.log1p(2500000d/4096));history[head]=target;head=(head+1)%history.length;invalidate();}
    float intensity(){return target;}
    void setHostActive(boolean value){hostActive=value;syncAnimation();}
    @Override protected void onAttachedToWindow(){super.onAttachedToWindow();syncAnimation();}
    @Override protected void onDetachedFromWindow(){stopAnimation();super.onDetachedFromWindow();}
    @Override protected void onVisibilityChanged(View changed,int visibility){super.onVisibilityChanged(changed,visibility);syncAnimation();}
    @Override protected void onWindowVisibilityChanged(int visibility){super.onWindowVisibilityChanged(visibility);syncAnimation();}
    @Override public void onWindowFocusChanged(boolean focus){super.onWindowFocusChanged(focus);syncAnimation();}
    private void syncAnimation(){if(!hostActive||!isAttachedToWindow()||!isShown()||getWindowVisibility()!=VISIBLE||!hasWindowFocus()||!UiMotion.enabled()){stopAnimation();return;}if(animator!=null)return;animator=ValueAnimator.ofFloat(0,1);animator.setDuration(4800);animator.setRepeatCount(ValueAnimator.INFINITE);animator.setInterpolator(new LinearInterpolator());animator.addUpdateListener(value->{phase=(float)value.getAnimatedValue();invalidate();});animator.start();}
    private void stopAnimation(){if(animator!=null){animator.cancel();animator.removeAllUpdateListeners();animator=null;}phase=0;}
    @Override protected void onSizeChanged(int w,int h,int oldw,int oldh){fillShader=new LinearGradient(0,0,0,Math.max(1,h),new int[]{ThemePalette.alpha(ThemePalette.current().accent,.24f),ThemePalette.alpha(ThemePalette.current().accent,.015f)},null,Shader.TileMode.CLAMP);float r=18*getResources().getDisplayMetrics().density;clip.reset();clip.addRoundRect(new RectF(0,0,w,h),new float[]{0,0,0,0,r,r,r,r},Path.Direction.CW);}
    private float y(int i){float envelope=history[(head+i)%history.length]*.62f+level*.38f;double carrier=.35+.65*Math.pow(Math.sin(i*.21-phase*Math.PI*2),2);return (float)(getHeight()*(.86-(.025+.70*envelope)*carrier));}
    @Override protected void onDraw(Canvas canvas){long now=android.os.SystemClock.elapsedRealtime();float elapsed=lastFrame==0?16:Math.min(100,Math.max(1,now-lastFrame));lastFrame=now;level+=(target-level)*(1-(float)Math.exp(-elapsed/260));float step=getWidth()/(float)(history.length-1),previous=y(0);line.reset();line.moveTo(0,previous);for(int i=1;i<history.length;i++){float next=y(i),x=(i-1)*step;line.cubicTo(x+step*.45f,previous,x+step*.55f,next,x+step,next);previous=next;}fill.set(line);fill.lineTo(getWidth(),getHeight());fill.lineTo(0,getHeight());fill.close();int save=canvas.save();canvas.clipPath(clip);paint.setStyle(Paint.Style.FILL);paint.setShader(fillShader);canvas.drawPath(fill,paint);paint.setShader(null);paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(getResources().getDisplayMetrics().density);paint.setColor(ThemePalette.alpha(ThemePalette.current().accent,active?.75f:.28f));canvas.drawPath(line,paint);canvas.restoreToCount(save);}
}
