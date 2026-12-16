package cn.xiaoduola.gameboost;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.View;

/** Small original line icons drawn at device resolution. */
final class IconView extends View {
    private static final float BRAND_FRAME_INSET=.8f,BRAND_FRAME_RADIUS=6f;
    private final String name;
    private final android.graphics.drawable.Drawable brandBell;
    private final android.graphics.drawable.Drawable originalBrand;
    private android.graphics.Bitmap sampledBrand;
    private final android.graphics.Shader idBorder;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private int color;
    private boolean selectionGlow=true;
    private final Path path = new Path();
    private final RectF bounds = new RectF();

    public IconView(Context context) {
        this(context, "info", ThemePalette.tonal(ThemePalette.C_FF97ACBF));
    }

    IconView(Context context, String name, int color) {
        super(context);
        this.name = name;
        brandBell=("bell".equals(name)||"bell_solid".equals(name))?context.getDrawable(R.drawable.ic_launcher_bell_blue).mutate():null;
        int originalAsset=switch(name){
            case "supercell_store" -> R.drawable.supercell_store_mark;
            case "supercell_support" -> R.drawable.supercell_support_logo;
            case "ippure_leaf" -> R.drawable.ippure_leaf;
            default -> 0;
        };
        originalBrand=originalAsset==0?null:context.getDrawable(originalAsset).mutate();
        if(originalBrand instanceof android.graphics.drawable.BitmapDrawable bitmap)bitmap.setFilterBitmap(true);
        idBorder="supercell_id".equals(name)?new android.graphics.LinearGradient(1,2,23,22,new int[]{0xFF397BFF,0xFF943DFF,0xFFF13DDB},null,android.graphics.Shader.TileMode.CLAMP):null;
        this.color = color;
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    int color(){return color;}
    void setColor(int value){color=value;invalidate();}

    void setSelectionGlowEnabled(boolean enabled){selectionGlow=enabled;setLayerType(isSelected()&&enabled?LAYER_TYPE_SOFTWARE:LAYER_TYPE_NONE,null);invalidate();}

    @Override public void setSelected(boolean selected) {
        if(isSelected()==selected)return;super.setSelected(selected);
        // Only a selected 24dp navigation icon needs the small software glow layer.
        setLayerType(selected&&selectionGlow?LAYER_TYPE_SOFTWARE:LAYER_TYPE_NONE,null);
        invalidate();
    }

    @Override protected void onSizeChanged(int w,int h,int oldw,int oldh){
        super.onSizeChanged(w,h,oldw,oldh);
        if(!(originalBrand instanceof android.graphics.drawable.BitmapDrawable drawable))return;
        android.graphics.Bitmap original=drawable.getBitmap(),stage=original;
        int target=Math.max(1,Math.round(Math.min(w,h)*brandContentExtent()/24f));
        // Successive filtered reductions preserve the supplied artwork at small icon sizes.
        while(Math.max(stage.getWidth(),stage.getHeight())>target*2){
            android.graphics.Bitmap next=android.graphics.Bitmap.createScaledBitmap(stage,Math.max(1,Math.round(stage.getWidth()/2f)),Math.max(1,Math.round(stage.getHeight()/2f)),true);
            if(stage!=original)stage.recycle();stage=next;
        }
        if(sampledBrand!=null&&sampledBrand!=original)sampledBrand.recycle();
        sampledBrand=stage;
    }

    private float brandContentExtent(){
        return switch(name){
            case "supercell_store" -> 13f;
            case "ippure_leaf" -> 16f;
            default -> 15.6f;
        };
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        canvas.save();
        float size = Math.min(getWidth(), getHeight());
        canvas.translate((getWidth() - size) / 2f, (getHeight() - size) / 2f);
        if(originalBrand instanceof android.graphics.drawable.BitmapDrawable drawable){
            float unit=size/24f;
            paint.setShader(null);paint.clearShadowLayer();paint.setStyle(Paint.Style.FILL);
            paint.setColor(switch(name){
                case "supercell_store" -> 0xFFFFCC4D;
                case "ippure_leaf" -> 0xFF0D1B27;
                default -> 0xFF000000;
            });
            bounds.set(BRAND_FRAME_INSET*unit,BRAND_FRAME_INSET*unit,(24-BRAND_FRAME_INSET)*unit,(24-BRAND_FRAME_INSET)*unit);canvas.drawRoundRect(bounds,BRAND_FRAME_RADIUS*unit,BRAND_FRAME_RADIUS*unit,paint);
            android.graphics.Bitmap original=drawable.getBitmap();float scale=size*brandContentExtent()/24f/Math.max(original.getWidth(),original.getHeight());
            float width=original.getWidth()*scale,height=original.getHeight()*scale;bounds.set((size-width)/2f,(size-height)/2f,(size+width)/2f,(size+height)/2f);
            paint.setFilterBitmap(true);canvas.drawBitmap(sampledBrand==null?original:sampledBrand,null,bounds,paint);canvas.restore();return;
        }
        canvas.scale(size / 24f, size / 24f);
        if(brandBell!=null){brandBell.setBounds(-5,-5,29,29);brandBell.draw(canvas);canvas.restore();return;}
        if(idBorder!=null){
            paint.clearShadowLayer();paint.setShader(null);paint.setStyle(Paint.Style.FILL);paint.setColor(0xFF08080B);
            bounds.set(BRAND_FRAME_INSET,BRAND_FRAME_INSET,24-BRAND_FRAME_INSET,24-BRAND_FRAME_INSET);canvas.drawRoundRect(bounds,BRAND_FRAME_RADIUS,BRAND_FRAME_RADIUS,paint);
            bounds.inset(.5f,.5f);paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(1f);paint.setShader(idBorder);canvas.drawRoundRect(bounds,BRAND_FRAME_RADIUS-.5f,BRAND_FRAME_RADIUS-.5f,paint);
            paint.setShader(null);paint.setColor(0xFFFFFFFF);paint.setStrokeWidth(1.7f);paint.setStrokeCap(Paint.Cap.BUTT);paint.setStrokeJoin(Paint.Join.ROUND);
            canvas.drawLine(7.9f,7.6f,7.9f,16.4f,paint);path.reset();path.moveTo(11.2f,7.6f);path.lineTo(14.4f,7.6f);path.quadTo(17.4f,7.6f,17.4f,10.5f);path.lineTo(17.4f,13.5f);path.quadTo(17.4f,16.4f,14.4f,16.4f);path.lineTo(11.2f,16.4f);path.close();canvas.drawPath(path,paint);
            canvas.restore();return;
        }
        paint.setColor(color);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(1.7f);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
        if(isSelected()&&selectionGlow)paint.setShadowLayer(3.0f,0,0,(color&ThemePalette.C_00FFFFFF)|ThemePalette.C_8A000000);
        else paint.clearShadowLayer();
        path.reset();
        switch (name) {
            case "brush":
                path.moveTo(10,13);path.lineTo(18.5f,4.5f);path.quadTo(20,3,21,4);path.quadTo(22,5,20.5f,6.5f);path.lineTo(12,15.5f);path.close();canvas.drawPath(path,paint);
                path.reset();path.moveTo(10,13);path.cubicTo(6,12,6,17,3,20);path.cubicTo(8,21,13,19,12,15.5f);path.close();canvas.drawPath(path,paint);break;
            case "unfold":
                path.moveTo(8,8);path.lineTo(12,4);path.lineTo(16,8);path.moveTo(8,16);path.lineTo(12,20);path.lineTo(16,16);canvas.drawPath(path,paint);break;
            case "text_scale":
                path.moveTo(2,5);path.lineTo(14,5);path.moveTo(8,5);path.lineTo(8,22);path.moveTo(15,11);path.lineTo(22,11);path.moveTo(18.5f,11);path.lineTo(18.5f,22);canvas.drawPath(path,paint);break;
            case "eyedropper":
                path.moveTo(7,15);path.lineTo(16,6);path.lineTo(19,9);path.lineTo(10,18);path.lineTo(5,20);path.lineTo(7,15);path.close();path.moveTo(14,5);path.lineTo(20,11);canvas.drawPath(path,paint);break;
            case "palette":
                bounds.set(3,3,21,21);canvas.drawArc(bounds,35,315,false,paint);path.moveTo(19.3f,17);path.cubicTo(13,13,13,23,9,20);canvas.drawPath(path,paint);paint.setStyle(Paint.Style.FILL);canvas.drawCircle(8,7,1.4f,paint);canvas.drawCircle(13,6,1.4f,paint);canvas.drawCircle(17,9,1.4f,paint);canvas.drawCircle(6,12,1.4f,paint);break;
            case "layers":
                path.moveTo(3,8);path.lineTo(12,3);path.lineTo(21,8);path.lineTo(12,13);path.close();path.moveTo(3,13);path.lineTo(12,18);path.lineTo(21,13);path.moveTo(3,17);path.lineTo(12,22);path.lineTo(21,17);canvas.drawPath(path,paint);break;
            case "motion":
                canvas.drawCircle(15,12,7,paint);canvas.drawLine(2,7,5,7,paint);canvas.drawLine(1,12,4,12,paint);canvas.drawLine(2,17,5,17,paint);break;
            case "drop":
                path.moveTo(12,2);path.cubicTo(9,7,4,12,4,16);path.cubicTo(4,24,20,24,20,16);path.cubicTo(20,12,15,7,12,2);path.close();canvas.drawPath(path,paint);path.reset();path.moveTo(8,15);path.quadTo(7,19,12,19);canvas.drawPath(path,paint);break;
            case "font":
                path.moveTo(3,21);path.lineTo(12,3);path.lineTo(21,21);path.moveTo(7,14);path.lineTo(17,14);canvas.drawPath(path,paint);break;
            case "megaphone":
                paint.setStyle(Paint.Style.FILL);
                bounds.set(2.5f,8.5f,8,15.5f);canvas.drawRoundRect(bounds,1.5f,1.5f,paint);
                path.moveTo(7,8.5f);path.lineTo(16.5f,4);path.quadTo(18,3.3f,18,5);path.lineTo(18,19);path.quadTo(18,20.7f,16.5f,20);path.lineTo(7,15.5f);path.close();canvas.drawPath(path,paint);
                path.reset();path.moveTo(6,15);path.lineTo(7.5f,21);path.lineTo(11,21);path.lineTo(9.5f,16);path.close();canvas.drawPath(path,paint);
                paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(1.6f);bounds.set(15.5f,7,23,17);canvas.drawArc(bounds,-55,110,false,paint);break;
            case "envelope":
                bounds.set(2.5f,4.5f,21.5f,19.5f);canvas.drawRoundRect(bounds,2,2,paint);
                path.moveTo(5.5f,8);path.lineTo(12,13);path.lineTo(18.5f,8);canvas.drawPath(path,paint);break;
            case "down":
                paint.setStyle(Paint.Style.FILL);path.moveTo(4,8);path.lineTo(20,8);path.lineTo(12,17);path.close();canvas.drawPath(path,paint);break;
            case "bolt_solid":
                paint.setStyle(Paint.Style.FILL);path.moveTo(14,1);path.lineTo(4,14);path.lineTo(10,14);path.lineTo(9,23);path.lineTo(21,9);path.lineTo(14,9);path.close();canvas.drawPath(path,paint);break;
            case "sun":
                canvas.drawCircle(12,12,4,paint);for(int i=0;i<8;i++){double a=i*Math.PI/4;canvas.drawLine(12+(float)Math.cos(a)*7,12+(float)Math.sin(a)*7,12+(float)Math.cos(a)*10,12+(float)Math.sin(a)*10,paint);}break;
            case "moon":
                path.moveTo(18,3);path.cubicTo(5,0,0,14,9,20);path.cubicTo(15,24,22,17,21,13);path.cubicTo(12,17,8,7,18,3);canvas.drawPath(path,paint);break;
            case "key":
                canvas.drawCircle(8,8,5,paint);canvas.drawLine(11,12,21,22,paint);canvas.drawLine(16,17,19,14,paint);canvas.drawLine(19,20,22,17,paint);break;
            case "refresh":
                bounds.set(3,3,21,21);canvas.drawArc(bounds,20,290,false,paint);path.moveTo(16,2);path.lineTo(21,5);path.lineTo(17,8);canvas.drawPath(path,paint);break;
            case "wallet":
                bounds.set(3,5,21,20);canvas.drawRoundRect(bounds,3,3,paint);canvas.drawLine(4,5,17,2,paint);bounds.set(14,10,22,16);canvas.drawRoundRect(bounds,2,2,paint);canvas.drawPoint(17,13,paint);break;
            case "chat":
                bounds.set(3,4,21,18);canvas.drawRoundRect(bounds,4,4,paint);canvas.drawLine(7,18,5,22,paint);canvas.drawLine(5,22,12,18,paint);canvas.drawLine(7,9,17,9,paint);canvas.drawLine(7,13,14,13,paint);break;
            case "phone":
                bounds.set(6, 2, 18, 22); canvas.drawRoundRect(bounds, 2, 2, paint);
                canvas.drawLine(10, 5, 14, 5, paint); canvas.drawPoint(12, 19, paint);
                break;
            case "devices":
                path.moveTo(13,20);path.lineTo(5,20);path.quadTo(3,20,3,18);
                path.lineTo(3,5);path.quadTo(3,3,5,3);path.lineTo(15,3);path.quadTo(17,3,17,5);
                canvas.drawPath(path,paint);
                bounds.set(12,8,22,22);canvas.drawRoundRect(bounds,2,2,paint);
                canvas.drawLine(15,19,18,19,paint);
                break;
            case "power":
                bounds.set(4, 4, 20, 20);
                canvas.drawArc(bounds, -46, 272, false, paint);
                canvas.drawLine(12, 2, 12, 11, paint);
                break;
            case "bolt":
                if(isSelected())paint.setStyle(Paint.Style.FILL);
                path.moveTo(13.5f, 2); path.lineTo(5, 13); path.lineTo(11, 13);
                path.lineTo(10, 22); path.lineTo(19, 10); path.lineTo(13, 10); path.close();
                canvas.drawPath(path, paint);
                break;
            case "game":
                path.moveTo(7, 7); path.cubicTo(2, 7, 1, 18, 4, 19);
                path.cubicTo(6, 20, 8, 16, 9, 16); path.lineTo(15, 16);
                path.cubicTo(16, 16, 18, 20, 20, 19); path.cubicTo(23, 18, 22, 7, 17, 7);
                path.close();if(isSelected())paint.setStyle(Paint.Style.FILL);canvas.drawPath(path,paint);paint.setStyle(Paint.Style.STROKE);if(isSelected()){paint.clearShadowLayer();paint.setColor(ThemePalette.current().surface);}
                canvas.drawLine(5, 11, 9, 11, paint); canvas.drawLine(7, 9, 7, 13, paint);
                canvas.drawCircle(16, 10, .5f, paint); canvas.drawCircle(18, 13, .5f, paint);
                break;
            case "bag":
                path.moveTo(5, 8); path.lineTo(19, 8); path.lineTo(21, 21);
                path.lineTo(3, 21); path.close(); canvas.drawPath(path, paint);
                bounds.set(8, 2, 16, 12); canvas.drawArc(bounds, 180, 180, false, paint);
                canvas.drawLine(8, 7, 8, 11, paint); canvas.drawLine(16, 7, 16, 11, paint);
                break;
            case "toolbox":
                if(isSelected())paint.setStyle(Paint.Style.FILL);
                bounds.set(3, 8, 21, 21); canvas.drawRoundRect(bounds, 2, 2, paint);
                paint.setStyle(Paint.Style.STROKE);
                path.moveTo(8, 8); path.lineTo(8, 4); path.lineTo(16, 4); path.lineTo(16, 8);
                canvas.drawPath(path, paint);
                if(isSelected()){paint.clearShadowLayer();paint.setColor(ThemePalette.tonal(ThemePalette.C_FF173C3B));}
                canvas.drawLine(3, 13, 21, 13, paint);
                canvas.drawLine(10, 13, 14, 13, paint);
                break;
            case "person":
                if(isSelected())paint.setStyle(Paint.Style.FILL);
                canvas.drawCircle(12, 7, 4, paint);
                path.moveTo(4, 22); path.cubicTo(4, 12, 20, 12, 20, 22);
                if(isSelected())path.close();
                canvas.drawPath(path, paint);
                break;
            case "arrow_back":
                paint.setStrokeWidth(2.5f);path.moveTo(11,5);path.lineTo(4,12);path.lineTo(11,19);path.moveTo(4,12);path.lineTo(21,12);canvas.drawPath(path,paint);break;
            case "back":
                path.moveTo(15, 5); path.lineTo(8, 12); path.lineTo(15, 19);
                canvas.drawPath(path, paint);
                break;
            case "globe":
                canvas.drawCircle(12, 12, 9, paint);
                bounds.set(8, 3, 16, 21); canvas.drawOval(bounds, paint);
                canvas.drawLine(3, 12, 21, 12, paint);
                path.moveTo(5, 6); path.quadTo(12, 10, 19, 6);
                path.moveTo(5, 18); path.quadTo(12, 14, 19, 18); canvas.drawPath(path, paint);
                break;
            case "browser":
                bounds.set(2, 4, 22, 21); canvas.drawRoundRect(bounds, 3, 3, paint);
                canvas.drawLine(2, 9, 22, 9, paint);
                canvas.drawPoint(6, 6.5f, paint); canvas.drawPoint(10, 6.5f, paint);
                canvas.drawPoint(14, 6.5f, paint);
                break;
            case "settings":
                for(int i=0;i<32;i++) {
                    double angle=Math.toRadians(i*11.25-90);
                    float radius=i%4==0||i%4==3?9.3f:7.3f;
                    float x=12+(float)Math.cos(angle)*radius,y=12+(float)Math.sin(angle)*radius;
                    if(i==0)path.moveTo(x,y);else path.lineTo(x,y);
                }
                path.close();canvas.drawPath(path,paint);canvas.drawCircle(12,12,3.1f,paint);
                break;
            case "pulse":
                path.moveTo(2, 13); path.lineTo(6, 13); path.lineTo(9, 5);
                path.lineTo(13, 20); path.lineTo(16, 10); path.lineTo(18, 13); path.lineTo(22, 13);
                canvas.drawPath(path, paint);
                break;
            case "edit":
                canvas.drawLine(5, 19, 10, 18, paint);
                canvas.drawLine(10, 18, 20, 8, paint);
                canvas.drawLine(20, 8, 16, 4, paint);
                canvas.drawLine(16, 4, 6, 14, paint);
                canvas.drawLine(6, 14, 5, 19, paint);
                canvas.drawLine(13.5f, 6.5f, 17.5f, 10.5f, paint);
                break;
            case "chevron":
                path.moveTo(9, 6); path.lineTo(15, 12); path.lineTo(9, 18); canvas.drawPath(path, paint);
                break;
            case "check":
                path.moveTo(5, 12); path.lineTo(10, 17); path.lineTo(19, 7); canvas.drawPath(path, paint);
                break;
            case "info":
                canvas.drawCircle(12, 12, 9, paint); canvas.drawLine(12, 11, 12, 16, paint);
                canvas.drawPoint(12, 7, paint);
                break;
            case "diamond":
                path.moveTo(3,8);path.lineTo(7,3);path.lineTo(17,3);path.lineTo(21,8);path.lineTo(12,21);path.close();canvas.drawPath(path,paint);
                canvas.drawLine(3,8,21,8,paint);path.reset();path.moveTo(7,3);path.lineTo(9,8);path.lineTo(12,21);path.lineTo(15,8);path.lineTo(17,3);canvas.drawPath(path,paint);
                break;
            case "trophy":
                path.moveTo(7,3);path.lineTo(17,3);path.lineTo(16,11);path.quadTo(15.5f,15,12,16);path.quadTo(8.5f,15,8,11);path.close();canvas.drawPath(path,paint);
                path.reset();path.moveTo(7,5);path.lineTo(3,5);path.lineTo(3,7);path.quadTo(3,11,8,12);path.moveTo(17,5);path.lineTo(21,5);path.lineTo(21,7);path.quadTo(21,11,16,12);canvas.drawPath(path,paint);
                canvas.drawLine(12,16,12,22,paint);canvas.drawLine(8,22,16,22,paint);
                break;
            case "shield":
                path.moveTo(12, 3); path.lineTo(20, 6); path.lineTo(19, 14);
                path.quadTo(18, 18, 12, 22); path.quadTo(6, 18, 5, 14);
                path.lineTo(4, 6); path.close(); canvas.drawPath(path, paint);
                break;
            case "log":
                bounds.set(5, 3, 19, 21);
                canvas.drawRoundRect(bounds, 2, 2, paint);
                canvas.drawLine(9, 8, 15, 8, paint); canvas.drawLine(9, 12, 15, 12, paint);
                canvas.drawLine(9, 16, 13, 16, paint);
                break;
            case "receipt":
                path.moveTo(5,22);path.lineTo(5,4);path.quadTo(5,2,7,2);
                path.lineTo(18,2);path.quadTo(20,2,20,4);path.lineTo(20,22);
                path.lineTo(17.5f,20);path.lineTo(15,22);path.lineTo(12.5f,20);
                path.lineTo(10,22);path.lineTo(7.5f,20);path.close();canvas.drawPath(path,paint);
                canvas.drawLine(8,7,17,7,paint);canvas.drawLine(8,11,17,11,paint);canvas.drawLine(8,15,13,15,paint);
                break;
            case "logout":
                path.moveTo(10,3);path.lineTo(5,3);path.quadTo(3,3,3,5);
                path.lineTo(3,19);path.quadTo(3,21,5,21);path.lineTo(10,21);canvas.drawPath(path,paint);
                canvas.drawLine(9,12,21,12,paint);path.reset();path.moveTo(17,7);path.lineTo(22,12);path.lineTo(17,17);
                canvas.drawPath(path,paint);
                break;
            case "repair":
                path.moveTo(14,3);path.cubicTo(10,1,6,4,7,8);path.lineTo(2.8f,16.7f);
                path.cubicTo(1.3f,20,4.7f,23,7,20);path.lineTo(12.5f,11);
                path.cubicTo(17,13,22,8,20,4);path.lineTo(16.5f,7.5f);path.lineTo(13,6.5f);path.close();
                canvas.drawPath(path,paint);canvas.drawCircle(5,18.5f,.6f,paint);
                break;
            case "export":
                path.moveTo(8, 7); path.lineTo(12, 3); path.lineTo(16, 7); canvas.drawPath(path, paint);
                canvas.drawLine(12, 3, 12, 15, paint);
                path.reset(); path.moveTo(4, 13); path.lineTo(4, 21);
                path.lineTo(20, 21); path.lineTo(20, 13); canvas.drawPath(path, paint);
                break;
            default:
                canvas.drawCircle(12, 12, 8, paint);
        }
        paint.clearShadowLayer();
        canvas.restore();
    }
}
