package cn.xiaoduola.gameboost;

import android.app.Activity;
import android.graphics.Color;
import android.view.Window;
import java.util.WeakHashMap;

/** One window canvas shared by lifecycle updates and live recoloring, independent of decor wrappers. */
final class ThemeWindowMaterial {
    private static final WeakHashMap<Window,PaletteGradientDrawable> materials=new WeakHashMap<>();
    private ThemeWindowMaterial(){}
    static boolean managed(Activity activity){return materials.containsKey(activity.getWindow());}
    static void forget(Activity activity){materials.remove(activity.getWindow());}
    static void sync(Activity activity,ThemePalette palette){apply(activity,palette,true);}
    static void present(Activity activity,ThemePalette palette){apply(activity,palette,false);}
    private static void apply(Activity activity,ThemePalette palette,boolean install){
        Window window=activity.getWindow();PaletteGradientDrawable material=materials.get(window);
        if(material==null){material=new PaletteGradientDrawable(activity,0,PaletteGradientDrawable.CANVAS);materials.put(window,material);install=true;}
        material.setColors(palette.canvasColors());if(install)window.setBackgroundDrawable(material);
        window.setStatusBarColor(palette.options.gradient()?Color.TRANSPARENT:palette.bg);window.setNavigationBarColor(palette.options.gradient()?Color.TRANSPARENT:palette.bg);
    }
}
