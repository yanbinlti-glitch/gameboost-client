package cn.xiaoduola.gameboost;

import android.content.Context;
import android.graphics.*;
import android.view.View;

/** Composer controls and support tools use the same themed outline weight. */
@android.annotation.SuppressLint("ViewConstructor") // Programmatic glyph requires its icon kind.
final class SupportComposerIcon extends View {
    static final int EMOJI=0,MORE=1,PHOTO=2,CAMERA=3,FILE=4,DIAGNOSTIC=5;
    private final int kind;private boolean keyboard;private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);private final RectF box=new RectF();private final Path path=new Path();
    SupportComposerIcon(Context c,int kind){super(c);this.kind=kind;setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);}
    void keyboard(boolean value){keyboard=value;invalidate();}
    @Override protected void onDraw(Canvas c){super.onDraw(c);c.save();float side=Math.min(getWidth(),getHeight())*(kind<=MORE?.60f:.88f);c.translate((getWidth()-side)/2,(getHeight()-side)/2);c.scale(side/24,side/24);paint.setColor(ThemePalette.current().text);paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(1.65f);paint.setStrokeCap(Paint.Cap.ROUND);paint.setStrokeJoin(Paint.Join.ROUND);path.reset();
        if(kind==EMOJI&&!keyboard){c.drawCircle(12,12,10,paint);c.drawLine(8.5f,7.5f,8.5f,10,paint);c.drawLine(15.5f,7.5f,15.5f,10,paint);box.set(6.5f,8,17.5f,17.5f);c.drawArc(box,15,150,false,paint);}
        else if(kind==EMOJI){box.set(2,5,22,19);c.drawRoundRect(box,2,2,paint);for(int row=0;row<2;row++)for(int col=0;col<5;col++)c.drawPoint(5+col*3.5f,8+row*3.5f,paint);c.drawLine(7,15.5f,17,15.5f,paint);}
        else if(kind==MORE){c.drawCircle(12,12,10,paint);c.drawLine(7,12,17,12,paint);c.drawLine(12,7,12,17,paint);}
        else if(kind==PHOTO){box.set(2,4,22,20);c.drawRoundRect(box,2,2,paint);c.drawCircle(7,9,1.5f,paint);path.moveTo(3,18);path.lineTo(9,12);path.lineTo(13,16);path.lineTo(17,11);path.lineTo(22,17);c.drawPath(path,paint);}
        else if(kind==CAMERA){path.moveTo(3,7);path.lineTo(7,7);path.lineTo(9,4);path.lineTo(15,4);path.lineTo(17,7);path.lineTo(21,7);path.quadTo(22,7,22,9);path.lineTo(22,19);path.lineTo(2,19);path.lineTo(2,9);path.quadTo(2,7,3,7);c.drawPath(path,paint);c.drawCircle(12,12.5f,4,paint);}
        else if(kind==FILE){path.moveTo(2,19);path.lineTo(2,5);path.lineTo(9,5);path.lineTo(12,8);path.lineTo(22,8);path.lineTo(22,19);path.close();c.drawPath(path,paint);}
        else {box.set(4,2,20,22);c.drawRoundRect(box,2,2,paint);path.moveTo(7,14);path.lineTo(10,10);path.lineTo(13,13);path.lineTo(17,8);c.drawPath(path,paint);c.drawLine(8,18,16,18,paint);}
        c.restore();
    }
}
