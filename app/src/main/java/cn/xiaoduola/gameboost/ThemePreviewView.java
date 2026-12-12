package cn.xiaoduola.gameboost;

import android.content.Context;
import android.graphics.*;
import android.view.View;

/** Native miniature of this app; shared by the hero, mode badges and color picker. */
@android.annotation.SuppressLint("ViewConstructor") // Preview requires a palette and an explicit appearance.
final class ThemePreviewView extends View {
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
    private AppearanceSettings.Values values;
    private final Boolean darkOverride;
    private final int detail;
    private final Path thumbnailClip=new Path();
    @Override protected void onSizeChanged(int w,int h,int ow,int oh){super.onSizeChanged(w,h,ow,oh);thumbnailClip.reset();float radius=SoftUi.dp(getContext(),5);thumbnailClip.addRoundRect(0,0,w,h,radius,radius,Path.Direction.CW);}
    private ThemePalette palette;
    private Shader glow,buttonFill,canvasFill,cardFill,wellFill;
    private ThemePalette transitionFrom,transitionTo;
    void beginRecolor(AppearanceSettings.Values next){transitionFrom=palette;values=next;transitionTo=ThemePalette.preview(darkOverride==null?ThemePalette.current().dark:darkOverride,next);}
    void recolor(float t){palette=ThemePalette.interpolate(transitionFrom,transitionTo,t);updateGlow();invalidate();}
    private void updateGlow(){canvasFill=palette.options.gradient()?new LinearGradient(0,0,180,0,palette.canvasColors(),null,Shader.TileMode.CLAMP):null;cardFill=palette.options.gradient()?new LinearGradient(12,0,168,0,palette.cardColors(),null,Shader.TileMode.CLAMP):null;wellFill=palette.options.gradient()?new LinearGradient(12,0,168,0,palette.wellColors(),null,Shader.TileMode.CLAMP):null;buttonFill=values.gradient()?new LinearGradient(59,0,121,0,palette.primaryColors(),null,Shader.TileMode.CLAMP):null;glow=new RadialGradient(90,131,57,new int[]{ThemePalette.alpha(palette.accent,.35f),ThemePalette.alpha(palette.accent,0)},null,Shader.TileMode.CLAMP);}
    private void updatePalette(){palette=ThemePalette.preview(darkOverride==null?ThemePalette.current().dark:darkOverride,values);updateGlow();}
    ThemePreviewView(Context c,Boolean dark,AppearanceSettings.Values values){this(c,dark,values,0);}
    ThemePreviewView(Context c,Boolean dark,AppearanceSettings.Values values,int detail){super(c);this.detail=detail;darkOverride=dark;this.values=values;updatePalette();setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);}
    void values(AppearanceSettings.Values value){values=value;updatePalette();invalidate();}
    private void round(Canvas c,float x,float y,float w,float h,float radius,int color){paint.setShader(null);paint.setColor(color);if(cardFill!=null&&color==palette.surface)paint.setShader(cardFill);else if(wellFill!=null&&color==palette.inset)paint.setShader(wellFill);c.drawRoundRect(x,y,x+w,y+h,radius,radius,paint);}
    @Override protected void onDraw(Canvas canvas){
        super.onDraw(canvas);ThemePalette p=palette;
        int saved=canvas.save();if(detail>0)canvas.clipPath(thumbnailClip);float height=detail>0?124:326;float scale=detail>0?Math.max(getWidth()/180f,getHeight()/height):Math.min(getWidth()/180f,getHeight()/height);canvas.translate((getWidth()-180*scale)/2f,(getHeight()-height*scale)/2f);canvas.scale(scale,scale);if(detail>0)canvas.translate(0,-199);int fade=detail==4?canvas.saveLayerAlpha(0,199,180,326,145):-1;
        round(canvas,0,0,180,326,26,ThemePalette.mix(p.bg,p.text,.055f));if(canvasFill!=null){paint.setColor(Color.WHITE);paint.setShader(canvasFill);canvas.drawRoundRect(0,0,180,326,26,26,paint);paint.setShader(null);}round(canvas,13,17,69,8,4,ThemePalette.alpha(p.text,.7f));round(canvas,151,14,15,15,8,p.surface);round(canvas,157,19,4,4,2,p.muted);
        round(canvas,12,42,156,29,14,p.surface);round(canvas,18,48,17,17,5,ThemePalette.mix(p.accent,p.surface,.5f));round(canvas,41,51,45,5,3,p.muted);round(canvas,108,48,54,17,8,ThemePalette.mix(p.surface,p.accent,.14f));round(canvas,117,54,32,4,2,p.accent);
        paint.setColor(ThemePalette.alpha(p.accent,.2f));paint.setShader(glow);canvas.drawCircle(90,131,57,paint);paint.setShader(null);paint.setColor(p.surface);canvas.drawCircle(90,130,45,paint);
        paint.setStrokeWidth(8);paint.setStrokeCap(Paint.Cap.SQUARE);paint.setColor(p.dark?0xFFCCD7E7:0xFF8D9BAF);canvas.drawLine(71,109,108,146,paint);paint.setColor(0xFFE6EEF8);canvas.drawLine(109,109,72,146,paint);paint.setColor(0xFFCEA34D);paint.setStrokeWidth(5);canvas.drawLine(67,140,80,152,paint);canvas.drawLine(101,152,114,140,paint);
        round(canvas,59,166,62,17,8,p.accent);if(values.gradient()){paint.setShader(buttonFill);canvas.drawRoundRect(59,166,121,183,8,8,paint);paint.setShader(null);}round(canvas,75,173,31,4,2,p.onAccent);
        round(canvas,12,199,156,51,13,p.surface);round(canvas,20,208,45,5,3,p.muted);for(int i=0;i<3;i++){round(canvas,20+i*48,220,43,23,7,p.inset);round(canvas,32+i*48,228,18,4,2,p.text);}
        round(canvas,12,257,156,22,8,p.surface);round(canvas,21,264,13,8,4,ThemePalette.mix(p.accent,p.surface,.45f));round(canvas,42,265,66,5,3,p.muted);
        boolean fixed=detail==2||detail!=1&&values.fixed();float navX=fixed?0:10,navW=fixed?180:160;round(canvas,navX,289,navW,28,fixed?0:14,p.surface);
        round(canvas,navX+3,292,navW/4-6,22,11,ThemePalette.mix(p.surface,p.accent,.13f));
        for(int i=0;i<4;i++){float x=navX+(i+.5f)*navW/4;round(canvas,x-4,296,8,8,4,i==0?p.accent:p.muted);round(canvas,x-7,308,14,3,2,i==0?p.accent:p.muted);}
        if(detail==3){round(canvas,94,199,85,124,9,p.surface);for(int i=0;i<3;i++){round(canvas,102,209+i*31,66,24,6,p.inset);round(canvas,109,216+i*31,39,4,2,p.muted);round(canvas,109,224+i*31,51,3,2,ThemePalette.alpha(p.muted,.45f));}}
        if(fade>=0)canvas.restoreToCount(fade);
        canvas.restoreToCount(saved);
    }
}
