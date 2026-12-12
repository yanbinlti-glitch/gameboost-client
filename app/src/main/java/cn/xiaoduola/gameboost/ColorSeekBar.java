package cn.xiaoduola.gameboost;

import android.content.Context;
import android.graphics.*;
import android.widget.SeekBar;

/** Native SeekBar input and accessibility, with the reference's thin gradient and round thumb. */
@android.annotation.SuppressLint("ViewConstructor") // Native editor supplies the tick style.
final class ColorSeekBar extends SeekBar {
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
    private int[] colors={0xFFCFD6E1,0xFFCFD6E1};
    private int knob=0xFF2B7BFF;
    private final boolean ticks;
    private Shader gradient;
    private void updateGradient(){gradient=new LinearGradient(getPaddingLeft(),0,Math.max(getPaddingLeft()+1,getWidth()-getPaddingRight()),0,colors,null,Shader.TileMode.CLAMP);}
    @Override protected void onSizeChanged(int w,int h,int ow,int oh){super.onSizeChanged(w,h,ow,oh);updateGradient();}
    ColorSeekBar(Context c,boolean ticks){super(c);this.ticks=ticks;int pad=SoftUi.dp(c,14);setPadding(pad,0,pad,0);setThumb(null);setProgressDrawable(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));setBackground(null);}
    void colors(int[] value,int color){colors=value;knob=color;updateGradient();invalidate();}
    @Override protected synchronized void onDraw(Canvas canvas){
        float d=getResources().getDisplayMetrics().density,left=getPaddingLeft(),right=getWidth()-getPaddingRight(),y=getHeight()/2f,r=ticks?8*d:7*d;
        if(ticks){
            float x=left+(right-left)*getProgress()/Math.max(1,getMax()),gap=7*d;
            paint.setShader(null);paint.setAlpha(255);paint.setColor(ThemePalette.mix(ThemePalette.current().inset,ThemePalette.current().muted,.55f));if(x-gap>left)canvas.drawRoundRect(left,y-r,x-gap,y+r,r,r,paint);paint.setColor(ThemePalette.current().inset);if(x+gap<right)canvas.drawRoundRect(x+gap,y-r,right,y+r,r,r,paint);
            for(int i=0;i<=getMax();i++){float dot=left+(right-left)*i/Math.max(1,getMax());if(Math.abs(dot-x)<gap)continue;paint.setColor(dot<x?ThemePalette.current().surface:ThemePalette.current().text);canvas.drawCircle(dot,y,1.5f*d,paint);}
            paint.setColor(isEnabled()?ThemePalette.current().muted:ThemePalette.mix(ThemePalette.current().muted,ThemePalette.current().surface,.3f));canvas.drawRoundRect(x-2*d,y-16*d,x+2*d,y+16*d,2*d,2*d,paint);return;
        }
        paint.setShader(gradient);paint.setAlpha(isEnabled()?255:170);canvas.drawRoundRect(left,y-r,right,y+r,r,r,paint);paint.setShader(null);
        float x=left+(right-left)*getProgress()/Math.max(1,getMax());paint.setAlpha(255);paint.setColor(Color.WHITE);paint.setShadowLayer(3*d,0,d,0x33405A7A);canvas.drawCircle(x,y,12*d,paint);paint.clearShadowLayer();paint.setColor(isEnabled()?knob:ThemePalette.current().muted);canvas.drawCircle(x,y,9.5f*d,paint);
    }
}
