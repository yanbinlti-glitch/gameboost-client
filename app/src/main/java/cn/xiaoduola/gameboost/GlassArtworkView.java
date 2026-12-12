package cn.xiaoduola.gameboost;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.View;

/** Lightweight native decorative artwork; no network images or background animation. */
final class GlassArtworkView extends View {
    private final String kind;
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect=new RectF();
    private final Path lid=new Path(),left=new Path(),right=new Path(),handle=new Path(),latch=new Path(),bag=new Path();
    private final Shader aura=new RadialGradient(120,122,113,
            new int[]{ThemePalette.tonal(ThemePalette.C_353FBEBA),ThemePalette.tonal(ThemePalette.C_163B929E),ThemePalette.TRANSPARENT},new float[]{0,.5f,1},Shader.TileMode.CLAMP);
    private final Shader topGlass=new LinearGradient(55,60,208,123,
            new int[]{ThemePalette.tonal(ThemePalette.C_9FBFE9F0),ThemePalette.tonal(ThemePalette.C_3A64C4C8),ThemePalette.tonal(ThemePalette.C_9AF5E5A7)},new float[]{0,.64f,1},Shader.TileMode.CLAMP);
    private final Shader leftGlass=new LinearGradient(53,133,132,205,
            new int[]{ThemePalette.tonal(ThemePalette.C_7255CAC7),ThemePalette.tonal(ThemePalette.C_5060CFD1),ThemePalette.tonal(ThemePalette.C_283A849B)},null,Shader.TileMode.CLAMP);
    private final Shader rightGlass=new LinearGradient(202,130,127,200,
            new int[]{ThemePalette.tonal(ThemePalette.C_9276DAC8),ThemePalette.tonal(ThemePalette.C_4569CBD1),ThemePalette.tonal(ThemePalette.C_3D296681)},null,Shader.TileMode.CLAMP);
    private final Shader glassEdge=new LinearGradient(50,60,208,194,
            new int[]{ThemePalette.tonal(ThemePalette.C_C7CDF6F6),ThemePalette.tonal(ThemePalette.C_8574DDDE),ThemePalette.tonal(ThemePalette.C_F0F2DE9C),ThemePalette.tonal(ThemePalette.C_A358CFC9)},
            new float[]{0,.4f,.62f,1},Shader.TileMode.CLAMP);
    private final Shader bagFill=new LinearGradient(22,23,65,66,
            new int[]{ThemePalette.tonal(ThemePalette.C_FF80FFDF),ThemePalette.tonal(ThemePalette.C_FF28D6B7)},null,Shader.TileMode.CLAMP);
    private final Shader bagGlow=new RadialGradient(42,44,37,
            new int[]{ThemePalette.tonal(ThemePalette.C_9943F4CB),ThemePalette.TRANSPARENT},null,Shader.TileMode.CLAMP);
    private final Shader phoneRim=new LinearGradient(26,9,97,163,
            new int[]{ThemePalette.tonal(ThemePalette.C_FF8AA3BC),ThemePalette.tonal(ThemePalette.C_FF263A57),ThemePalette.tonal(ThemePalette.C_FF8D9FB9),ThemePalette.tonal(ThemePalette.C_FF2B465F)},
            new float[]{0,.45f,.78f,1},Shader.TileMode.CLAMP);
    private final Shader phoneGlass=new LinearGradient(36,34,84,155,
            new int[]{ThemePalette.tonal(ThemePalette.C_FF1D3446),ThemePalette.tonal(ThemePalette.C_FF16423F),ThemePalette.tonal(ThemePalette.C_FF1E3441)},null,Shader.TileMode.CLAMP);
    private final Shader phoneGlow=new RadialGradient(60,91,26,
            new int[]{ThemePalette.tonal(ThemePalette.C_764EF4CE),ThemePalette.tonal(ThemePalette.C_004EF4CE)},null,Shader.TileMode.CLAMP);

    GlassArtworkView(Context context,String kind) {
        super(context);this.kind=kind;
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        paint.setStrokeJoin(Paint.Join.ROUND);paint.setStrokeCap(Paint.Cap.ROUND);
        polygon(lid,47,98,128,58,207,96,126,139);
        polygon(left,47,110,126,151,126,213,47,174);
        polygon(right,126,151,207,109,207,174,126,213);
        // The top handle is hollow glass, not a solid opaque rectangular block.
        handle.moveTo(104,91);handle.lineTo(104,57);handle.quadTo(104,48,112,51);
        handle.lineTo(160,74);handle.quadTo(167,77,167,85);handle.lineTo(167,109);
        handle.lineTo(154,103);handle.lineTo(154,84);handle.lineTo(117,66);handle.lineTo(117,98);handle.close();
        latch.moveTo(94,128);latch.quadTo(90,125,90,132);latch.lineTo(90,158);
        latch.quadTo(90,164,95,167);latch.lineTo(110,174);latch.quadTo(117,177,117,170);
        latch.lineTo(117,146);latch.quadTo(117,140,111,137);latch.close();
        bag.moveTo(26,29);bag.lineTo(58,29);bag.quadTo(62,29,63,34);
        bag.lineTo(68,62);bag.quadTo(69,67,63,67);bag.lineTo(20,67);
        bag.quadTo(15,67,16,62);bag.lineTo(21,34);bag.quadTo(21,29,26,29);bag.close();
    }

    private static void polygon(Path path,float... points) {
        path.moveTo(points[0],points[1]);
        for(int i=2;i<points.length;i+=2)path.lineTo(points[i],points[i+1]);path.close();
    }
    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int save=canvas.save();
        if("phone".equals(kind)) {
            fit(canvas,120,180);drawPhone(canvas);
        } else if("bag".equals(kind)) {
            fit(canvas,84,84);drawBag(canvas);
        } else {
            fit(canvas,240,240);drawToolbox(canvas);
        }
        canvas.restoreToCount(save);
    }
    private void fit(Canvas canvas,float width,float height) {
        float scale=Math.min(getWidth()/width,getHeight()/height);
        canvas.translate((getWidth()-width*scale)/2f,(getHeight()-height*scale)/2f);canvas.scale(scale,scale);
    }
    private void fill(Canvas canvas,Path path,Shader shader) {
        paint.setStyle(Paint.Style.FILL);paint.setShader(shader);paint.setAlpha(255);canvas.drawPath(path,paint);paint.setShader(null);
    }
    private void edge(Canvas canvas,Path path,float width,int alpha) {
        paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(width);paint.setShader(glassEdge);paint.setAlpha(alpha);
        canvas.drawPath(path,paint);paint.setShader(null);paint.setAlpha(255);
    }
    private void drawToolbox(Canvas canvas) {
        paint.setStyle(Paint.Style.FILL);paint.setShader(aura);canvas.drawCircle(120,122,113,paint);paint.setShader(null);
        edge(canvas,left,9,15);edge(canvas,right,9,15);edge(canvas,lid,9,15);
        fill(canvas,left,leftGlass);fill(canvas,right,rightGlass);fill(canvas,lid,topGlass);
        edge(canvas,left,1.2f,200);edge(canvas,right,1.2f,200);edge(canvas,lid,1.4f,240);
        // A thin separated lid gives the translucent box its depth.
        paint.setShader(glassEdge);paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(1.8f);
        canvas.drawLine(47,105,126,146,paint);canvas.drawLine(126,146,207,104,paint);
        paint.setShader(null);
        fill(canvas,handle,topGlass);edge(canvas,handle,1.4f,220);
        fill(canvas,latch,topGlass);edge(canvas,latch,1.2f,235);
        paint.setStyle(Paint.Style.STROKE);paint.setColor(ThemePalette.tonal(ThemePalette.C_4FFFFFFF));paint.setStrokeWidth(.8f);
        canvas.drawLine(55,116,55,171,paint);canvas.drawLine(134,154,134,204,paint);canvas.drawLine(198,119,198,170,paint);
        // Highlight points are restrained so the artwork remains a glass object.
        paint.setStyle(Paint.Style.FILL);paint.setColor(ThemePalette.tonal(ThemePalette.C_B4DDFFF7));
        canvas.drawCircle(51,100,1.4f,paint);canvas.drawCircle(128,210,1.1f,paint);
    }
    private void drawBag(Canvas canvas) {
        paint.setStyle(Paint.Style.FILL);paint.setShader(bagGlow);canvas.drawCircle(42,44,37,paint);paint.setShader(null);
        rect.set(3,3,81,81);paint.setShader(leftGlass);canvas.drawRoundRect(rect,19,19,paint);paint.setShader(null);
        paint.setStyle(Paint.Style.STROKE);paint.setColor(ThemePalette.tonal(ThemePalette.C_347EA5B9));paint.setStrokeWidth(.8f);canvas.drawRoundRect(rect,19,19,paint);
        fill(canvas,bag,bagFill);
        paint.setStyle(Paint.Style.STROKE);paint.setColor(ThemePalette.tonal(ThemePalette.C_AAABFFE9));paint.setStrokeWidth(2.5f);
        rect.set(32,19,51,40);canvas.drawArc(rect,180,180,false,paint);
        paint.setColor(ThemePalette.tonal(ThemePalette.C_C657BDAC));rect.set(32,32,51,47);canvas.drawArc(rect,0,180,false,paint);
    }
    private void drawPhone(Canvas canvas) {
        canvas.translate(-21,0);canvas.scale(1.35f,1);
        rect.set(25,10,95,170);paint.setStyle(Paint.Style.FILL);paint.setShader(phoneRim);canvas.drawRoundRect(rect,12,12,paint);
        paint.setShader(null);rect.set(28,13,92,167);paint.setColor(ThemePalette.tonal(ThemePalette.C_FF142237));canvas.drawRoundRect(rect,10,10,paint);
        rect.set(33,29,87,151);paint.setShader(phoneGlass);canvas.drawRoundRect(rect,3,3,paint);paint.setShader(null);
        paint.setStyle(Paint.Style.STROKE);paint.setColor(ThemePalette.tonal(ThemePalette.C_698BA3B9));paint.setStrokeWidth(1);rect.set(28,13,92,167);canvas.drawRoundRect(rect,10,10,paint);
        paint.setColor(ThemePalette.tonal(ThemePalette.C_FF8099B3));paint.setStrokeWidth(2);canvas.drawLine(52,21,68,21,paint);canvas.drawLine(51,160,69,160,paint);
        paint.setStyle(Paint.Style.FILL);paint.setShader(phoneGlow);canvas.drawCircle(60,91,26,paint);paint.setShader(null);
        paint.setColor(ThemePalette.tonal(ThemePalette.C_FF4BE9BF));canvas.drawCircle(60,91,8,paint);
        paint.setColor(ThemePalette.tonal(ThemePalette.C_3FB4FFDF));canvas.drawCircle(57.5f,88.5f,3,paint);
    }
}
