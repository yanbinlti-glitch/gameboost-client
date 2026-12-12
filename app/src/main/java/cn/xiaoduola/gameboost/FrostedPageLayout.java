package cn.xiaoduola.gameboost;

import android.content.Context;
import android.graphics.*;
import android.view.*;
import android.widget.*;

/** A pinned native toolbar above a small, sampled and blurred strip of the scrolling page. */
@android.annotation.SuppressLint("ViewConstructor") // Java-only host requires an existing scroll/content pair; never inflated from XML.
final class FrostedPageLayout extends FrameLayout {
    private static final int FADE_DP=12;
    private final ScrollView scroll;
    private final View source;
    private final LinearLayout body;
    private final int start,top,end,bottom;
    private final Fog fog;
    private View toolbar;
    private ThemePalette visualPalette;
    void presentPalette(ThemePalette palette){visualPalette=palette;fog.dirty=true;fog.invalidate();}
    private ThemePalette palette(){return visualPalette==null?ThemePalette.current():visualPalette;}
    private ViewTreeObserver observed;
    private final ViewTreeObserver.OnPreDrawListener observer=()->{updateBackdrop();return true;};
    private int previousScroll=Integer.MIN_VALUE,previousBodyHeight=-1;
    private float previousStretch=Float.NaN,previousScale=Float.NaN,previousPivot=Float.NaN;
    private long previousPalette=-1;

    FrostedPageLayout(Context context,ScrollView scroll,View source,LinearLayout body,View toolbar){
        super(context);this.scroll=scroll;this.source=source;this.body=body;
        start=body.getPaddingLeft();top=body.getPaddingTop();end=body.getPaddingRight();bottom=body.getPaddingBottom();
        setTag("frosted_page");setBackground(GlassStyle.background(context));setClipChildren(false);setClipToPadding(false);
        addView(source,new LayoutParams(-1,-1));fog=new Fog(context);fog.setTag("header_fog");fog.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);fog.setClickable(true);addView(fog,new LayoutParams(-1,1));header(toolbar);
    }
    void header(View next){
        if(toolbar==next)return;if(toolbar!=null)removeView(toolbar);toolbar=next;toolbar.setTag("pinned_toolbar");toolbar.setClickable(true);toolbar.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);addView(toolbar,new LayoutParams(-1,-2));fog.dirty=true;requestLayout();
    }
    View headerForPress(){return toolbar;}
    boolean overHeader(float screenX,float screenY){int[] location=new int[2];getLocationOnScreen(location);return screenX>=location[0]&&screenX<location[0]+getWidth()&&screenY>=location[1]&&screenY<location[1]+fog.getHeight();}
    @Override protected void onMeasure(int widthSpec,int heightSpec){
        int width=MeasureSpec.getSize(widthSpec),height=MeasureSpec.getSize(heightSpec);setMeasuredDimension(width,height);
        toolbar.measure(MeasureSpec.makeMeasureSpec(Math.max(0,width-start-end),MeasureSpec.EXACTLY),MeasureSpec.makeMeasureSpec(height,MeasureSpec.AT_MOST));
        int reserved=top+toolbar.getMeasuredHeight();
        if(body.getPaddingTop()!=reserved)body.setPadding(start,reserved,end,bottom);
        if(scroll instanceof ElasticScrollView elastic)elastic.contentTopInset(reserved+SoftUi.dp(getContext(),FADE_DP));
        if(source instanceof PullRefreshLayout refresh)refresh.feedbackTop(reserved+SoftUi.dp(getContext(),12));
        source.measure(MeasureSpec.makeMeasureSpec(width,MeasureSpec.EXACTLY),MeasureSpec.makeMeasureSpec(height,MeasureSpec.EXACTLY));
        fog.measure(MeasureSpec.makeMeasureSpec(width,MeasureSpec.EXACTLY),MeasureSpec.makeMeasureSpec(Math.min(height,reserved+SoftUi.dp(getContext(),FADE_DP)),MeasureSpec.EXACTLY));
    }
    @Override protected void onLayout(boolean changed,int l,int t,int r,int b){
        source.layout(0,0,getMeasuredWidth(),getMeasuredHeight());fog.layout(0,0,getMeasuredWidth(),fog.getMeasuredHeight());toolbar.layout(start,top,getMeasuredWidth()-end,top+toolbar.getMeasuredHeight());updateBackdrop();
    }
    private void updateBackdrop(){
        if(previousScroll!=scroll.getScrollY()||previousStretch!=body.getTranslationY()||previousScale!=body.getScaleY()||previousPivot!=body.getPivotY()||previousBodyHeight!=body.getHeight()||previousPalette!=ThemePalette.revision()||(headerOverlap()>0&&source.isDirty())){
            previousScroll=scroll.getScrollY();previousStretch=body.getTranslationY();previousScale=body.getScaleY();previousPivot=body.getPivotY();previousBodyHeight=body.getHeight();previousPalette=ThemePalette.revision();fog.dirty=true;fog.invalidate();
        }
    }
    /** Includes edge stretch: a short page can enter the toolbar even with scrollY == 0. */
    private float headerOverlap(){
        float contentTop=body.getPaddingTop();
        float visualTop=body.getTranslationY()+body.getPivotY()+(contentTop-body.getPivotY())*body.getScaleY()-scroll.getScrollY();
        return Math.max(0,contentTop-visualTop);
    }
    @Override protected void dispatchDraw(Canvas canvas){updateBackdrop();super.dispatchDraw(canvas);}
    @Override protected boolean drawChild(Canvas canvas,View child,long time){
        if(child!=source)return super.drawChild(canvas,child,time);
        int save=canvas.save();canvas.clipRect(0,0,getWidth(),getHeight()+SoftUi.dp(getContext(),14));boolean result=super.drawChild(canvas,child,time);canvas.restoreToCount(save);return result;
    }
    @Override protected void onAttachedToWindow(){super.onAttachedToWindow();observed=getViewTreeObserver();observed.addOnPreDrawListener(observer);fog.dirty=true;}
    @Override protected void onDetachedFromWindow(){if(observed!=null&&observed.isAlive())observed.removeOnPreDrawListener(observer);observed=null;fog.release();super.onDetachedFromWindow();}

    private final class Fog extends View {
        private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG|Paint.DITHER_FLAG),mask=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.DITHER_FLAG);
        private final RectF destination=new RectF();
        private Shader tint,canvasTint;
        private final Paint tintMask=new Paint(Paint.ANTI_ALIAS_FLAG),backdrop=new Paint(Paint.ANTI_ALIAS_FLAG);
        private ThemePalette tintPalette;
        private int tintBase;
        private Bitmap bitmap;
        private Canvas capture;
        private int[] pixels,scratch;
        private boolean dirty=true;
        private int captureCount;
        Fog(Context context){super(context);mask.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_IN));tintMask.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_IN));}
        @Override protected void onSizeChanged(int w,int h,int oldw,int oldh){
            super.onSizeChanged(w,h,oldw,oldh);destination.set(0,0,w,h);
            mask.setShader(new LinearGradient(0,0,0,Math.max(1,h),new int[]{0xFFFFFFFF,0xF9FFFFFF,0xF0FFFFFF,0xD6FFFFFF,0x00FFFFFF},new float[]{0,.18f,.46f,.70f,1},Shader.TileMode.CLAMP));
            updateTint();dirty=true;
        }
        private void updateTint(){
            tintPalette=palette();tintBase=tintPalette.bg;int rgb=tintBase&0x00FFFFFF;canvasTint=tintPalette.options.gradient()?new LinearGradient(0,0,Math.max(1,getWidth()),0,tintPalette.canvasColors(),null,Shader.TileMode.CLAMP):null;backdrop.setShader(canvasTint);tintMask.setShader(new LinearGradient(0,0,0,Math.max(1,getHeight()),new int[]{0xFFFFFFFF,0xF9FFFFFF,0xEBFFFFFF,0xAFFFFFFF,0x00FFFFFF},new float[]{0,.18f,.46f,.70f,1},Shader.TileMode.CLAMP));
            tint=new LinearGradient(0,0,0,Math.max(1,getHeight()),new int[]{tintBase,0xF9000000|rgb,0xEB000000|rgb,0xAF000000|rgb,rgb},new float[]{0,.18f,.46f,.70f,1},Shader.TileMode.CLAMP);
        }
        private void sample(){
            if(getWidth()==0||getHeight()==0)return;
            float scale=Math.max(1,4*getResources().getDisplayMetrics().density);int w=Math.max(1,(int)Math.ceil(getWidth()/scale)),h=Math.max(1,(int)Math.ceil(getHeight()/scale));
            if(bitmap==null||bitmap.getWidth()!=w||bitmap.getHeight()!=h){release();bitmap=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);capture=new Canvas(bitmap);pixels=new int[w*h];scratch=new int[w*h];}
            bitmap.eraseColor(palette().bg);int save=capture.save();capture.scale(w/(float)getWidth(),h/(float)getHeight());if(canvasTint!=null)capture.drawRect(0,0,getWidth(),getHeight(),backdrop);capture.translate(-source.getScrollX(),-source.getScrollY());source.draw(capture);capture.restoreToCount(save);
            bitmap.getPixels(pixels,0,w,0,0,w,h);for(int pass=0;pass<3;pass++){box(pixels,scratch,w,h,3,true);box(scratch,pixels,w,h,3,false);}bitmap.setPixels(pixels,0,w,0,0,w,h);dirty=false;captureCount++;
        }
        @Override protected void onDraw(Canvas canvas){
            super.onDraw(canvas);
            // At rest there is no material over the first card. Scrolling eases it in gradually.
            float progress=Math.max(0,Math.min(1,headerOverlap()/(float)SoftUi.dp(getContext(),48)));if(progress==0)return;
            progress=progress*progress*(3-2*progress);if(tintPalette!=palette())updateTint();if(dirty)sample();if(bitmap==null)return;
            int save=canvas.saveLayer(destination,null);paint.setShader(null);paint.setColor(Color.WHITE);paint.setAlpha(255);canvas.drawBitmap(bitmap,null,destination,paint);
            if(canvasTint==null){paint.setShader(tint);canvas.drawRect(destination,paint);}else{int tintLayer=canvas.saveLayer(destination,null);paint.setShader(canvasTint);canvas.drawRect(destination,paint);canvas.drawRect(destination,tintMask);canvas.restoreToCount(tintLayer);}mask.setAlpha(Math.round(progress*255));canvas.drawRect(destination,mask);canvas.restoreToCount(save);
        }
        void release(){if(bitmap!=null){bitmap.recycle();bitmap=null;}capture=null;pixels=null;scratch=null;dirty=true;}
    }
    /** Three separable box passes approximate a Gaussian without allocations per scroll frame. */
    private static void box(int[] input,int[] output,int width,int height,int radius,boolean horizontal){
        int lines=horizontal?height:width,length=horizontal?width:height,step=horizontal?1:width,divisor=radius*2+1;
        for(int line=0;line<lines;line++){
            int base=horizontal?line*width:line,a=0,r=0,g=0,b=0;
            for(int k=-radius;k<=radius;k++){int c=input[base+Math.max(0,Math.min(length-1,k))*step];a+=c>>>24;r+=(c>>>16)&255;g+=(c>>>8)&255;b+=c&255;}
            for(int x=0;x<length;x++){
                output[base+x*step]=((a/divisor)<<24)|((r/divisor)<<16)|((g/divisor)<<8)|(b/divisor);
                int remove=input[base+Math.max(0,x-radius)*step],add=input[base+Math.min(length-1,x+radius+1)*step];a+=(add>>>24)-(remove>>>24);r+=((add>>>16)&255)-((remove>>>16)&255);g+=((add>>>8)&255)-((remove>>>8)&255);b+=(add&255)-(remove&255);
            }
        }
    }
}
