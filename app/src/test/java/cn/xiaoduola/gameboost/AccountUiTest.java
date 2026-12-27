package cn.xiaoduola.gameboost;

import android.app.AlertDialog;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.provider.Settings;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Switch;
import android.widget.TextView;
import java.io.File;
import java.io.FileOutputStream;
import org.json.JSONObject;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowAlertDialog;
import org.robolectric.shadows.ShadowSettings;
import org.robolectric.RobolectricTestRunner;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class AccountUiTest{
    private final java.util.List<ActivityController<? extends ClientActivity>> navigationWindows=new java.util.ArrayList<>();
    private AccountActivity follow(AccountActivity parent){Intent next=shadowOf(parent).getNextStartedActivity();assertNotNull(next);assertEquals(AccountActivity.class.getName(),next.getComponent().getClassName());ActivityController<AccountActivity> child=Robolectric.buildActivity(AccountActivity.class,next).create().start().visible();navigationWindows.add(child);return child.get();}
    private DeviceNameActivity followName(AccountActivity parent){Intent next=shadowOf(parent).getNextStartedActivity();assertNotNull(next);assertEquals(DeviceNameActivity.class.getName(),next.getComponent().getClassName());var child=Robolectric.buildActivity(DeviceNameActivity.class,next).create().start().visible();navigationWindows.add(child);return child.get();}
    @org.junit.After public void closeNavigationWindows(){for(int i=navigationWindows.size()-1;i>=0;i--)navigationWindows.get(i).close();navigationWindows.clear();}
    @Before public void reset()throws Exception{java.lang.reflect.Field f=AccountClient.class.getDeclaredField("cached");f.setAccessible(true);f.set(null,new JSONObject());RuntimeEnvironment.getApplication().getSharedPreferences("prototype",0).edit().clear().commit();RuntimeEnvironment.setQualifiers("w393dp-h852dp-mdpi");Configuration config=RuntimeEnvironment.getApplication().getResources().getConfiguration();config.fontScale=1f;RuntimeEnvironment.getApplication().getResources().updateConfiguration(config,null);}
    private String texts(View v){String r=v instanceof TextView?((TextView)v).getText().toString()+"\n":"";if(v instanceof ViewGroup)for(int i=0;i<((ViewGroup)v).getChildCount();i++)r+=texts(((ViewGroup)v).getChildAt(i));return r;}
    private TextView find(View v,String value){if(v instanceof TextView&&((TextView)v).getText().toString().equals(value))return(TextView)v;if(v instanceof ViewGroup)for(int i=0;i<((ViewGroup)v).getChildCount();i++){TextView found=find(((ViewGroup)v).getChildAt(i),value);if(found!=null)return found;}return null;}
    private void assertSecretsNotSaved(View v){if(v instanceof EditText)assertFalse(v.isSaveEnabled());if(v instanceof ViewGroup)for(int i=0;i<((ViewGroup)v).getChildCount();i++)assertSecretsNotSaved(((ViewGroup)v).getChildAt(i));}
    @Test public void emailLoginAndRegistrationHaveNoPairingInputs(){try(ActivityController<AccountActivity> c=Robolectric.buildActivity(AccountActivity.class).setup()){View decor=c.get().getWindow().getDecorView();assertTrue(texts(decor).contains("邮箱登录"));assertSecretsNotSaved(decor);find(decor,"立即注册").performClick();decor=follow(c.get()).getWindow().getDecorView();String copy=texts(decor);assertTrue(copy.contains("邮箱验证码"));assertTrue(copy.contains("注册并登录"));assertFalse(copy.contains("平台地址"));assertSecretsNotSaved(decor);}}
    @Test public void routeAndMemberPagesRequireEmailAccountWithoutDemoPlans(){try(ActivityController<RoutesActivity> c=Robolectric.buildActivity(RoutesActivity.class).setup()){String copy=texts(c.get().getWindow().getDecorView());assertTrue(copy.contains("先登录"));assertFalse(copy.contains("配对码"));}try(ActivityController<MembershipActivity> c=Robolectric.buildActivity(MembershipActivity.class).setup()){String copy=texts(c.get().getWindow().getDecorView());assertTrue(copy.contains("登录后查看会员状态"));assertFalse(copy.contains("12元"));}}
    @Test public void homeRoutePreservesExactFlagName(){
        RuntimeEnvironment.getApplication().getSharedPreferences("prototype",0).edit().putString("forwarding_route_name","🇯🇵 自定义线路 VIP").commit();
        try(ActivityController<MainActivity> c=Robolectric.buildActivity(MainActivity.class).setup()){View selector=c.get().getWindow().getDecorView().findViewWithTag("home_route_selector");assertTrue(texts(selector).contains("自定义线路 VIP"));assertEquals("JP",FlagView.country("🇯🇵 自定义线路 VIP"));assertEquals("🇯🇵 自定义线路 VIP",c.get().getSharedPreferences("prototype",0).getString("forwarding_route_name",""));}
    }

    @Test public void philippinesFlagRefreshesForSelectedRouteWithUnchangedName() throws Exception {
        assertEquals("PH", FlagView.country("菲律宾"));
        assertEquals("PH", FlagView.country("🇵🇭 自定义线路"));
        try (ActivityController<MainActivity> controller = Robolectric.buildActivity(MainActivity.class).create().start()) {
            MainActivity activity = controller.get();
            JSONObject node = new JSONObject().put("id", "landing").put("name", "🇭🇰 自定义线路");
            AccountClient.select(activity, node);
            java.lang.reflect.Method update = MainActivity.class.getDeclaredMethod("updateHomeState");
            update.setAccessible(true);
            update.invoke(activity);
            ViewGroup selector = activity.getWindow().getDecorView().findViewWithTag("home_route_selector");
            FlagView icon = (FlagView) selector.getChildAt(0);
            assertEquals("线路国旗 HK", icon.getContentDescription());

            try (RouteSheet sheet = new RouteSheet(activity, () -> {})) {
                sheet.render(new org.json.JSONArray().put(node.put("name", "🇵🇭 自定义线路")));
            }
            update.invoke(activity);
            assertSame(icon, selector.getChildAt(0));
            assertEquals("线路国旗 PH", icon.getContentDescription());
            assertTrue(texts(selector).contains("自定义线路"));
            assertEquals("landing", AccountClient.selected(activity));

            // Verify the native flag is drawn, including on devices without a flag emoji font.
            icon.layout(0, 0, 36, 36);
            Bitmap flag = Bitmap.createBitmap(36, 36, Bitmap.Config.ARGB_8888);
            icon.draw(new Canvas(flag));
            assertEquals(0xFF0038A8, flag.getPixel(25, 8));
            assertEquals(0xFFCE1126, flag.getPixel(25, 27));
            assertEquals(0xFFFFFFFF, flag.getPixel(12, 18));
        }
    }

    @Test public void configuredCountryFlagsRenderOfflineForEveryIsoCountry() {
        FlagView icon = new FlagView(RuntimeEnvironment.getApplication());
        icon.layout(0, 0, 36, 36);
        Bitmap unknown = Bitmap.createBitmap(36, 36, Bitmap.Config.ARGB_8888);
        icon.setRoute("🇿🇿 测试线路");
        icon.draw(new Canvas(unknown));

        Bitmap rendered = Bitmap.createBitmap(36, 36, Bitmap.Config.ARGB_8888);
        for (String country : java.util.Locale.getISOCountries()) {
            String prefix = new String(country.chars().map(letter -> 0x1f1e6 + letter - 'A').toArray(), 0, 2);
            icon.setRoute(prefix + " 测试线路");
            assertEquals("线路国旗 " + country, icon.getContentDescription());
            rendered.eraseColor(android.graphics.Color.TRANSPARENT);
            icon.draw(new Canvas(rendered));
            assertFalse(country + " fell back to the globe", rendered.sameAs(unknown));
        }

        icon.setRoute("普通线路");
        rendered.eraseColor(android.graphics.Color.TRANSPARENT);
        icon.draw(new Canvas(rendered));
        assertTrue(rendered.sameAs(unknown));
    }

    @Test public void loginAndRegisterRenderAtNarrowWidthAndLargeFont()throws Exception{
        for(int width:new int[]{320,393})for(float scale:new float[]{1f,2f}){
            RuntimeEnvironment.setQualifiers("w"+width+"dp-h852dp-mdpi");Configuration config=RuntimeEnvironment.getApplication().getResources().getConfiguration();config.fontScale=scale;RuntimeEnvironment.getApplication().getResources().updateConfiguration(config,null);
            try(ActivityController<AccountActivity> c=Robolectric.buildActivity(AccountActivity.class).setup()){
                View decor=c.get().getWindow().getDecorView();assertTrue(texts(decor).contains("邮箱登录"));find(decor,"立即注册").performClick();decor=follow(c.get()).getWindow().getDecorView();decor.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(852,View.MeasureSpec.EXACTLY));decor.layout(0,0,width,852);
                assertNotNull(find(decor,"注册并登录"));String output=System.getProperty("gb.qa.output");if(output!=null){File dir=new File(output);dir.mkdirs();Bitmap image=Bitmap.createBitmap(width,852,Bitmap.Config.ARGB_8888);NativeRender.draw(decor,new Canvas(image));try(FileOutputStream out=new FileOutputStream(new File(dir,"register-"+width+"-"+scale+".png"))){image.compress(Bitmap.CompressFormat.PNG,100,out);}image.recycle();}
            }
        }
    }
    private void seedProfile()throws Exception{
        JSONObject state=new JSONObject("{\"account\":{\"email\":\"demo@example.com\"},\"account_device_id\":\"local\",\"account_profile\":{\"profile\":{\"nickname\":\"测试玩家\",\"avatar\":\"wave\"},\"max_devices\":5,\"devices\":[{\"id\":\"local\",\"name\":\"我的手机\",\"enabled\":1},{\"id\":\"other\",\"name\":\"Android 设备\",\"enabled\":1},{\"id\":\"old\",\"name\":\"旧设备\",\"enabled\":0}]}}");
        java.lang.reflect.Field cached=AccountClient.class.getDeclaredField("cached");cached.setAccessible(true);cached.set(null,state);
    }
    @Test public void settingsMovesAccountMaintenanceIntoSeparateGroups()throws Exception{
        seedProfile();Intent intent=new Intent(RuntimeEnvironment.getApplication(),AccountActivity.class).putExtra("page","settings");
        try(ActivityController<AccountActivity> controller=Robolectric.buildActivity(AccountActivity.class,intent).setup()){
            View decor=controller.get().getWindow().getDecorView();String copy=texts(decor);
            assertTrue(copy.contains("账号与安全"));assertTrue(copy.contains("设备与连接修复"));assertFalse(copy.contains("重建本机设备身份"));
            View row=find(decor,"设备与连接修复");((View)row.getParent().getParent()).performClick();
            AccountActivity child=follow(controller.get());assertTrue(texts(child.getWindow().getDecorView()).contains("重新登记本机设备"));assertFalse(texts(child.getWindow().getDecorView()).contains("迁移原配对设备"));
            child.onBackPressed();assertTrue(child.isFinishing());assertTrue(texts(decor).contains("账号与安全"));
        }
    }
    @Test public void startupSettingsPersistsExplicitConnectionChoices() throws Exception {
        seedProfile();
        StartupSettings.preferences(RuntimeEnvironment.getApplication()).edit().clear().commit();
        TunnelService.setGoogleBillingEnabled(RuntimeEnvironment.getApplication(),false);
        Intent intent=new Intent(RuntimeEnvironment.getApplication(),AccountActivity.class).putExtra("page","settings");
        try(ActivityController<AccountActivity> controller=Robolectric.buildActivity(AccountActivity.class,intent).setup()) {
            AccountActivity activity=controller.get();
            View decor=activity.getWindow().getDecorView();
            View row=find(decor,"启动设置");
            assertNotNull(row);
            ((View)row.getParent().getParent()).performClick();
            AccountActivity child=follow(activity);decor=child.getWindow().getDecorView();
            Switch toggle=decor.findViewWithTag("dual_network_switch");
            assertNotNull(toggle);
            assertTrue(toggle.isChecked());
            assertTrue(toggle.getContentDescription().toString().contains("移动数据用量"));
            Switch auto=decor.findViewWithTag("auto_launch_game_switch");
            assertNotNull(auto); assertTrue(auto.isChecked());
            auto.setChecked(false); assertFalse(StartupSettings.autoLaunchGame(activity));
            Switch overlay=decor.findViewWithTag("floating_overlay_switch");
            assertTrue(overlay.isChecked());
            assertNotNull(find(decor,"游戏悬浮窗（推荐开启）"));
            overlay.setChecked(false);
            assertFalse(StartupSettings.floatingOverlay(activity));
            Switch google=decor.findViewWithTag("google_billing_switch");
            assertNotNull(google);
            assertFalse(google.isChecked());
            assertTrue(google.getContentDescription().toString().contains("获取谷歌商店数据"));
            google.setChecked(true);
            assertTrue(StartupSettings.googleBilling(activity));
            toggle.setChecked(false);
            assertFalse(StartupSettings.dualNetwork(activity));
            child.onBackPressed();assertTrue(child.isFinishing());decor=activity.getWindow().getDecorView();
            assertTrue(texts(decor).contains("账号与安全"));
            row=find(decor,"启动设置");
            ((View)row.getParent().getParent()).performClick();decor=follow(activity).getWindow().getDecorView();
            assertFalse(((Switch)decor.findViewWithTag("dual_network_switch")).isChecked());
            assertFalse(((Switch)decor.findViewWithTag("auto_launch_game_switch")).isChecked());
            assertFalse(((Switch)decor.findViewWithTag("floating_overlay_switch")).isChecked());
            assertTrue(((Switch)decor.findViewWithTag("google_billing_switch")).isChecked());
        }
    }
    @Test public void reEnablingOverlayOffersSystemPermissionAfterPreviousSkip() throws Exception {
        seedProfile();
        var context=RuntimeEnvironment.getApplication();
        StartupSettings.preferences(context).edit().putBoolean("overlay_permission_asked",true).commit();
        StartupSettings.setFloatingOverlay(context,false);
        ShadowSettings.setCanDrawOverlays(false);
        Intent intent=new Intent(context,AccountActivity.class).putExtra("page","startup");
        try (var controller=Robolectric.buildActivity(AccountActivity.class,intent).setup()) {
            AccountActivity activity=controller.get();
            Switch toggle=activity.getWindow().getDecorView().findViewWithTag("floating_overlay_switch");
            assertFalse(toggle.isChecked());
            toggle.setChecked(true);
            assertTrue(StartupSettings.floatingOverlay(context));
            AlertDialog guide=ShadowAlertDialog.getLatestAlertDialog();
            assertTrue(guide.isShowing());
            guide.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
            shadowOf(android.os.Looper.getMainLooper()).idle();
            var request=shadowOf(activity).getNextStartedActivityForResult();
            assertEquals(OverlayPermissionGuide.OVERLAY_REQUEST,request.requestCode);
            assertEquals(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,request.intent.getAction());
            ShadowSettings.setCanDrawOverlays(true);
            activity.onActivityResult(request.requestCode,0,null);
            assertTrue(toggle.isChecked());
        }
    }
    @Test public void kcpLeaseAcceptsOnlyMatchingAddressAndAuthenticatedKey() throws Exception {
        JSONObject config=new JSONObject().put("name","测试线路").put("endpoint","node.example.com:51830")
                .put("transport","kcp").put("address","10.78.0.2/32").put("dns","1.1.1.1")
                .put("expires_at",System.currentTimeMillis()/1000.0+60)
                .put("supported_games",new org.json.JSONArray().put(new JSONObject().put("id","coc")
                        .put("package_name","com.supercell.clashofclans")))
                .put("kcp",new JSONObject().put("lease_id","1".repeat(32)).put("key","a".repeat(64)).put("mtu",1280));
        GameCatalog.Game game=GameCatalog.ALL[0];
        DeviceClient.Route route=new DeviceClient.Route(config,game);
        assertEquals("10.78.0.2",route.ipv4());
        assertEquals(51830,route.port);
        config.put("address","10.77.0.2/32");
        try { new DeviceClient.Route(config,game); fail("Legacy IP range accepted for KCP"); }
        catch (IllegalStateException expected) { }
        config.put("address","10.78.0.2/32").getJSONObject("kcp").put("key","bad");
        try { new DeviceClient.Route(config,game); fail("Malformed KCP key accepted"); }
        catch (IllegalStateException expected) { }
    }
    @Test public void startupSwitchesRenderAtNarrowWidthAndLargeFont() throws Exception {
        seedProfile();
        for (int width:new int[]{320,393}) {
            RuntimeEnvironment.setQualifiers("w"+width+"dp-h852dp-mdpi");
            Configuration config=RuntimeEnvironment.getApplication().getResources().getConfiguration();
            config.fontScale=width==320?2f:1f;
            RuntimeEnvironment.getApplication().getResources().updateConfiguration(config,null);
            Intent intent=new Intent(RuntimeEnvironment.getApplication(),AccountActivity.class).putExtra("page","settings");
            try (ActivityController<AccountActivity> c=Robolectric.buildActivity(AccountActivity.class,intent).setup()) {
                View decor=c.get().getWindow().getDecorView();
                View title=find(decor,"启动设置");((View)title.getParent().getParent()).performClick();decor=follow(c.get()).getWindow().getDecorView();
                decor.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(852,View.MeasureSpec.EXACTLY));
                decor.layout(0,0,width,852);
                Switch auto=decor.findViewWithTag("auto_launch_game_switch");
                assertNotNull(auto);assertTrue(auto.getWidth()>0);
                assertTrue(auto.getContentDescription().toString().contains("就绪后"));
                Switch overlay=decor.findViewWithTag("floating_overlay_switch");
                assertNotNull(overlay);assertTrue(overlay.getWidth()>0);
                for (Switch toggle:new Switch[]{auto,overlay}) {
                    ViewGroup row=(ViewGroup)toggle.getParent();
                    assertTrue("switch must not overlap its label",row.getChildAt(0).getRight()<=toggle.getLeft());
                }
                String output=System.getProperty("gb.qa.output");
                if (output!=null) {
                    Bitmap image=Bitmap.createBitmap(width,852,Bitmap.Config.ARGB_8888);NativeRender.draw(decor,new Canvas(image));
                    try (FileOutputStream out=new FileOutputStream(new File(output,"startup-settings-"+width+".png"))) {
                        image.compress(Bitmap.CompressFormat.PNG,100,out);
                    } finally { image.recycle(); }
                }
            }
        }
    }
    @Test public void enrolledIdentityIsRetainedAndObsoleteCredentialsAreRemoved() throws Exception {
        JSONObject store=new JSONObject().put("credential","test").put("platform_url","https://example.com");
        String identity=DeviceIdentity.prepare(store);
        store.put("account_device_id","local").put("private_key","discarded");
        assertTrue(DeviceIdentity.requiresCleanup(store));
        assertEquals(identity,DeviceIdentity.prepare(store));
        assertEquals("local",store.getString("account_device_id"));
        assertFalse(DeviceIdentity.requiresCleanup(store));
        DeviceIdentity.replace(store);
        assertNotEquals(identity,store.getString("public_key"));
    }
    @Test public void profileAvatarChoicePreservesNicknameDraftAndBackAsksBeforeDiscarding()throws Exception{
        seedProfile();Intent intent=new Intent(RuntimeEnvironment.getApplication(),AccountActivity.class).putExtra("page","profile");
        try(ActivityController<AccountActivity> controller=Robolectric.buildActivity(AccountActivity.class,intent).setup()){
            AccountActivity activity=controller.get();java.lang.reflect.Field field=AccountActivity.class.getDeclaredField("nicknameInput");field.setAccessible(true);
            ((EditText)field.get(activity)).setText("新昵称");
            java.lang.reflect.Method capture=AccountActivity.class.getDeclaredMethod("captureProfileDraft");capture.setAccessible(true);capture.invoke(activity);
            java.lang.reflect.Method render=AccountActivity.class.getDeclaredMethod("profileEditor");render.setAccessible(true);render.invoke(activity);
            assertEquals("新昵称",((EditText)field.get(activity)).getText().toString());
            activity.onBackPressed();assertFalse(activity.isFinishing());
            assertEquals("放弃资料修改？",shadowOf(org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog()).getTitle());
            assertTrue(texts(activity.getWindow().getDecorView()).contains("dem***@example.com"));
        }
    }
    @Test public void deviceGridUsesActualLimitAndOnlyShowsActiveDevices()throws Exception{
        seedProfile();Intent intent=new Intent(RuntimeEnvironment.getApplication(),AccountActivity.class).putExtra("page","settings");
        try(ActivityController<AccountActivity> controller=Robolectric.buildActivity(AccountActivity.class,intent).setup()){
            AccountActivity activity=controller.get();LinearLayout list=new LinearLayout(activity);
            java.lang.reflect.Method render=AccountActivity.class.getDeclaredMethod("renderDevices",LinearLayout.class,JSONObject.class);render.setAccessible(true);
            render.invoke(activity,list,AccountClient.state(activity).getJSONObject("account_profile"));
            String copy=texts(list);assertEquals("已关联 2 / 5 台设备",((ViewGroup)list).getChildAt(0).getContentDescription());assertFalse(copy.contains("旧设备"));
            View tile=list.findViewWithTag("device_tile_local");assertNotNull(tile);tile.performClick();DeviceNameActivity editor=followName(activity);
            assertTrue(texts(editor.getWindow().getDecorView()).contains("修改设备名称"));
            assertNotNull(editor.root.findViewWithTag("device_name_input"));
        }
    }
    @Test public void deviceDetailsShowAutomaticTypeAndKeepModelVisibleAfterRename() throws Exception {
        seedProfile();
        Intent intent = new Intent(RuntimeEnvironment.getApplication(), AccountActivity.class).putExtra("page", "settings");
        try (ActivityController<AccountActivity> controller = Robolectric.buildActivity(AccountActivity.class, intent).setup()) {
            AccountActivity activity = controller.get();
            LinearLayout list = new LinearLayout(activity);
            JSONObject profile = AccountClient.state(activity).getJSONObject("account_profile");
            profile.getJSONArray("devices").getJSONObject(0)
                    .put("name", "主力机").put("custom_name", "主力机")
                    .put("model", "小米 9").put("device_type", "android_phone");
            java.lang.reflect.Method render = AccountActivity.class.getDeclaredMethod("renderDevices", LinearLayout.class, JSONObject.class);
            render.setAccessible(true);
            JSONObject current=AccountClient.state(activity);current.put("account_profile",profile);org.robolectric.util.ReflectionHelpers.setStaticField(AccountClient.class,"cached",current);
            render.invoke(activity, list, profile);
            assertNotNull(find(list, "主力机 · 当前设备"));
            java.lang.reflect.Method legacy=AccountActivity.class.getDeclaredMethod("deviceDetail",JSONObject.class);legacy.setAccessible(true);legacy.invoke(activity,profile.getJSONArray("devices").getJSONObject(0));
            View detail = activity.getWindow().getDecorView();
            assertNotNull(find(detail, "Android 手机"));
            assertNotNull(find(detail, "系统型号"));
            assertNotNull(find(detail, "小米 9"));
            detail.findViewWithTag("device_name_edit").performClick();
            android.app.AlertDialog dialog = org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog();
            assertEquals("修改设备名称", shadowOf(dialog).getTitle());
            assertEquals("恢复默认", dialog.getButton(android.app.AlertDialog.BUTTON_NEUTRAL).getText());
            dialog.getButton(android.app.AlertDialog.BUTTON_NEGATIVE).performClick();
            assertNotNull(find(detail, "主力机"));
        }
    }
    @Test public void profileDoesNotExposePreviousAccountWhenLoggedOut()throws Exception{
        seedProfile();assertEquals("测试玩家",AccountProfile.nickname(RuntimeEnvironment.getApplication()));
        JSONObject state=AccountClient.state(RuntimeEnvironment.getApplication());state.remove("account");
        java.lang.reflect.Field cached=AccountClient.class.getDeclaredField("cached");cached.setAccessible(true);cached.set(null,state);
        assertEquals("游戏玩家",AccountProfile.nickname(RuntimeEnvironment.getApplication()));assertEquals("bell",AccountProfile.avatar(RuntimeEnvironment.getApplication()));
    }
    @Test public void switchingAccountsDropsOldProfileDraftAndOldPickerResult()throws Exception{
        seedProfile();Intent intent=new Intent(RuntimeEnvironment.getApplication(),AccountActivity.class).putExtra("page","profile");
        try(ActivityController<AccountActivity> controller=Robolectric.buildActivity(AccountActivity.class,intent).setup()){
            AccountActivity activity=controller.get();java.lang.reflect.Field input=AccountActivity.class.getDeclaredField("nicknameInput");input.setAccessible(true);
            ((EditText)input.get(activity)).setText("账号A未保存的昵称");
            java.lang.reflect.Field draftAvatar=AccountActivity.class.getDeclaredField("draftAvatar");draftAvatar.setAccessible(true);draftAvatar.set(activity,"mountain");
            java.lang.reflect.Field pickerOwner=AccountActivity.class.getDeclaredField("pickerOwner");pickerOwner.setAccessible(true);pickerOwner.set(activity,"demo@example.com");
            JSONObject next=new JSONObject("{\"account\":{\"email\":\"second@example.com\"},\"account_profile\":{\"profile\":{\"nickname\":\"账号B\",\"avatar\":\"bell\"}}}");
            java.lang.reflect.Field cached=AccountClient.class.getDeclaredField("cached");cached.setAccessible(true);cached.set(null,next);
            java.lang.reflect.Method render=AccountActivity.class.getDeclaredMethod("profileEditor");render.setAccessible(true);render.invoke(activity);
            assertEquals("账号B",((EditText)input.get(activity)).getText().toString());assertEquals("bell",draftAvatar.get(activity));
            assertFalse(texts(activity.getWindow().getDecorView()).contains("账号A未保存的昵称"));
            // Even a delayed successful picker result from A must not start reading a URI for B.
            pickerOwner.set(activity,"demo@example.com");
            activity.onActivityResult(41,AccountActivity.RESULT_OK,new Intent().setData(android.net.Uri.parse("content://invalid/old-avatar")));
            assertFalse(activity.busy);assertEquals("bell",draftAvatar.get(activity));
            cached.set(null,new JSONObject());render.invoke(activity);
            assertTrue(texts(activity.getWindow().getDecorView()).contains("邮箱登录"));assertEquals("bell",draftAvatar.get(activity));
        }
    }
    @Test public void cancellingLocalDeviceRemovalPreservesIdentityAndExplainsReplacement()throws Exception{
        seedProfile();Intent intent=new Intent(RuntimeEnvironment.getApplication(),AccountActivity.class).putExtra("page","settings");
        try(ActivityController<AccountActivity> controller=Robolectric.buildActivity(AccountActivity.class,intent).setup()){
            AccountActivity activity=controller.get();JSONObject device=AccountClient.state(activity).getJSONObject("account_profile").getJSONArray("devices").getJSONObject(0);
            java.lang.reflect.Method detail=AccountActivity.class.getDeclaredMethod("deviceDetail",JSONObject.class);detail.setAccessible(true);detail.invoke(activity,device);
            find(activity.getWindow().getDecorView(),"移除此设备").performClick();
            android.app.AlertDialog dialog=org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog();
            assertTrue(shadowOf(dialog).getMessage().toString().contains("生成新的本机身份"));
            dialog.getButton(android.content.DialogInterface.BUTTON_NEGATIVE).performClick();
            assertEquals("local",AccountClient.state(activity).getString("account_device_id"));assertTrue(AccountClient.logged(activity));assertFalse(activity.busy);
        }
    }
    private void snapshot(ClientActivity activity,String name,int width)throws Exception{
        View decor=activity.getWindow().getDecorView();decor.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(852,View.MeasureSpec.EXACTLY));decor.layout(0,0,width,852);
        String output=System.getProperty("gb.qa.output");if(output==null)return;
        File directory=new File(output);directory.mkdirs();Bitmap bitmap=Bitmap.createBitmap(width,852,Bitmap.Config.ARGB_8888);NativeRender.draw(decor,new Canvas(bitmap));
        try(FileOutputStream stream=new FileOutputStream(new File(directory,name+".png"))){bitmap.compress(Bitmap.CompressFormat.PNG,100,stream);}bitmap.recycle();
    }
    @Test public void redesignedPagesRenderNormallyAndWithLargeTextWithoutNetwork()throws Exception{
        for(int width:new int[]{393,320}){
            float scale=width==320?2f:1f;RuntimeEnvironment.setQualifiers("w"+width+"dp-h852dp-mdpi");
            Configuration config=RuntimeEnvironment.getApplication().getResources().getConfiguration();config.fontScale=scale;
            RuntimeEnvironment.getApplication().getResources().updateConfiguration(config,null);seedProfile();
            Intent settingsIntent=new Intent(RuntimeEnvironment.getApplication(),AccountActivity.class).putExtra("page","settings");
            try(ActivityController<AccountActivity> controller=Robolectric.buildActivity(AccountActivity.class,settingsIntent).setup()){
                AccountActivity activity=controller.get();snapshot(activity,"account-settings-"+width+"-"+scale,width);
                java.lang.reflect.Method recovery=AccountActivity.class.getDeclaredMethod("recoveryPage");recovery.setAccessible(true);recovery.invoke(activity);
                snapshot(activity,"account-recovery-"+width+"-"+scale,width);assertTrue(texts(activity.getWindow().getDecorView()).contains("重建本机设备身份"));
                activity.page("设备中心");LinearLayout list=new LinearLayout(activity);list.setOrientation(LinearLayout.VERTICAL);activity.content.addView(list);
                java.lang.reflect.Method devices=AccountActivity.class.getDeclaredMethod("renderDevices",LinearLayout.class,JSONObject.class);devices.setAccessible(true);devices.invoke(activity,list,AccountClient.state(activity).getJSONObject("account_profile"));
                snapshot(activity,"account-devices-"+width+"-"+scale,width);
                View tile=list.findViewWithTag("device_tile_local");assertNotNull(tile);tile.performClick();snapshot(followName(activity),"account-device-name-"+width+"-"+scale,width);
                assertFalse(activity.busy);
            }
            Intent profileIntent=new Intent(RuntimeEnvironment.getApplication(),AccountActivity.class).putExtra("page","profile");
            try(ActivityController<AccountActivity> controller=Robolectric.buildActivity(AccountActivity.class,profileIntent).setup()){
                snapshot(controller.get(),"account-profile-"+width+"-"+scale,width);
                assertTrue(texts(controller.get().getWindow().getDecorView()).contains("选择头像"));assertFalse(controller.get().busy);
            }
        }
    }
}
