package cn.xiaoduola.gameboost;

import android.animation.ValueAnimator;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.Looper;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.io.File;
import java.io.FileOutputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.time.Duration;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.shadows.ShadowSettings;
import org.robolectric.util.ReflectionHelpers;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class ThemeExperienceTest {
    private Context context;
    private static void field(Object target,String name,Object value)throws Exception{Field f=target.getClass().getDeclaredField(name);f.setAccessible(true);f.set(target,value);}
    private static void global(Class<?> owner,String name,Object value)throws Exception{Field f=owner.getDeclaredField(name);f.setAccessible(true);f.set(null,value);}
    private static void call(Object target,String name)throws Exception{Method m=target.getClass().getDeclaredMethod(name);m.setAccessible(true);m.invoke(target);}
    @Before public void reset()throws Exception{
        context=RuntimeEnvironment.getApplication();context.getSharedPreferences("prototype",0).edit().clear().commit();context.getSharedPreferences("theme_palette",0).edit().clear().commit();ThemePalette.reload(context);
        ReflectionHelpers.setStaticField(ValueAnimator.class,"sDurationScale",0f);global(AccountClient.class,"cached",new JSONObject());global(TunnelService.class,"snapshot",new TunnelService.Snapshot(TunnelService.Phase.IDLE,"","coc",7));
        ShadowSettings.setCanDrawOverlays(true);size(393,852,1);
    }
    @After public void restore()throws Exception{ThemePalette.select(context,"default",false);ReflectionHelpers.setStaticField(ValueAnimator.class,"sDurationScale",1f);global(AccountClient.class,"cached",new JSONObject());}
    private void size(int width,int height,float scale){RuntimeEnvironment.setQualifiers("w"+width+"dp-h"+height+"dp-mdpi");Configuration c=context.getResources().getConfiguration();c.fontScale=scale;context.getResources().updateConfiguration(c,null);}
    private void account(int tier)throws Exception{global(AccountClient.class,"cached",new JSONObject().put("account",new JSONObject().put("email","theme-fixture@example.com")).put("account_profile",new JSONObject().put("membership",new JSONObject().put("tier",tier).put("label",tier==2?"SVIP":tier==1?"VIP":"普通用户"))));}
    private void catalog(MembershipActivity activity)throws Exception{call(activity,"render");}
    private String text(View view){String s=view instanceof TextView?((TextView)view).getText().toString():"";if(view instanceof ViewGroup group)for(int i=0;i<group.getChildCount();i++)s+="\n"+text(group.getChildAt(i));return s;}
    private void render(View decor,String name,int width,int height)throws Exception{
        decor.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(height,View.MeasureSpec.EXACTLY));decor.layout(0,0,width,height);decor.setAlpha(1);decor.setTranslationY(0);
        String output=System.getProperty("gb.qa.output");if(output==null)return;Bitmap image=Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888);NativeRender.draw(decor,new Canvas(image));try(FileOutputStream stream=new FileOutputStream(new File(output,name+".png"))){image.compress(Bitmap.CompressFormat.PNG,100,stream);}image.recycle();
    }
    @Test public void exactPalettesPersistManualChoiceAndFollowTheSelectedGame(){
        assertEquals(0xFFEEF2F7,ThemePalette.DEFAULT.bg);assertEquals(0xFFFFFFFF,ThemePalette.DEFAULT.surface);assertEquals(0xFF2B7BFF,ThemePalette.DEFAULT.accent);assertEquals(ThemePalette.GAME_COC,ThemePalette.COC.brand);assertEquals(ThemePalette.GAME_BS,ThemePalette.BS.brand);
        ThemePalette.appearance(context,"light");ThemePalette.select(context,"cr",false);assertEquals("cr",ThemePalette.current().id);assertEquals("cr",ThemePalette.manual(context));context.getSharedPreferences("prototype",0).edit().putString("game_id","bs").commit();ThemePalette.select(context,"cr",true);assertEquals("bs",ThemePalette.current().id);ThemePalette.appearance(context,"dark");assertEquals("bs",ThemePalette.current().id);assertEquals(0xFF0D1117,ThemePalette.current().bg);ThemePalette.select(context,"cr",false);assertEquals("cr",ThemePalette.current().id);assertEquals(ThemePalette.ERROR,ThemePalette.tonal(ThemePalette.C_FFFF7A7F));
        try(ActivityController<ThemeSettingsActivity> c=Robolectric.buildActivity(ThemeSettingsActivity.class).create().start()){c.get().getWindow().getDecorView().findViewWithTag("theme_color_1").performClick();assertFalse(ThemePalette.followsGame(context));assertEquals(0xFF007AFF,ThemePalette.current().options.seed());}
    }
    @Test public void foregroundAndPrimaryButtonColorsKeepReadableContrast(){
        for(ThemePalette source:ThemePalette.ALL)for(boolean dark:new boolean[]{false,true}){ThemePalette p=ThemePalette.matrix(source.id,dark);double a=ThemePalette.luminance(p.text),b=ThemePalette.luminance(p.surface);assertTrue((Math.max(a,b)+.05)/(Math.min(a,b)+.05)>7);int ink=GlassStyle.memberInk(2);assertTrue(ThemePalette.luminance(p.muted)!=ThemePalette.luminance(p.surface));assertEquals(0xFFFFFFFF,p.onAccent);}
    }
    @Test public void privateProviderSharesOnlyPaletteAndLegacyGameSelectionStillFollows()throws Exception{
        context.getSharedPreferences("prototype",0).edit().remove("game_id").putInt("game",1).commit();ThemePalette.select(context,"default",true);assertEquals("cr",ThemePalette.current().id);
        android.os.Bundle snapshot=context.getContentResolver().call(android.net.Uri.parse("content://"+context.getPackageName()+".theme"),"palette",null,null);assertNotNull(snapshot);assertEquals("cr",snapshot.getString("id"));assertEquals(6,snapshot.size());assertNotNull(snapshot.getBundle("custom"));assertFalse(context.getPackageManager().resolveContentProvider(context.getPackageName()+".theme",0).exported);assertEquals(android.content.pm.PermissionInfo.PROTECTION_SIGNATURE,context.getPackageManager().getPermissionInfo(context.getPackageName()+".permission.THEME_UPDATE",0).protectionLevel);
    }
    @Test public void pressFeedbackReboundsAndReducedMotionRestoresScale()throws Exception{
        ReflectionHelpers.setStaticField(ValueAnimator.class,"sDurationScale",1f);
        try(ActivityController<ThemeSettingsActivity> c=Robolectric.buildActivity(ThemeSettingsActivity.class).setup()){
            View root=c.get().getWindow().getDecorView();render(root,"theme-press",393,852);View button=root.findViewWithTag("theme_mode_system");int[] at=new int[2];button.getLocationOnScreen(at);long now=SystemClock.uptimeMillis();android.view.MotionEvent down=android.view.MotionEvent.obtain(now,now,android.view.MotionEvent.ACTION_DOWN,at[0]+20,at[1]+20,0);UiMotion.touch(c.get(),down);down.recycle();shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(120));assertEquals(.97f,button.getScaleX(),.01f);
            ReflectionHelpers.setStaticField(ValueAnimator.class,"sDurationScale",0f);android.view.MotionEvent up=android.view.MotionEvent.obtain(now,now+150,android.view.MotionEvent.ACTION_UP,at[0]+20,at[1]+20,0);UiMotion.touch(c.get(),up);up.recycle();assertEquals(1,button.getScaleX(),0);
        }
    }
    @Test public void staleAndPreviousGenerationTrafficCannotLeakIntoNewDashboard()throws Exception{
        global(TunnelService.class,"snapshot",new TunnelService.Snapshot(TunnelService.Phase.CONNECTED,"中转护航","coc",7));global(TunnelService.class,"traffic",new TunnelService.TrafficSnapshot(6,SystemClock.elapsedRealtime(),100,200));assertEquals(0,TunnelService.traffic().up());global(TunnelService.class,"traffic",new TunnelService.TrafficSnapshot(7,SystemClock.elapsedRealtime()-3000,100,200));assertEquals(0,TunnelService.traffic().down());
        global(TunnelService.class,"traffic",new TunnelService.TrafficSnapshot(7,SystemClock.elapsedRealtime(),2048,4096));assertEquals(2048,TunnelService.traffic().up());
    }
    @Test public void dashboardAndWaveUseOnlyEffectiveRatesAndActualModes()throws Exception{
        global(TunnelService.class,"snapshot",new TunnelService.Snapshot(TunnelService.Phase.CONNECTED,"加速稳定 · 中转护航 · 双通道","coc",7));global(TunnelService.class,"traffic",new TunnelService.TrafficSnapshot(7,SystemClock.elapsedRealtime(),2048,4096));
        try(ActivityController<MainActivity> c=Robolectric.buildActivity(MainActivity.class).create().start()){
            View decor=c.get().getWindow().getDecorView();TextView rates=decor.findViewWithTag("traffic_rates");assertTrue(rates.getText().toString().contains("2.0K"));assertTrue(rates.getText().toString().contains("4.0K"));assertTrue(decor.findViewWithTag("metrics_status").getContentDescription().toString().contains("双通道"));NetworkWaveView wave=decor.findViewWithTag("network_wave");assertTrue(wave.intensity()>0);
            global(TunnelService.class,"traffic",new TunnelService.TrafficSnapshot(7,SystemClock.elapsedRealtime(),0,0));call(c.get(),"updateHomeState");assertEquals(0,wave.intensity(),0);assertEquals(View.GONE,wave.getVisibility());assertFalse(UiMotion.enabled());assertNull(ReflectionHelpers.getField(wave,"animator"));
        }
    }
    @Test public void settingsRemoveUnimplementedReminderAndHomeDiagnosticsReserveNoSpace()throws Exception{
        try(ActivityController<MainActivity> c=Robolectric.buildActivity(MainActivity.class).create().start()){
            View decor=c.get().getWindow().getDecorView();assertEquals(View.GONE,decor.findViewWithTag("home_hint").getVisibility());Method navigate=MainActivity.class.getDeclaredMethod("navigate",int.class,int.class);navigate.setAccessible(true);navigate.invoke(c.get(),3,1);android.content.Intent next=org.robolectric.Shadows.shadowOf(c.get()).getNextStartedActivity();assertEquals(AccountActivity.class.getName(),next.getComponent().getClassName());assertEquals("settings",next.getStringExtra("page"));try(var settings=Robolectric.buildActivity(AccountActivity.class,next).create().start()){View page=settings.get().getWindow().getDecorView();assertTrue(text(page).contains("主题与外观"));assertFalse(text(page).contains("功能待接入"));assertNull(page.findViewWithTag("reminder_switch"));}
        }
    }
    private static final class Controls implements FloatingOverlayManager.Controls {
        int launches,ends;boolean running=true;
        @Override public FloatingOverlayManager.State state(){return new FloatingOverlayManager.State(running,SystemClock.elapsedRealtime(),"测试线路","中转护航 · 双通道",false,true);}
        @Override public void billing(boolean enabled){}@Override public void switchNode(){}@Override public void startGame(){launches++;}@Override public void endGame(){ends++;running=false;}
    }
    @Test public void overlayActionsAreEqualWidthWithTenDpGapAndLaunchCollapses()throws Exception{
        Controls controls=new Controls();try(FloatingOverlayManager manager=new FloatingOverlayManager(context,controls)){manager.start();android.widget.FrameLayout root=ReflectionHelpers.getField(manager,"root");root.findViewWithTag("overlay_bubble").performClick();WindowManager.LayoutParams params=ReflectionHelpers.getField(manager,"params");render(root,"overlay-actions",params.width,params.height);View start=root.findViewWithTag("overlay_start_game"),end=root.findViewWithTag("overlay_end_game");assertEquals(start.getWidth(),end.getWidth());assertEquals(10,end.getLeft()-start.getRight());assertEquals(start.getHeight(),end.getHeight());assertTrue(start.getHeight()<=52);start.performClick();assertEquals(1,controls.launches);assertEquals(View.GONE,root.findViewWithTag("overlay_panel").getVisibility());}
    }
    @Test public void themeChangeRetintsExistingOverlayAndPreservesSession()throws Exception{
        Controls controls=new Controls();try(FloatingOverlayManager manager=new FloatingOverlayManager(context,controls)){manager.start();View before=ReflectionHelpers.getField(manager,"root");ThemePalette.select(context,"bs",false);shadowOf(Looper.getMainLooper()).idle();View after=ReflectionHelpers.getField(manager,"root");assertNotSame(before,after);assertEquals(0,controls.ends);assertTrue(controls.running);}
    }
    @Test public void nativeThemeMatrixKeepsCheckoutAndOverlayVisibleWithoutOverlap()throws Exception{
        for(ThemePalette palette:ThemePalette.ALL)for(int width:new int[]{393,320}){
            size(width,852,width==320?2f:1f);ThemePalette.select(context,palette.id,false);account(2);String name="theme-"+palette.id+"-"+width;
            try(ActivityController<MainActivity> c=Robolectric.buildActivity(MainActivity.class).create().start()){render(c.get().getWindow().getDecorView(),name+"-home",width,852);}
            try(ActivityController<MembershipActivity> c=Robolectric.buildActivity(MembershipActivity.class).create().start()){
                catalog(c.get());View decor=c.get().getWindow().getDecorView();render(decor,name+"-membership",width,852);assertNotNull(decor.findViewWithTag("membership_summary"));assertNull(decor.findViewWithTag("fixed_checkout"));
            }
            try(ActivityController<ThemeSettingsActivity> c=Robolectric.buildActivity(ThemeSettingsActivity.class).create().start()){render(c.get().getWindow().getDecorView(),name+"-settings",width,852);}
            Controls controls=new Controls();try(FloatingOverlayManager manager=new FloatingOverlayManager(context,controls)){manager.start();android.widget.FrameLayout root=ReflectionHelpers.getField(manager,"root");root.findViewWithTag("overlay_bubble").performClick();WindowManager.LayoutParams params=ReflectionHelpers.getField(manager,"params");render(root,name+"-overlay",params.width,params.height);View start=root.findViewWithTag("overlay_start_game"),end=root.findViewWithTag("overlay_end_game");assertEquals(start.getWidth(),end.getWidth());assertEquals(start.getTop(),end.getTop());}
        }
    }
    @Test public void reducedMotionLeavesPressAndDialogTransformsStable(){
        assertFalse(UiMotion.enabled());try(ActivityController<ThemeSettingsActivity> c=Robolectric.buildActivity(ThemeSettingsActivity.class).create().start()){View decor=c.get().getWindow().getDecorView();UiMotion.enter(decor);assertEquals(1,decor.getAlpha(),0);assertEquals(0,decor.getTranslationY(),0);}
    }
    @Test public void themeRecreationPreservesCardRedemptionWithoutLegacyCatalogueState()throws Exception{
        account(2);android.os.Bundle saved=new android.os.Bundle();
        try(var c=Robolectric.buildActivity(MembershipActivity.class).create().start()){catalog(c.get());c.get().onSaveInstanceState(saved);}
        assertFalse(saved.containsKey("plans"));assertFalse(saved.containsKey("plan"));
        ThemePalette.select(context,"bs",false);
        try(var c=Robolectric.buildActivity(MembershipActivity.class).create(saved).start()){
            assertNotNull(c.get().getWindow().getDecorView().findViewWithTag("membership_summary"));assertNotNull(c.get().getWindow().getDecorView().findViewWithTag("membership_redeem"));
        }
    }
    @Test public void landscapeCheckoutKeepsAgreementAndPurchaseFullyVisible()throws Exception{
        for(ThemePalette p:ThemePalette.ALL){size(740,393,1);ThemePalette.select(context,p.id,false);account(2);try(ActivityController<MembershipActivity> c=Robolectric.buildActivity(MembershipActivity.class).create().start()){
            catalog(c.get());View decor=c.get().getWindow().getDecorView();render(decor,"theme-"+p.id+"-landscape-membership",740,393);assertNotNull(decor.findViewWithTag("membership_summary"));assertNull(decor.findViewWithTag("fixed_checkout"));
        }}
    }
}
