package cn.xiaoduola.gameboost;
import android.content.Context;
import android.graphics.*;
import android.graphics.drawable.Drawable;

/** Compact payment radio with no platform-theme color fallback. */
final class SelectionRing extends Drawable {
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);private final int size;private final boolean selected;
    SelectionRing(Context c,boolean selected){size=Math.round(22*c.getResources().getDisplayMetrics().density);this.selected=selected;setBounds(0,0,size,size);}
    @Override public int getIntrinsicWidth(){return size;}
    @Override public int getIntrinsicHeight(){return size;}
    @Override public void draw(Canvas canvas){float r=size*.38f;paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(size*.065f);paint.setColor(selected?ThemePalette.current().accent:ThemePalette.current().muted);canvas.drawCircle(size/2f,size/2f,r,paint);if(selected){paint.setStyle(Paint.Style.FILL);canvas.drawCircle(size/2f,size/2f,r*.48f,paint);}}
    @Override public void setAlpha(int alpha){paint.setAlpha(alpha);invalidateSelf();}
    @Override public void setColorFilter(ColorFilter filter){paint.setColorFilter(filter);}
    @Override public int getOpacity(){return PixelFormat.TRANSLUCENT;}
}
