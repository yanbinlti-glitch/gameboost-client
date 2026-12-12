package cn.xiaoduola.gameboost;

import android.graphics.Canvas;
import android.view.View;
import android.view.ViewGroup;
import java.util.WeakHashMap;

/** Software screenshots must observe the same material/layout hooks as a real window. */
final class NativeRender {
    private static final WeakHashMap<View,PaletteWidgets> palettes=new WeakHashMap<>();
    private NativeRender(){}
    static void prepare(View root){
        PaletteWidgets palette=palettes.computeIfAbsent(root,key->new PaletteWidgets());
        for(int pass=0;pass<3;pass++){
            if(root.getViewTreeObserver().isAlive())root.getViewTreeObserver().dispatchOnGlobalLayout();
            palette.apply(root);
            if(!(root instanceof ViewGroup)||!root.isLayoutRequested())break;
            int width=root.getWidth()>0?root.getWidth():root.getMeasuredWidth(),height=root.getHeight()>0?root.getHeight():root.getMeasuredHeight();
            if(width<=0||height<=0)break;
            int left=root.getLeft(),top=root.getTop();
            root.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(height,View.MeasureSpec.EXACTLY));
            root.layout(left,top,left+width,top+height);
        }
        // Do not advance the clock or dispatch pre-draw: motion captures own their exact frame.
    }
    static void draw(View root,Canvas canvas){prepare(root);root.draw(canvas);}
}
