package cn.xiaoduola.gameboost;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;
import android.view.View;

/** Approved bell geometry with the canonical blue gradient in every appearance and tier. */
final class BrandBellView extends View {
    private final Shader fill;
    private final int shadowColor,edgeColor,fillAlpha;
    private final Path[] outline=outline();
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);

    BrandBellView(Context context,boolean gold) {
        this(context,gold?2:0,!gold);
    }

    BrandBellView(Context context,int tier) {
        this(context,tier,false);
    }

    private BrandBellView(Context context,int tier,boolean mint) {
        super(context);
        fill=new LinearGradient(24,20,82,84,
                new int[]{0xFF5365F6,0xFF237FF4,0xFF36C6EC},new float[]{0,.5f,1},Shader.TileMode.CLAMP);
        shadowColor=0;edgeColor=0;fillAlpha=255;
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }
    static Path[] outline() {
        Path dome=new Path(),body=new Path();
        dome.moveTo(25,55);dome.cubicTo(25,43,32,32,41,27);
        dome.cubicTo(40,23,42,20,46,20);dome.cubicTo(50,20,53,23,53,26);
        dome.cubicTo(63,26,73,30,79,37);dome.cubicTo(64,38,42,46,25,55);dome.close();
        body.moveTo(26,59);body.cubicTo(45,47,67,41,82,41);body.cubicTo(89,41,89,47,84,50);
        body.cubicTo(86,65,79,76,65,82);body.lineTo(62,66);body.cubicTo(66,63,65,57,61,55);
        body.cubicTo(55,51,50,54,49,58);body.cubicTo(48,62,51,65,54,66);
        body.lineTo(58,84);body.cubicTo(44,86,32,80,28,70);body.cubicTo(19,70,18,63,26,59);body.close();
        return new Path[]{dome,body};
    }
    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float side=Math.min(getWidth(),getHeight());
        int save=canvas.save();canvas.translate((getWidth()-side)/2f,(getHeight()-side)/2f);
        canvas.scale(side/84f,side/84f);canvas.translate(-12,-10);
        paint.setStyle(Paint.Style.FILL);
        if(shadowColor!=0) {
            int depth=canvas.save();canvas.translate(.8f,1.8f);paint.setShader(null);paint.setColor(shadowColor);
            for (Path path:outline) canvas.drawPath(path,paint);
            canvas.restoreToCount(depth);
        }
        paint.setShader(fill);paint.setAlpha(fillAlpha);
        for (Path path:outline) canvas.drawPath(path,paint);
        if(edgeColor!=0) {
            paint.setShader(null);paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(.55f);
            paint.setColor(edgeColor);
            for (Path path:outline) canvas.drawPath(path,paint);
        }
        paint.setShader(null);canvas.restoreToCount(save);
    }
}
