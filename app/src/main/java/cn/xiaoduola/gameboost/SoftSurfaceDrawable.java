package cn.xiaoduola.gameboost;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.GradientDrawable;

/** Elevation on hardware; a material-owned shadow for software Canvas rendering. */
class SoftSurfaceDrawable extends GradientDrawable {
    private final Paint shadow=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF face=new RectF();
    private final float density,radius;
    final boolean whiteCard;
    final boolean darkCard;
    private final int shadowFill;
    private float elevation=6;
    private int ambient=0x2E4A6FA5,spot=0x423B5998;
    boolean explicitlyStyled;
    private int edgeColor,edgeWidth;
    @Override public void setStroke(int width,int color){edgeWidth=width;edgeColor=color;super.setStroke(width,color);}
    int edgeColor(){return edgeColor;}
    int edgeWidth(){return edgeWidth;}

    SoftSurfaceDrawable(Context c,float radius,int[] colors,boolean whiteCard){
        super(Orientation.LEFT_RIGHT,colors);
        density=c.getResources().getDisplayMetrics().density;this.radius=radius*density;
        this.whiteCard=whiteCard;darkCard=ThemePalette.current().dark;shadowFill=darkCard?colors[0]:0xFFFFFFFF;
        if(darkCard){elevation=3;ambient=0x122B5B97;spot=0x242B5B97;}setCornerRadius(this.radius);
    }
    void shadow(float dp,int ambient,int spot){
        elevation=dp;this.ambient=ambient;this.spot=spot;explicitlyStyled=true;invalidateSelf();
    }
    @Override public void draw(Canvas c){
        if(!c.isHardwareAccelerated()&&elevation>0){
            face.set(getBounds());shadow.setColor(shadowFill);
            shadow.setShadowLayer(elevation*density*.85f,0,elevation*density*.18f,ambient);
            c.drawRoundRect(face,radius,radius,shadow);
            shadow.setShadowLayer(elevation*density*1.05f,0,elevation*density*.45f,spot);
            c.drawRoundRect(face,radius,radius,shadow);shadow.clearShadowLayer();
        }
        super.draw(c);
    }
}
