package cn.xiaoduola.gameboost;

import android.content.Context;
import android.graphics.*;
import android.view.View;

/** Small static vector artwork; no bitmap downloads or per-frame blur. */
final class PopupArtworkView extends View {
    private final boolean rocket;
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path body=new Path(),left=new Path(),right=new Path(),flame=new Path(),highlight=new Path();
    private final RectF wave=new RectF(29,14,45,36);
    private final Shader color=new LinearGradient(14,6,33,38,new int[]{0xFFF29AC9,0xFFB79BF4,0xFF65AEF5},null,Shader.TileMode.CLAMP);
    private final Shader fire=new LinearGradient(19,33,26,45,0xFFF692BA,0xFFFFD49B,Shader.TileMode.CLAMP);
    public PopupArtworkView(Context context){this(context,true);}
    PopupArtworkView(Context context,boolean rocket){
        super(context);this.rocket=rocket;setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        setTag(rocket?"popup_artwork_rocket":"popup_artwork_megaphone");
        if(rocket){
            body.moveTo(24,4);body.cubicTo(14,11,15,24,18,33);body.lineTo(30,33);body.cubicTo(33,24,34,11,24,4);body.close();
            left.moveTo(18,22);left.lineTo(11,29);left.lineTo(12,35);left.lineTo(20,31);left.close();
            right.moveTo(30,22);right.lineTo(37,29);right.lineTo(36,35);right.lineTo(28,31);right.close();
            flame.moveTo(20,33);flame.quadTo(17,40,23,45);flame.quadTo(29,41,28,33);flame.close();
            highlight.moveTo(22,9);highlight.quadTo(17,16,19,25);
        }else{
            body.moveTo(15,20);body.lineTo(31,11);body.quadTo(33,10,33,13);body.lineTo(33,37);body.quadTo(33,40,31,39);body.lineTo(15,31);body.close();
            left.addRoundRect(5,20,17,32,3,3,Path.Direction.CW);
            right.moveTo(11,31);right.lineTo(15,43);right.lineTo(23,43);right.lineTo(19,32);right.close();
            highlight.moveTo(29,15);highlight.lineTo(29,35);
        }
    }
    @Override protected void onDraw(Canvas canvas){
        super.onDraw(canvas);int saved=canvas.save();float side=Math.min(getWidth(),getHeight());canvas.translate((getWidth()-side)/2,(getHeight()-side)/2);canvas.scale(side/48,side/48);
        paint.setShader(null);paint.setStyle(Paint.Style.FILL);paint.setAlpha(255);
        if(rocket){
            canvas.rotate(32,24,24);paint.setShader(fire);canvas.drawPath(flame,paint);paint.setShader(null);
            paint.setColor(0xFF6DDDC7);canvas.drawPath(left,paint);paint.setColor(0xFF6A9DEA);canvas.drawPath(right,paint);
            paint.setShader(color);canvas.drawPath(body,paint);paint.setShader(null);paint.setColor(0xFFFFFFFF);canvas.drawCircle(24,18,4.5f,paint);paint.setColor(0xFFA39AE8);canvas.drawCircle(24,18,2.8f,paint);
        }else{
            paint.setColor(0xFF67CDBD);canvas.drawPath(left,paint);paint.setColor(0xFF729AE1);canvas.drawPath(right,paint);paint.setShader(color);canvas.drawPath(body,paint);paint.setShader(null);
            paint.setStyle(Paint.Style.STROKE);paint.setStrokeCap(Paint.Cap.ROUND);paint.setStrokeWidth(2.6f);paint.setColor(0xFFF2C36E);canvas.drawArc(wave,-55,110,false,paint);
        }
        paint.setShader(null);paint.setStyle(Paint.Style.STROKE);paint.setStrokeCap(Paint.Cap.ROUND);paint.setStrokeWidth(1.4f);paint.setColor(0x88FFFFFF);canvas.drawPath(highlight,paint);canvas.restoreToCount(saved);
    }
}
