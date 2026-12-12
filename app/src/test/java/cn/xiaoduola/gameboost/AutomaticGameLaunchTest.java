package cn.xiaoduola.gameboost;

import android.content.Context;
import android.content.Intent;
import android.content.pm.*;
import org.json.JSONObject;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import org.robolectric.android.controller.ServiceController;
import org.robolectric.shadow.api.Shadow;
import org.robolectric.shadows.*;
import org.robolectric.util.ReflectionHelpers;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35,shadows=WarmupLifecycleTest.NativeTunnel.class)
public final class AutomaticGameLaunchTest {
    private Context context;
    private TunnelService service;
    private ServiceController<TunnelService> serviceController;
    @Before public void setup() throws Exception {
        context=RuntimeEnvironment.getApplication();
        context.getSharedPreferences("prototype",0).edit().clear().commit();
        StartupSettings.preferences(context).edit().clear().putBoolean("overlay_permission_asked",true).commit();
        ReflectionHelpers.setStaticField(AccountClient.class,"cached",new JSONObject());
        ReflectionHelpers.setStaticField(TunnelService.class,"instance",null);
        phase(TunnelService.Phase.CONNECTED);
        serviceController=Robolectric.buildService(TunnelService.class).create(); service=serviceController.get();
        ReflectionHelpers.setField(service,"game",GameCatalog.ALL[0]);
        ReflectionHelpers.setField(service,"route",WarmupLifecycleTest.route());
        ReflectionHelpers.setField(service,"started",true);
        ReflectionHelpers.setField(service,"kcpWasReady",true);
        ReflectionHelpers.setField(service,"autoLaunchPending",true);
        ReflectionHelpers.setField(service,"kcp",Shadow.newInstanceOf(KcpTunnel.class));
        WarmupLifecycleTest.NativeTunnel.ready=false; WarmupLifecycleTest.NativeTunnel.closed=false;
        PackageInfo info=new PackageInfo(); info.packageName=GameCatalog.ALL[0].packageName;
        info.applicationInfo=new ApplicationInfo(); info.applicationInfo.packageName=info.packageName; info.applicationInfo.enabled=true;
        shadowOf(context.getPackageManager()).installPackage(info);
        ResolveInfo launch=new ResolveInfo(); launch.activityInfo=new ActivityInfo();
        launch.activityInfo.packageName=info.packageName; launch.activityInfo.name=info.packageName+".MainActivity";
        launch.activityInfo.enabled=true; launch.activityInfo.exported=true;
        shadowOf(context.getPackageManager()).addResolveInfoForIntent(new Intent(Intent.ACTION_MAIN)
                .addCategory(Intent.CATEGORY_LAUNCHER).setPackage(info.packageName),launch);
    }
    private void phase(TunnelService.Phase value) {
        ReflectionHelpers.setStaticField(TunnelService.class,"snapshot",new TunnelService.Snapshot(value,"test","coc",81));
    }
    private void auto(MainActivity activity) { ReflectionHelpers.callInstanceMethod(activity,"maybeAutomaticallyOpenGame"); }
    private void assertGame(Intent launch) {
        assertNotNull(launch); assertEquals(GameCatalog.ALL[0].packageName,launch.getComponent().getPackageName());
    }
    @After public void cleanup() throws Exception {
        TunnelService.disconnect(context);
        long deadline=System.nanoTime()+java.util.concurrent.TimeUnit.SECONDS.toNanos(3);
        while (!ReflectionHelpers.<Boolean>getField(service,"localClosed") && System.nanoTime()<deadline) {
            shadowOf(android.os.Looper.getMainLooper()).idle(); Thread.sleep(5);
        }
        assertTrue(ReflectionHelpers.<Boolean>getField(service,"localClosed"));
        serviceController.destroy();
        phase(TunnelService.Phase.IDLE);
    }
    @Test public void launchesOnlyAfterReadyAndNeverAgainOnRefreshRecoveryOrActivityRecreation() {
        phase(TunnelService.Phase.WARMING_UP);
        try (var activity=Robolectric.buildActivity(MainActivity.class).setup()) {
            MainActivity main=activity.get(); WarmupLifecycleTest.NativeTunnel.ready=true;
            auto(main); assertNull(shadowOf(main).getNextStartedActivity());
            phase(TunnelService.Phase.CONNECTED); auto(main);
            assertGame(shadowOf(main).getNextStartedActivity());
            assertFalse(ReflectionHelpers.<Boolean>getField(service,"autoLaunchPending"));
            for (int i=0;i<4;i++) auto(main);
            assertNull(shadowOf(main).getNextStartedActivity());
            WarmupLifecycleTest.NativeTunnel.ready=false; auto(main);
            WarmupLifecycleTest.NativeTunnel.ready=true; auto(main);
            assertNull(shadowOf(main).getNextStartedActivity());
        }
        try (var replacement=Robolectric.buildActivity(MainActivity.class).setup()) {
            auto(replacement.get()); assertNull(shadowOf(replacement.get()).getNextStartedActivity());
        }
    }
    @Test public void disabledSettingKeepsManualGameActionAvailable() {
        StartupSettings.setAutoLaunchGame(context,false);
        try (var activity=Robolectric.buildActivity(MainActivity.class).setup()) {
            WarmupLifecycleTest.NativeTunnel.ready=true; auto(activity.get());
            assertNull(shadowOf(activity.get()).getNextStartedActivity());
            activity.get().getWindow().getDecorView().findViewWithTag("game_action").performClick();
            assertGame(shadowOf(activity.get()).getNextStartedActivity());
        }
    }
    @Test public void cancellationDuringPermissionGuideRejectsLateAutomaticLaunch() {
        StartupSettings.preferences(context).edit().putBoolean("overlay_permission_asked",false).commit();
        ShadowSettings.setCanDrawOverlays(false);
        try (var activity=Robolectric.buildActivity(MainActivity.class).setup()) {
            WarmupLifecycleTest.NativeTunnel.ready=true; auto(activity.get());
            var guide=ShadowAlertDialog.getLatestAlertDialog(); assertNotNull(guide);
            assertNull(shadowOf(activity.get()).getNextStartedActivity());
            TunnelService.disconnect(context);
            guide.getButton(android.app.AlertDialog.BUTTON_NEGATIVE).performClick();
            shadowOf(android.os.Looper.getMainLooper()).idle();
            assertNull(shadowOf(activity.get()).getNextStartedActivity());
            assertFalse(ReflectionHelpers.<Boolean>getField(service,"autoLaunchPending"));
        }
    }
    @Test public void disablingWhilePermissionGuideIsOpenPreventsLaunchWithoutStoppingTunnel() {
        StartupSettings.preferences(context).edit().putBoolean("overlay_permission_asked",false).commit();
        ShadowSettings.setCanDrawOverlays(false);
        try (var activity=Robolectric.buildActivity(MainActivity.class).setup()) {
            WarmupLifecycleTest.NativeTunnel.ready=true; auto(activity.get());
            StartupSettings.setAutoLaunchGame(context,false);
            ShadowAlertDialog.getLatestAlertDialog().getButton(android.app.AlertDialog.BUTTON_NEGATIVE).performClick();
            shadowOf(android.os.Looper.getMainLooper()).idle();
            assertNull(shadowOf(activity.get()).getNextStartedActivity());
            assertTrue(TunnelService.status().connectedTo(GameCatalog.ALL[0]));
            assertFalse(ReflectionHelpers.<Boolean>getField(service,"autoLaunchPending"));
        }
    }
    @Test public void backgroundPageDefersLaunchUntilForegroundResume() {
        try (var activity=Robolectric.buildActivity(MainActivity.class).setup()) {
            activity.pause(); WarmupLifecycleTest.NativeTunnel.ready=true;
            auto(activity.get()); assertNull(shadowOf(activity.get()).getNextStartedActivity());
            activity.resume(); auto(activity.get()); assertGame(shadowOf(activity.get()).getNextStartedActivity());
        }
    }
    @Test public void claimReleaseProtectsRotationAndIgnoresStaleOwnerOrGeneration() {
        WarmupLifecycleTest.NativeTunnel.ready=true;
        Object oldOwner=new Object(),newOwner=new Object();
        assertTrue(TunnelService.claimAutomaticGameLaunch(context,GameCatalog.ALL[0],81,oldOwner));
        assertFalse(TunnelService.claimAutomaticGameLaunch(context,GameCatalog.ALL[0],81,newOwner));
        TunnelService.releaseAutomaticGameLaunch(oldOwner,81,false);
        assertTrue(TunnelService.claimAutomaticGameLaunch(context,GameCatalog.ALL[0],81,newOwner));
        TunnelService.releaseAutomaticGameLaunch(oldOwner,81,true);
        TunnelService.releaseAutomaticGameLaunch(newOwner,80,true);
        assertSame(newOwner,ReflectionHelpers.getField(service,"autoLaunchOwner"));
        assertTrue(ReflectionHelpers.<Boolean>getField(service,"autoLaunchPending"));
        TunnelService.releaseAutomaticGameLaunch(newOwner,81,true);
        assertFalse(ReflectionHelpers.<Boolean>getField(service,"autoLaunchPending"));
    }
    @Test public void pathLossDuringPermissionGuideDefersLaunchUntilPathRecovers() {
        StartupSettings.preferences(context).edit().putBoolean("overlay_permission_asked",false).commit();
        ShadowSettings.setCanDrawOverlays(false);
        try (var activity=Robolectric.buildActivity(MainActivity.class).setup()) {
            WarmupLifecycleTest.NativeTunnel.ready=true; auto(activity.get());
            WarmupLifecycleTest.NativeTunnel.ready=false;
            ShadowAlertDialog.getLatestAlertDialog().getButton(android.app.AlertDialog.BUTTON_NEGATIVE).performClick();
            shadowOf(android.os.Looper.getMainLooper()).idle();
            assertNull(shadowOf(activity.get()).getNextStartedActivity());
            assertTrue(ReflectionHelpers.<Boolean>getField(service,"autoLaunchPending"));
            WarmupLifecycleTest.NativeTunnel.ready=true; auto(activity.get());
            assertGame(shadowOf(activity.get()).getNextStartedActivity());
        }
    }
}
