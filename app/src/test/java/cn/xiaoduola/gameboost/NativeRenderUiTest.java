package cn.xiaoduola.gameboost;

import android.graphics.*;
import android.view.*;
import android.widget.FrameLayout;
import java.io.*;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35,qualifiers="w393dp-h852dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class NativeRenderUiTest {
    private FrameLayout fixture(String mode){
        var context=RuntimeEnvironment.getApplication();ThemePalette.appearance(context,mode);
        FrameLayout root=new FrameLayout(context);root.setBackgroundColor(ThemePalette.current().bg);root.setClipChildren(true);root.setClipToPadding(true);
        View card=new View(context);card.setBackground(GlassStyle.surface(context,20,GlassStyle.NORMAL));GlassStyle.softShadow(card,6);
        FrameLayout.LayoutParams p=new FrameLayout.LayoutParams(160,80);p.leftMargin=30;p.topMargin=30;root.addView(card,p);
        root.measure(View.MeasureSpec.makeMeasureSpec(260,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(180,View.MeasureSpec.EXACTLY));root.layout(0,0,260,180);return root;
    }
    private Bitmap frame(View root,boolean prepare){
        Bitmap b=Bitmap.createBitmap(260,180,Bitmap.Config.ARGB_8888);
        if(prepare)NativeRender.draw(root,new Canvas(b));else root.draw(new Canvas(b)); // Intentional untreated control, not a page export.
        return b;
    }
    private int distance(int a,int b){return Math.abs(Color.red(a)-Color.red(b))+Math.abs(Color.green(a)-Color.green(b))+Math.abs(Color.blue(a)-Color.blue(b));}
    private void save(Bitmap b,String name)throws Exception{String dir=System.getProperty("gb.qa.output");if(dir!=null)try(FileOutputStream out=new FileOutputStream(new File(dir,name+".png"))){b.compress(Bitmap.CompressFormat.PNG,100,out);}}
    @Test public void correctedCaptureRemovesTheRectangularShadowCutWithoutChangingTheCard()throws Exception{
        FrameLayout root=fixture("light");View card=root.getChildAt(0);Rect bounds=new Rect(card.getLeft(),card.getTop(),card.getRight(),card.getBottom());
        Bitmap before=frame(root,false),after=frame(root,true);
        assertEquals(ThemePalette.current().bg,before.getPixel(110,114));assertNotEquals("shadow must diffuse below the card",ThemePalette.current().bg,after.getPixel(110,114));
        int cutBefore=distance(before.getPixel(29,44),before.getPixel(30,44)),cutAfter=distance(after.getPixel(29,44),after.getPixel(30,44));assertTrue("corner boundary should become continuous: "+cutBefore+" -> "+cutAfter,cutAfter<cutBefore);
        assertEquals(0xFFFFFFFF,after.getPixel(110,70));assertEquals(bounds,new Rect(card.getLeft(),card.getTop(),card.getRight(),card.getBottom()));assertFalse(root.getClipChildren());assertFalse(root.getClipToPadding());
        Bitmap again=frame(root,true);assertTrue("repeated capture must not accumulate shadows",after.sameAs(again));save(before,"render-control-clipped");save(after,"render-control-fixed");before.recycle();after.recycle();again.recycle();
    }
    @Test public void captureSettlesLayoutHooksWithoutStartingAnotherMotionFrame(){
        FrameLayout root=fixture("light");View card=root.getChildAt(0);card.setTranslationX(13);card.setTranslationY(7);card.setScaleX(.97f);card.setAlpha(.6f);
        AtomicInteger layouts=new AtomicInteger(),frames=new AtomicInteger();root.getViewTreeObserver().addOnGlobalLayoutListener(()->{if(layouts.incrementAndGet()==1)card.requestLayout();});root.getViewTreeObserver().addOnPreDrawListener(()->{frames.incrementAndGet();return true;});
        NativeRender.prepare(root);assertTrue(layouts.get()>0);assertFalse(root.isLayoutRequested());assertEquals(0,frames.get());assertEquals(13,card.getTranslationX(),0);assertEquals(7,card.getTranslationY(),0);assertEquals(.97f,card.getScaleX(),0);assertEquals(.6f,card.getAlpha(),0);
    }
    @Test public void darkMaterialsDiffuseWithoutAWhiteBacking(){
        FrameLayout root=fixture("dark");Bitmap after=frame(root,true),again=frame(root,true);assertTrue(after.sameAs(again));assertFalse(root.getClipChildren());assertTrue(ThemePalette.luminance(after.getPixel(110,70))<.05);assertTrue(ThemePalette.luminance(after.getPixel(30,30))<.05);assertNotEquals("night shadow must remain visible outside the card",ThemePalette.current().bg,after.getPixel(110,114));after.recycle();again.recycle();
    }
}
