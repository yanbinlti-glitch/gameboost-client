package cn.xiaoduola.gameboost;

import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.drawable.BitmapDrawable;
import android.view.Gravity;

/** Background artwork follows its native content instead of imposing image pixel dimensions. */
final class FittedTextureDrawable extends BitmapDrawable {
    FittedTextureDrawable(Resources resources,Bitmap bitmap){super(resources,bitmap);setGravity(Gravity.FILL);setFilterBitmap(true);}
    @Override public int getMinimumWidth(){return 0;}
    @Override public int getMinimumHeight(){return 0;}
}
