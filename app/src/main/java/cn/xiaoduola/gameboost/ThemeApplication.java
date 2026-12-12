package cn.xiaoduola.gameboost;

import android.app.Activity;
import android.app.Application;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import java.util.WeakHashMap;

/** Refresh native activity trees after a palette change; the VPN service stays alive. */
public final class ThemeApplication extends Application implements Application.ActivityLifecycleCallbacks {
    private final WeakHashMap<Activity,Long> versions=new WeakHashMap<>();
    private final java.util.Set<Activity> resumed=java.util.Collections.newSetFromMap(new WeakHashMap<>());
    private final Handler main=new Handler(Looper.getMainLooper());
    private final ThemePalette.Listener paletteListener=()->main.post(()->{for(Activity a:new java.util.ArrayList<>(resumed))refresh(a);});
    private final android.content.BroadcastReceiver receiver=new android.content.BroadcastReceiver(){@Override public void onReceive(android.content.Context c,android.content.Intent i){ThemePalette.reload(ThemeApplication.this);}};
    @Override public void onCreate(){super.onCreate();LocalOperationLog.initialize(this);MessageCheckJob.restore(this);ThemePalette.initialize(this);registerActivityLifecycleCallbacks(this);ThemePalette.listen(paletteListener);if(android.os.Build.VERSION.SDK_INT>=33)registerReceiver(receiver,new android.content.IntentFilter(ThemePalette.CHANGED),getPackageName()+".permission.THEME_UPDATE",null,android.content.Context.RECEIVER_NOT_EXPORTED);else registerLegacyThemeReceiver();}
    // API 26-32 has no export flags. The signature permission accepts only our signer.
    @android.annotation.SuppressLint("UnspecifiedRegisterReceiverFlag")
    private void registerLegacyThemeReceiver(){registerReceiver(receiver,new android.content.IntentFilter(ThemePalette.CHANGED),getPackageName()+".permission.THEME_UPDATE",null);}
    @Override public void onConfigurationChanged(android.content.res.Configuration config){super.onConfigurationChanged(config);ThemePalette.reload(this);}
    static void systemBars(Activity a){
        ThemePalette palette=ThemePalette.current();if(palette.options.gradient()||ThemeWindowMaterial.managed(a))ThemeWindowMaterial.sync(a,palette);
        boolean light=!ThemePalette.current().dark;android.view.View decor=a.getWindow().getDecorView();int flags=decor.getSystemUiVisibility();int mask=android.view.View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|android.view.View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
        decor.setSystemUiVisibility(light?flags|mask:flags&~mask);
        if(android.os.Build.VERSION.SDK_INT>=30)a.getWindow().getInsetsController().setSystemBarsAppearance(light?android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS|android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS:0,android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS|android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS);
        if(android.os.Build.VERSION.SDK_INT>=29){a.getWindow().setStatusBarContrastEnforced(false);a.getWindow().setNavigationBarContrastEnforced(false);}
    }
    @Override public void onTerminate(){ThemePalette.remove(paletteListener);unregisterReceiver(receiver);super.onTerminate();}
    static void rendered(Activity a){if(a.getApplication() instanceof ThemeApplication app)app.versions.put(a,ThemePalette.revision());}
    private boolean refresh(Activity a){Long previous=versions.get(a);if(previous!=null&&previous!=ThemePalette.revision()&&!a.isFinishing()&&!a.isDestroyed()){versions.put(a,ThemePalette.revision());if(a instanceof ScStoreActivity store){systemBars(a);store.applyPalette();return false;}a.recreate();return true;}return false;}
    @Override public void onActivityCreated(Activity a,Bundle s){versions.put(a,ThemePalette.revision());ThemeWindowMaterial.forget(a);a.getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(ThemePalette.current().bg));UiMotion.prepare(a);PaletteWidgets widgets=new PaletteWidgets();a.getWindow().getDecorView().getViewTreeObserver().addOnGlobalLayoutListener(()->widgets.apply(a.getWindow().getDecorView()));}
    @Override public void onActivityResumed(Activity a){resumed.add(a);ThemePalette.reload(this);systemBars(a);if(!refresh(a))UiMotion.windowResumed(a);}
    @Override public void onActivityPaused(Activity a){resumed.remove(a);}
    @Override public void onActivityDestroyed(Activity a){ThemeWindowMaterial.forget(a);UiMotion.clear(a.getWindow().getDecorView());versions.remove(a);resumed.remove(a);}
    @Override public void onActivityStarted(Activity a){}
    @Override public void onActivityStopped(Activity a){}
    @Override public void onActivitySaveInstanceState(Activity a,Bundle b){}
}
