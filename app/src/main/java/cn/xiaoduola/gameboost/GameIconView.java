package cn.xiaoduola.gameboost;

import android.content.Context;
import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.BitmapFactory;
import android.widget.ImageView;

/** Explicit clipping keeps rounded game artwork identical on software and GPU canvases. */
final class GameIconView extends ImageView {
    private final Path clip=new Path();
    private final float cornerRadiusDp;

    GameIconView(Context context) {
        this(context, 12);
    }

    GameIconView(Context context, float cornerRadiusDp) {
        super(context);
        this.cornerRadiusDp = cornerRadiusDp;
        setScaleType(ScaleType.CENTER_CROP);
    }
    void setArtwork(int resource){
        int target=Math.max(192,Math.round(64*getResources().getDisplayMetrics().density));
        setImageBitmap(loadArtwork(getResources(),resource,target));
    }
    static Bitmap loadArtwork(Resources resources,int resource,int target){
        BitmapFactory.Options options=new BitmapFactory.Options();
        options.inJustDecodeBounds=true;
        BitmapFactory.decodeResource(resources,resource,options);
        options.inSampleSize=1;
        while(options.outWidth/(options.inSampleSize*2)>=target)options.inSampleSize*=2;
        options.inJustDecodeBounds=false;
        return BitmapFactory.decodeResource(resources,resource,options);
    }
    @Override protected void onSizeChanged(int w,int h,int oldw,int oldh){
        super.onSizeChanged(w,h,oldw,oldh);float radius=cornerRadiusDp*getResources().getDisplayMetrics().density;
        clip.reset();clip.addRoundRect(new RectF(0,0,w,h),radius,radius,Path.Direction.CW);
    }
    @Override protected void onDraw(Canvas canvas){int save=canvas.save();canvas.clipPath(clip);super.onDraw(canvas);canvas.restoreToCount(save);}
}
