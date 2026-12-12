package cn.xiaoduola.gameboost;

import android.content.Context;
import android.graphics.*;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.widget.ImageView;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.*;
import static org.junit.Assert.*;

@RunWith(org.robolectric.RobolectricTestRunner.class)
@Config(sdk=35,qualifiers="w393dp-h852dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class DarkAppearanceUiTest {
    private Bitmap render(View view){view.measure(View.MeasureSpec.makeMeasureSpec(84,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(84,View.MeasureSpec.EXACTLY));view.layout(0,0,84,84);Bitmap image=Bitmap.createBitmap(84,84,Bitmap.Config.ARGB_8888);NativeRender.draw(view,new Canvas(image));return image;}
    @Test public void inAppBrandAndDefaultAvatarHaveNoWhiteTileInNightMode(){
        Context context=RuntimeEnvironment.getApplication();ThemePalette.appearance(context,"dark");
        for(int pass=0;pass<3;pass++)for(boolean avatar:new boolean[]{false,true}){
            ImageView icon=new ImageView(context);icon.setImageDrawable(GlassStyle.brandIcon(context));
            Bitmap image=render(avatar?AccountProfile.avatarView(context,84,"bell"):icon);int blue=0;
            for(int y=0;y<84;y++)for(int x=0;x<84;x++){int color=image.getPixel(x,y);if(Color.alpha(color)>240){assertTrue("night branding must not contain a white base",ThemePalette.luminance(color)<.65);if(Color.blue(color)>150&&Color.blue(color)>Color.red(color)+40)blue++;}}
            assertTrue("gradient blue bell stays visible on every native draw",blue>100);image.recycle();
        }
    }
    @Test public void everySurfaceVariantHasAnOpaqueCoolDarkFaceAndReadableText(){
        Context context=RuntimeEnvironment.getApplication();ThemePalette.appearance(context,"dark");ThemePalette p=ThemePalette.current();
        for(int variant=GlassStyle.NORMAL;variant<=GlassStyle.PROFILE_TILE;variant++){
            Drawable material=GlassStyle.surface(context,20,variant);material.setBounds(0,0,160,100);Bitmap image=Bitmap.createBitmap(160,100,Bitmap.Config.ARGB_8888);material.draw(new Canvas(image));
            int center=image.getPixel(80,50);assertEquals(255,Color.alpha(center));assertTrue("cards must remain dark including selected and member surfaces",ThemePalette.luminance(center)<.10);
            double contrast=(ThemePalette.luminance(p.text)+.05)/(ThemePalette.luminance(center)+.05);assertTrue("primary copy remains legible on all dark cards",contrast>7);image.recycle();
        }
        assertTrue((ThemePalette.luminance(p.muted)+.05)/(ThemePalette.luminance(p.surfaceRaised)+.05)>4.5);
    }
}
