package cn.xiaoduola.gameboost;

import android.app.AlertDialog;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import java.io.File;
import java.io.FileOutputStream;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Before;
import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowDialog;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class RoutesUiTest {
    @Before public void reset() throws Exception {
        RuntimeEnvironment.getApplication().getSharedPreferences("prototype", 0).edit().clear().commit();
        RuntimeEnvironment.setQualifiers("w393dp-h852dp-mdpi");
        java.lang.reflect.Field account = AccountClient.class.getDeclaredField("cached");
        account.setAccessible(true); account.set(null, new JSONObject());
        status(TunnelService.Phase.IDLE);
    }
    @After public void restore() throws Exception { status(TunnelService.Phase.IDLE); }
    private void status(TunnelService.Phase phase) throws Exception {
        java.lang.reflect.Field snapshot = TunnelService.class.getDeclaredField("snapshot");
        snapshot.setAccessible(true);
        snapshot.set(null, new TunnelService.Snapshot(phase, "测试连接", "coc", 25));
    }
    private JSONObject node(String id, String name, int tier, boolean usable, boolean locked) throws Exception {
        return new JSONObject().put("id", id).put("name", name).put("tier", tier)
                .put("usable", usable).put("locked", locked)
                .put("reason", locked ? "需要 SVIP" : usable ? "可使用" : "线路维护中");
    }
    private String text(View view) {
        String result = view instanceof TextView ? ((TextView) view).getText() + "\n" : "";
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) result += text(group.getChildAt(i));
        }
        return result;
    }
    @Test public void groupedRowsRetainLockedRoutesAndExactNames() throws Exception {
        try (ActivityController<RoutesActivity> controller = Robolectric.buildActivity(RoutesActivity.class).create()) {
            RoutesActivity activity = controller.get();
            JSONArray nodes = new JSONArray().put(node("vip", "🇮🇩 印尼直连", 1, true, false))
                    .put(node("free", "🇺🇸 美国直连", 0, true, false))
                    .put(node("locked", "🇸🇬 新加坡代理", 2, false, true));
            activity.renderNodes(nodes);
            View decor = activity.getWindow().getDecorView();
            String copy = text(decor);
            assertTrue(copy.indexOf("美国直连") < copy.indexOf("印尼直连"));
            assertTrue(copy.indexOf("印尼直连") < copy.indexOf("新加坡代理"));
            assertFalse(copy.contains("需要 SVIP"));
            assertFalse(copy.contains("选择此线路"));
            assertFalse(copy.contains("使用当前线路"));
            View row = decor.findViewWithTag("route:vip");
            assertTrue(row.isClickable()); assertTrue(row.isFocusable());
            assertTrue(row.getContentDescription().toString().contains("🇮🇩 印尼直连"));
        }
    }
    @Test public void cardsNeverRenderDiagnosticSubtitles() throws Exception {
        try (ActivityController<RoutesActivity> controller = Robolectric.buildActivity(RoutesActivity.class).create()) {
            RoutesActivity activity=controller.get();
            JSONArray nodes=new JSONArray();
            String[] reasons={"国内入口待验证","线路维护中或入口未就绪","国内可达"};
            for (int i=0;i<reasons.length;i++) nodes.put(node("r"+i,"线路"+i,0,i!=1,false)
                    .put("reason",reasons[i]).put("ingress_status",i==0?"unverified":"reachable"));
            activity.renderNodes(nodes);
            View decor=activity.getWindow().getDecorView();
            for (int i=0;i<reasons.length;i++) {
                View row=decor.findViewWithTag("route:r"+i);
                for (String reason:reasons) assertFalse(text(row).contains(reason));
                assertNotNull(row.findViewWithTag("route_latency:r"+i));
                assertNotNull(row.findViewWithTag("route_title:r"+i));
            }
        }
    }

    @Test public void tappingSelectedRouteKeepsActiveTunnel() throws Exception {
        try (ActivityController<RoutesActivity> controller = Robolectric.buildActivity(RoutesActivity.class).create()) {
            RoutesActivity activity = controller.get();
            JSONObject node = node("same", "🇮🇩 新名称", 1, true, false);
            AccountClient.select(activity, node);
            status(TunnelService.Phase.CONNECTED);
            activity.renderNodes(new JSONArray().put(node));
            View row = activity.getWindow().getDecorView().findViewWithTag("route:same");
            assertTrue(row.isSelected()); row.performClick();
            assertEquals(TunnelService.Phase.CONNECTED, TunnelService.status().phase);
            assertTrue(activity.isFinishing());
            assertEquals("🇮🇩 新名称", activity.getSharedPreferences("prototype", 0).getString("forwarding_route_name", ""));
        }
    }
    @Test public void fusedRouteShowsReasonAndCannotBeSelectedAutomaticallyOrManually() throws Exception {
        JSONObject blocked=node("us","美国直连",0,true,false).put("preferred",true)
                .put("ingress_status","suspected_blocked").put("ingress_reason","国内设备握手超时");
        JSONObject healthy=node("hk","香港直连",0,true,false).put("ingress_status","unverified");
        JSONArray nodes=new JSONArray().put(blocked).put(healthy);
        assertSame(healthy,AccountClient.defaultRoute(nodes,"us"));
        try (ActivityController<RoutesActivity> controller=Robolectric.buildActivity(RoutesActivity.class).create()) {
            RoutesActivity activity=controller.get();
            activity.renderNodes(nodes);
            View decor=activity.getWindow().getDecorView();
            assertTrue(text(decor).contains("国内入口异常\n暂不可用"));
            decor.findViewWithTag("route:us").performClick();
            assertTrue(text(decor).contains("国内设备握手超时"));
            assertEquals("",AccountClient.selected(activity));
        }
    }
    @Test public void changingActiveRouteRequiresConfirmationAndCancelPreservesSelection() throws Exception {
        try (ActivityController<RoutesActivity> controller = Robolectric.buildActivity(RoutesActivity.class).create()) {
            RoutesActivity activity = controller.get();
            AccountClient.select(activity, node("old", "原线路", 0, true, false));
            status(TunnelService.Phase.CONNECTED);
            activity.renderNodes(new JSONArray().put(node("next", "新线路", 1, true, false)));
            activity.getWindow().getDecorView().findViewWithTag("route:next").performClick();
            AlertDialog dialog = (AlertDialog) ShadowDialog.getLatestDialog();
            assertEquals("old", AccountClient.selected(activity));
            dialog.getButton(AlertDialog.BUTTON_NEGATIVE).performClick();
            shadowOf(Looper.getMainLooper()).idle();
            assertEquals("old", AccountClient.selected(activity));
            assertEquals(TunnelService.Phase.CONNECTED, TunnelService.status().phase);
            activity.getWindow().getDecorView().findViewWithTag("route:next").performClick();
            ((AlertDialog) ShadowDialog.getLatestDialog()).getButton(AlertDialog.BUTTON_POSITIVE).performClick();
            shadowOf(Looper.getMainLooper()).idle();
            assertEquals("next", AccountClient.selected(activity));
            assertTrue(activity.getWindow().getDecorView().findViewWithTag("route:next").isSelected());
            assertNotEquals(TunnelService.Phase.CONNECTED, TunnelService.status().phase);
        }
    }
    @Test public void lockedAndUnavailableRowsNeverChangeSelection() throws Exception {
        try (ActivityController<RoutesActivity> controller = Robolectric.buildActivity(RoutesActivity.class).create()) {
            RoutesActivity activity = controller.get();
            activity.renderNodes(new JSONArray().put(node("locked", "高级线路", 2, false, true))
                    .put(node("offline", "维护线路", 0, false, false)));
            View decor = activity.getWindow().getDecorView();
            decor.findViewWithTag("route:offline").performClick();
            assertTrue(activity.message.getText().toString().contains("维护中"));
            decor.findViewWithTag("route:locked").performClick();
            ((AlertDialog) ShadowDialog.getLatestDialog()).getButton(AlertDialog.BUTTON_POSITIVE).performClick();
            shadowOf(Looper.getMainLooper()).idle();
            Intent intent = shadowOf(activity).getNextStartedActivity();
            assertEquals(MembershipActivity.class.getName(), intent.getComponent().getClassName());
            assertEquals("", AccountClient.selected(activity));
        }
    }
    @Test public void replacingSnapshotInvalidatesAnOpenRouteConfirmation() throws Exception {
        try (ActivityController<RoutesActivity> controller = Robolectric.buildActivity(RoutesActivity.class).create()) {
            RoutesActivity activity = controller.get();
            AccountClient.select(activity, node("old", "原线路", 0, true, false));
            status(TunnelService.Phase.CONNECTED);
            activity.renderNodes(new JSONArray().put(node("next", "新线路", 1, true, false)));
            activity.getWindow().getDecorView().findViewWithTag("route:next").performClick();
            AlertDialog dialog = (AlertDialog) ShadowDialog.getLatestDialog();

            activity.renderNodes(new JSONArray().put(node("next", "新线路", 1, false, false)));
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
            shadowOf(Looper.getMainLooper()).idle();

            assertEquals("old", AccountClient.selected(activity));
            assertEquals(TunnelService.Phase.CONNECTED, TunnelService.status().phase);
            assertEquals("线路已更新，请重新选择", activity.message.getText().toString());
        }
    }
    @Test public void busyRefreshPreventsSelectingStaleRows() throws Exception {
        try (ActivityController<RoutesActivity> controller = Robolectric.buildActivity(RoutesActivity.class).create()) {
            RoutesActivity activity = controller.get();
            activity.renderNodes(new JSONArray().put(node("new", "新线路", 0, true, false)));
            activity.busy = true;
            activity.getWindow().getDecorView().findViewWithTag("route:new").performClick();
            assertEquals("", AccountClient.selected(activity));
            activity.busy = false;
        }
    }
    @Test public void refreshFailureRetainsExistingRowsAndSelection() throws Exception {
        try (ActivityController<RoutesActivity> controller = Robolectric.buildActivity(RoutesActivity.class).create()) {
            RoutesActivity activity = controller.get();
            JSONObject current = node("saved", "🇮🇩 印尼直连", 1, true, false);
            AccountClient.select(activity, current);
            activity.renderNodes(new JSONArray().put(current));
            View decor = activity.getWindow().getDecorView();
            View original = decor.findViewWithTag("route:saved");
            activity.error(new java.io.IOException("网络暂不可用，请稍后刷新"));
            assertSame(original, decor.findViewWithTag("route:saved"));
            assertTrue(original.isSelected());
            assertEquals("saved", AccountClient.selected(activity));
            assertTrue(activity.message.getText().toString().contains("稍后刷新"));
        }
    }
    @Test public void successfulEmptySnapshotRemovesOldClickableRows() throws Exception {
        try (ActivityController<RoutesActivity> controller = Robolectric.buildActivity(RoutesActivity.class).create()) {
            RoutesActivity activity = controller.get();
            activity.renderNodes(new JSONArray().put(node("old", "旧线路", 0, true, false)));
            assertNotNull(activity.getWindow().getDecorView().findViewWithTag("route:old"));
            activity.renderNodes(new JSONArray());
            assertNull(activity.getWindow().getDecorView().findViewWithTag("route:old"));
            assertTrue(text(activity.getWindow().getDecorView()).contains("暂无分配线路"));
        }
    }
    @Test public void rowsRenderAtNarrowWidthAndLargeFont() throws Exception {
        for (int width : new int[]{320, 393}) for (float scale : new float[]{1f, 2f}) {
            RuntimeEnvironment.setQualifiers("w" + width + "dp-h852dp-mdpi");
            Configuration configuration = RuntimeEnvironment.getApplication().getResources().getConfiguration();
            configuration.fontScale = scale;
            RuntimeEnvironment.getApplication().getResources().updateConfiguration(configuration, null);
            try (ActivityController<RoutesActivity> controller = Robolectric.buildActivity(RoutesActivity.class).create().start()) {
                RoutesActivity activity = controller.get();
                activity.renderNodes(new JSONArray().put(node("long", "🇮🇩 管理员设置的较长线路名称", 1, true, false))
                        .put(node("locked", "🇸🇬 新加坡代理", 2, false, true)));
                View decor = activity.getWindow().getDecorView();
                decor.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                        View.MeasureSpec.makeMeasureSpec(852, View.MeasureSpec.EXACTLY));
                decor.layout(0, 0, width, 852);
                View row = decor.findViewWithTag("route:long");
                assertTrue(row.getMeasuredWidth() <= width);
                assertTrue(row.getMeasuredHeight() >= 62);
                String output = System.getProperty("gb.qa.output");
                if (output != null) {
                    File directory = new File(output); directory.mkdirs();
                    Bitmap image = Bitmap.createBitmap(width, 852, Bitmap.Config.ARGB_8888);
                    NativeRender.draw(decor,new Canvas(image));
                    try (FileOutputStream stream = new FileOutputStream(new File(directory, "routes-" + width + "-" + scale + ".png"))) {
                        image.compress(Bitmap.CompressFormat.PNG, 100, stream);
                    }
                    image.recycle();
                }
            }
        }
    }
}
