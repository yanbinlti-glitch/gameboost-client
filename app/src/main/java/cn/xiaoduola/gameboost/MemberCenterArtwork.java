package cn.xiaoduola.gameboost;

import android.content.Context;
import android.graphics.*;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.ArrayList;

/** Native membership artwork; account values are supplied by the growth store. */
final class MemberCenterArtwork {
    static final int CROWN=0,CALENDAR=1,MEDAL=2,GROWTH=3;
    static int levelColor(int level){return switch(level){case 2->0xFF8DD49C;case 3->0xFF7ACDEF;case 4->0xFFFEBC8A;case 5->0xFFED6728;case 6->0xFFEF4D4A;default->0xFFC1C1C1;};}
    @android.annotation.SuppressLint("ViewConstructor") // Each programmatic glyph has a fixed meaning and ink.
    static final class Icon extends View {
        private final int kind,ink;private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);private final Path path=new Path();
        Icon(Context context,int kind,int ink){super(context);this.kind=kind;this.ink=ink;setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);}
        @Override protected void onDraw(Canvas c){super.onDraw(c);float size=Math.min(getWidth(),getHeight());c.save();c.translate((getWidth()-size)/2,(getHeight()-size)/2);c.scale(size/24,size/24);paint.setColor(ink);paint.setStrokeWidth(1.7f);paint.setStrokeJoin(Paint.Join.ROUND);paint.setStrokeCap(Paint.Cap.ROUND);paint.setStyle(Paint.Style.STROKE);path.reset();
            if(kind==CROWN){path.moveTo(3,7);path.lineTo(7.5f,10);path.lineTo(12,3);path.lineTo(16.5f,10);path.lineTo(21,7);path.lineTo(18.5f,19);path.lineTo(5.5f,19);path.close();paint.setStyle(Paint.Style.FILL);c.drawPath(path,paint);paint.setColor(ThemePalette.current().dark?0xFF2B3038:0xFF796044);paint.setStyle(Paint.Style.STROKE);path.reset();path.moveTo(9,13);path.lineTo(11.5f,15.5f);path.lineTo(15.5f,11.5f);c.drawPath(path,paint);}
            else if(kind==CALENDAR){c.drawRoundRect(3,5,21,21,3,3,paint);c.drawLine(7,3,7,7,paint);c.drawLine(17,3,17,7,paint);c.drawLine(3,10,21,10,paint);path.moveTo(8,15);path.lineTo(11,18);path.lineTo(16,13);c.drawPath(path,paint);}
            else if(kind==MEDAL){c.drawCircle(12,9,6,paint);path.moveTo(8,14);path.lineTo(6,22);path.lineTo(12,19);path.lineTo(18,22);path.lineTo(16,14);c.drawPath(path,paint);c.drawPoint(12,9,paint);}
            else{c.drawLine(4,20,4,15,paint);c.drawLine(10,20,10,11,paint);c.drawLine(16,20,16,7,paint);path.moveTo(4,10);path.lineTo(11,5);path.lineTo(20,3);path.moveTo(16,2);path.lineTo(21,3);path.lineTo(20,8);c.drawPath(path,paint);}
            c.restore();
        }
    }
    @android.annotation.SuppressLint("ViewConstructor") // The caller supplies the real level; -1 means unavailable.
    static final class LevelBadge extends View {
        private int level=-2;
        private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path frame=plate(),glyphs=new Path();
        private int fill;
        LevelBadge(Context c,int level){super(c);setLevel(level);}
        void setLevel(int level){
            if(level< -1||level>6)throw new IllegalArgumentException("Growth level must be between 0 and 6");
            if(this.level==level)return;this.level=level;
            setContentDescription(level<0?"本机成长记录暂不可用":level==0?"游客，未登录，等级零级":"成长等级 "+level+" 级");
            // Fixed colors sampled from the supplied references. Never palette-tinted.
            fill=levelColor(level);
            glyphs.reset();line(9,15,9,44,25,44);line(34,15,34,32.5f,45.5f,44,57,32.5f,57,15);
            switch(level){
                case 0->line(71,9,91,9,91,44,71,44,71,9);
                case 1->{line(77,10,82,10,82,44);line(74,44,89,44);}
                case 2->line(71,9,91,9,91,26,71,26,71,44,91,44);
                case 3->{line(71,9,91,9,91,44,71,44);line(71,26,91,26);}
                case 4->{line(71,9,71,26,91,26);line(91,9,91,44);}
                case 5->line(91,9,71,9,71,26,91,26,91,44,71,44);
                case 6->line(91,9,71,9,71,44,91,44,91,26,71,26);
                default->line(71,26,91,26);
            }
            invalidate();
        }
        private static Path plate(){
            Path p=new Path();p.moveTo(3,7);p.lineTo(59,7);p.quadTo(61,7,61,5);p.lineTo(61,3);p.quadTo(61,0,64,0);p.lineTo(97,0);p.quadTo(100,0,100,3);p.lineTo(100,49);p.quadTo(100,52,97,52);p.lineTo(3,52);p.quadTo(0,52,0,49);p.lineTo(0,10);p.quadTo(0,7,3,7);p.close();return p;
        }
        private void line(float... points){glyphs.moveTo(points[0],points[1]);for(int i=2;i<points.length;i+=2)glyphs.lineTo(points[i],points[i+1]);}
        @Override protected void onDraw(Canvas c){
            super.onDraw(c);float scale=Math.min(getWidth()/100f,getHeight()/52f);c.save();c.translate((getWidth()-100*scale)/2,(getHeight()-52*scale)/2);c.scale(scale,scale);
            paint.setStyle(Paint.Style.FILL);paint.setColor(fill);c.drawPath(frame,paint);
            paint.setStyle(Paint.Style.STROKE);paint.setStrokeJoin(Paint.Join.ROUND);paint.setStrokeCap(Paint.Cap.ROUND);paint.setStrokeWidth(6.5f);paint.setColor(Color.WHITE);c.drawPath(glyphs,paint);c.restore();
        }
    }
    @android.annotation.SuppressLint("ViewConstructor") // Programmatic row reserves the badge before measuring a long nickname.
    static final class NameRow extends LinearLayout {
        private final TextView name;private final int reserved;
        NameRow(Context c,TextView name,LevelBadge badge){
            this(c,name,badge,32,20);
        }
        NameRow(Context c,TextView name,LevelBadge badge,int badgeWidth,int badgeHeight){
            super(c);this.name=name;setGravity(Gravity.CENTER_VERTICAL);
            addView(name,new LayoutParams(LayoutParams.WRAP_CONTENT,LayoutParams.WRAP_CONTENT));
            LayoutParams mark=new LayoutParams(SoftUi.dp(c,badgeWidth),SoftUi.dp(c,badgeHeight));mark.setMarginStart(SoftUi.dp(c,6));reserved=mark.width+mark.getMarginStart();addView(badge,mark);
        }
        @Override protected void onMeasure(int width,int height){
            int limit=MeasureSpec.getMode(width)==MeasureSpec.UNSPECIFIED?Integer.MAX_VALUE:Math.max(0,MeasureSpec.getSize(width)-getPaddingLeft()-getPaddingRight()-reserved);
            if(name.getMaxWidth()!=limit)name.setMaxWidth(limit);
            super.onMeasure(width,height);
        }
    }
    static final class Waves extends Drawable {
        private final Drawable base;private final int ink;private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);private final Path clip=new Path();private final ArrayList<Path> lines=new ArrayList<>();private final float radius;
        Waves(Context c,int tier){base=GlassStyle.memberCard(c,tier);ink=GlassStyle.memberInk(tier);radius=SoftUi.dp(c,20);}
        @Override protected void onBoundsChange(Rect b){base.setBounds(b);clip.reset();clip.addRoundRect(b.left,b.top,b.right,b.bottom,radius,radius,Path.Direction.CW);lines.clear();for(int i=0;i<25;i++){Path line=new Path();for(int j=0;j<=36;j++){float x=b.left+b.width()*j/36f,y=b.top+b.height()*(i/24f)+b.height()*.16f*(float)Math.sin(j*.19f+i*.13f);if(j==0)line.moveTo(x,y);else line.lineTo(x,y);}lines.add(line);}}
        @Override public void draw(Canvas c){base.draw(c);c.save();c.clipPath(clip);paint.setColor(ink);paint.setAlpha(18);paint.setStrokeWidth(.7f);paint.setStyle(Paint.Style.STROKE);for(Path path:lines)c.drawPath(path,paint);c.restore();}
        @Override public void getOutline(Outline outline){base.getOutline(outline);}
        @Override public void setAlpha(int alpha){base.setAlpha(alpha);invalidateSelf();}@Override public void setColorFilter(ColorFilter filter){base.setColorFilter(filter);invalidateSelf();}@Override public int getOpacity(){return PixelFormat.TRANSLUCENT;}
    }
    private MemberCenterArtwork(){}
}
