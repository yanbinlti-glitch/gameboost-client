package cn.xiaoduola.gameboost;

import android.content.res.ColorStateList;
import android.graphics.Rect;
import android.graphics.drawable.RippleDrawable;
import android.net.Network;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.json.JSONArray;
import org.json.JSONObject;

/** Compact, tier-grouped assigned routes. Locked routes remain visible. */
public final class RoutesActivity extends ClientActivity {
    private static final int PROBE_INTERVAL_MS = 5000, SAMPLE_MAX_AGE_MS = 15000, MAX_PROBES = 4;
    private static final int ROUTE_REFRESH_MS = 4000;
    private record LatencyCell(String host, TextView value) {}
    private record LatencySample(int millis, long startedAt) {}
    private LinearLayout list;
    private JSONArray nodes = new JSONArray();
    private String listOwner;
    private boolean choosing;
    private final List<LatencyCell> latencyCells = new ArrayList<>();
    private final Map<String, LatencySample> samples = new HashMap<>();
    private final Set<String> probing = new HashSet<>();
    private final ExecutorService probeWorker = Executors.newFixedThreadPool(MAX_PROBES);
    private Network probeNetwork;
    private int probeGeneration;
    private final Handler latencyHandler=new Handler(Looper.getMainLooper());
    private final Runnable latencyTick=new Runnable(){
        @Override public void run(){
            if(!visible||isFinishing()||isDestroyed())return;
            pollLatencies();
            latencyHandler.postDelayed(this,PROBE_INTERVAL_MS);
        }
    };
    private final Runnable routeTick=new Runnable(){
        @Override public void run(){
            if(!visible||isFinishing()||isDestroyed()||currentOwner()==null)return;
            if(!busy&&!choosing)load();
            latencyHandler.postDelayed(this,ROUTE_REFRESH_MS);
        }
    };

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        page("选择线路");
        pullToRefresh(this::load);
        gap(content, 12);
        content.addView(label("按会员等级分组", 14, ThemePalette.current().muted, false));
        list = column();
        content.addView(list);
        if (!AccountClient.logged(this)) showLogin();
    }

    @Override protected void onResume() {
        super.onResume();
        // onCreate only builds the view, avoiding duplicate entry requests.
        load();
        latencyHandler.removeCallbacks(latencyTick);
        latencyHandler.post(latencyTick);
        latencyHandler.postDelayed(routeTick,ROUTE_REFRESH_MS);
    }

    @Override protected void onPause(){
        latencyHandler.removeCallbacks(latencyTick);
        latencyHandler.removeCallbacks(routeTick);
        resetLatencies(null);
        super.onPause();
    }

    @Override protected void onDestroy(){
        latencyHandler.removeCallbacks(latencyTick);
        latencyHandler.removeCallbacks(routeTick);
        probeWorker.shutdownNow();
        super.onDestroy();
    }

    private void showLogin() {
        clearList();
        message.setText("");
        gap(list, 16);
        button(list, "先登录，自动获取线路", ThemePalette.current().accent, () -> open(AccountActivity.class));
    }

    private void load() {
        if (busy || choosing || isFinishing() || isDestroyed()) {
            finishPullRefresh();
            return;
        }
        String owner = currentOwner();
        if (owner == null) {
            finishPullRefresh();
            showLogin();
            return;
        }
        if (listOwner != null && !listOwner.equals(owner)) clearList();
        // Keep the last successful list and scroll position while refreshing.
        refresh(() -> AccountClient.call(this, "/api/customer/nodes?latency=1&transport=kcp", null), result -> {
            if (!owner.equals(currentOwner())) return;
            JSONArray fresh=((JSONObject)result).getJSONArray("nodes");
            boolean changed=!owner.equals(listOwner)||!nodes.toString().equals(fresh.toString());
            listOwner = owner;
            if (changed) renderNodes(fresh);
            message.setText("");
        });
    }

    private String currentOwner() {
        JSONObject account = AccountClient.state(this).optJSONObject("account");
        return account == null ? null : account.optString("email", "");
    }

    private void clearList() {
        listOwner = null;
        nodes = new JSONArray();
        latencyCells.clear();
        resetLatencies(null);
        list.removeAllViews();
    }

    // Separate from networking for deterministic grouping/selection checks.
    void renderNodes(JSONArray fresh) throws Exception {
        nodes = fresh;
        latencyCells.clear();
        list.removeAllViews();
        if (nodes.length() == 0) {
            samples.clear();
            gap(list, 16);
            list.addView(label("暂无分配线路，请联系管理员", 15, ThemePalette.current().muted, false));
            return;
        }
        String selected = AccountClient.selected(this);
        for (int tier = 0; tier <= 2; tier++) {
            LinearLayout group = null;
            for (int i = 0; i < nodes.length(); i++) {
                JSONObject node = nodes.getJSONObject(i);
                if (node.optInt("tier") != tier) continue;
                if (group == null) {
                    gap(list, 24);
                    TextView heading = label(tierName(tier), 20, tier == 0 ? ThemePalette.current().text : ThemePalette.current().secondary, tier != 0);
                    if(tier!=0)heading.setShadowLayer(dp(8),0,0,ThemePalette.tonal(ThemePalette.C_80D4AF37));
                    if (android.os.Build.VERSION.SDK_INT >= 28) heading.setAccessibilityHeading(true);
                    list.addView(heading);
                    gap(list, 14);
                    group = column();
                    group.setClipChildren(false);
                    group.setClipToPadding(false);
                    list.addView(group);
                } else {
                    gap(group, 12);
                }
                boolean checked = node.getString("id").equals(selected);
                if (checked) AccountClient.refreshSelectedRouteName(this, node);
                group.addView(routeRow(node, checked));
            }
        }
        gap(list, 36);
        TextView footer = label("已分发线路全部展示，达到等级后解锁", 12, ThemePalette.current().muted, false);
        footer.setGravity(Gravity.CENTER);
        list.addView(footer);
        if (!latencyCells.isEmpty()) {
            gap(list, 6);
            TextView info = label("延迟为手机到线路公网入口的往返时间", 12, ThemePalette.current().muted, false);
            info.setGravity(Gravity.CENTER);
            list.addView(info);
        }
        pollLatencies();
    }

    private LinearLayout routeRow(JSONObject node, boolean checked) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(18), dp(18), dp(18), dp(18));
        row.setMinimumHeight(dp(94));
        row.setTag("route:" + node.optString("id"));
        row.setSelected(checked);
        row.setBackground(GlassStyle.surface(this, 20, checked
                ? node.optInt("tier")>0?GlassStyle.VIP_SELECTED:GlassStyle.SELECTED : GlassStyle.NORMAL));
        row.setForeground(new RippleDrawable(ColorStateList.valueOf(ThemePalette.tonal(ThemePalette.C_2250DCB6)), null, shape(ThemePalette.tonal(ThemePalette.C_FFFFFFFF))));
        String canonicalName = node.optString("name");
        String displayName = canonicalName;
        FlagView flag=new FlagView(this,canonicalName);flag.setTag("route_flag:"+node.optString("id"));LinearLayout.LayoutParams flagParams=new LinearLayout.LayoutParams(dp(36),dp(36));flagParams.setMarginEnd(dp(12));row.addView(flag,flagParams);displayName=FlagView.name(canonicalName);
        LinearLayout names = column();
        TextView title = label(displayName, 19, ThemePalette.current().text, false);
        title.setTag("route_title:" + node.optString("id"));
        names.addView(title);
        boolean blocked = DeviceClient.ingressBlocked(node);
        DeviceClient.RouteLoad load = DeviceClient.RouteLoad.of(node);
        boolean locked = node.optBoolean("locked"), usable = node.optBoolean("usable") && !blocked
                && load != DeviceClient.RouteLoad.FULL;
        String reason = node.optString("reason", usable ? "可使用" : "暂不可用");
        String host = usable && !locked && node.opt("latency_host") instanceof String name ? name : "";
        String latencyText = usable && !locked ? (host.isEmpty() ? "暂无测速" : "待测速") : "—";
        TextView delay=label(latencyText,13,usable&&!locked?ThemePalette.current().accent:ThemePalette.current().muted,false);
        delay.setTag("route_latency:"+node.optString("id"));delay.setPadding(dp(8),dp(3),dp(8),dp(3));
        delay.setBackground(GlassStyle.pill(this,usable&&!locked?ThemePalette.current().accent:ThemePalette.current().muted));
        delay.setContentDescription("入口延迟，" + latencyText);
        if (!host.isEmpty()) latencyCells.add(new LatencyCell(host, delay));
        boolean showLoad = load.label != 0;
        if (showLoad && (blocked || locked)) {
            gap(names,6);
            names.addView(label(blocked ? "国内入口异常 / 暂不可用" : "需要会员",12,
                    ThemePalette.current().muted,false));
        } else if (load != DeviceClient.RouteLoad.FULL) {
            gap(names,6);
            names.addView(delay,new LinearLayout.LayoutParams(-2,-2));
        }
        row.addView(names, new LinearLayout.LayoutParams(0, -2, 1));
        if (showLoad) {
            LinearLayout.LayoutParams iconParams = new LinearLayout.LayoutParams(dp(24), dp(20));
            iconParams.setMarginStart(dp(10));
            row.addView(new RouteLoadIcon(this, load), iconParams);
        } else {
            String mark = blocked ? "国内入口异常\n暂不可用" : locked ? "锁定" : checked ? "✓" : usable ? "可用" : "不可用";
            int markColor = blocked ? ThemePalette.tonal(ThemePalette.C_FFFF9292) : locked ? ThemePalette.current().secondary
                    : checked ? ThemePalette.current().accent : ThemePalette.current().muted;
            TextView state = label(mark, checked && !locked ? 26 : 14, markColor, checked && !blocked);
            state.setGravity(Gravity.CENTER);
            state.setPadding(dp(10), 0, 0, 0);
            row.addView(state);
        }
        row.setContentDescription(canonicalName + "，" + tierName(node.optInt("tier"))
                + "，" + reason + (checked ? "，已选择" : "")
                + (load.label == 0 ? "" : "，" + getString(load.label)));
        row.setFocusable(true);
        row.setOnClickListener(v -> choose(node));
        return row;
    }

    private static int leadingFlagEnd(String name) {
        // A regional indicator is a supplementary code point, occupying two UTF-16 units.
        if (name.length() < 4 || !isRegionalIndicator(name.codePointAt(0))
                || !isRegionalIndicator(name.codePointAt(2))) return 0;
        return 4;
    }

    private static boolean isRegionalIndicator(int codePoint) {
        return codePoint >= 0x1F1E6 && codePoint <= 0x1F1FF;
    }

    private void resetLatencies(Network network) {
        probeGeneration++;
        probeNetwork = network;
        samples.clear();
    }

    private void pollLatencies() {
        if (latencyCells.isEmpty() || !visible || isFinishing() || isDestroyed()) return;
        if (!ownsDisplayedRoutes()) {
            load();
            return;
        }
        Network network = NetworkPaths.underlying(this);
        if (!Objects.equals(probeNetwork, network)) resetLatencies(network);
        Map<String, Boolean> hosts = new LinkedHashMap<>();
        Rect area = new Rect();
        for (LatencyCell cell : latencyCells) {
            hosts.merge(cell.host(), cell.value().getGlobalVisibleRect(area), Boolean::logicalOr);
        }
        samples.keySet().retainAll(hosts.keySet());
        long now = SystemClock.elapsedRealtime();
        if (network != null && probing.size() < MAX_PROBES) {
            List<String> candidates = new ArrayList<>();
            for (String host : hosts.keySet()) {
                LatencySample sample = samples.get(host);
                if (!probing.contains(host) && (sample == null || now - sample.startedAt() >= PROBE_INTERVAL_MS - 250))
                    candidates.add(host);
            }
            candidates.sort(Comparator.<String, Boolean>comparing(hosts::get).reversed()
                    .thenComparingLong(host -> samples.containsKey(host) ? samples.get(host).startedAt() : 0));
            for (String host : candidates) {
                if (probing.size() == MAX_PROBES) break;
                probe(host, network, now);
            }
        }
        updateLatencyLabels();
    }

    private void probe(String host, Network network, long startedAt) {
        int generation = probeGeneration;
        probing.add(host);
        probeWorker.execute(() -> {
            int millis = RouteLatencyProbe.measure(network, host);
            runOnUiThread(() -> {
                probing.remove(host);
                if (visible && !isFinishing() && !isDestroyed() && generation == probeGeneration
                        && network.equals(NetworkPaths.underlying(this))
                        && ownsDisplayedRoutes())
                    applyLatency(host, millis, startedAt);
            });
        });
    }

    /** One ingress can back several routes, so those rows share one measurement. */
    void applyLatency(String host, int millis, long startedAt) {
        samples.put(host, new LatencySample(millis, startedAt));
        updateLatencyLabels();
    }

    private void updateLatencyLabels() {
        long now = SystemClock.elapsedRealtime();
        for (LatencyCell cell : latencyCells) {
            LatencySample sample = samples.get(cell.host());
            String value;
            if (sample != null && now - sample.startedAt() < SAMPLE_MAX_AGE_MS)
                value = sample.millis() > 0 ? sample.millis() + " ms" : "无响应";
            else if (probeNetwork == null) value = "等待网络";
            else value = probing.contains(cell.host()) ? "测速中" : "待测速";
            if (!value.contentEquals(cell.value().getText())) {
                cell.value().setText(value);
                cell.value().setContentDescription("入口延迟，" + value);
            }
        }
    }

    private boolean ownsDisplayedRoutes() {
        return listOwner == null || listOwner.equals(currentOwner());
    }

    private void choose(JSONObject node) {
        if (busy || choosing || isRefreshing() || !ownsDisplayedRoutes()) return;
        String id = node.optString("id");
        if (DeviceClient.RouteLoad.of(node) == DeviceClient.RouteLoad.FULL) {
            DeviceClient.RouteLoad.warnFull(this);
            return;
        }
        if (DeviceClient.ingressBlocked(node)) {
            message.setText(node.optString("ingress_reason","国内入口异常 / 暂不可用"));
            return;
        }
        if (node.optBoolean("locked")) {
            confirm("需要 " + tierName(node.optInt("tier")),
                    "该线路需要对应会员等级，是否前往会员中心？", () -> open(MembershipActivity.class));
            return;
        }
        if (!node.optBoolean("usable")) {
            message.setText(node.optString("reason", "线路暂不可用，请稍后刷新"));
            return;
        }
        if (id.equals(AccountClient.selected(this))) {
            finish(); // Tapping the selected route must never disconnect it.
            return;
        }
        JSONArray shownNodes = nodes;
        Runnable apply = () -> {
            if (busy || choosing || isRefreshing() || isFinishing() || isDestroyed() || !ownsDisplayedRoutes()) return;
            if (nodes != shownNodes) {
                message.setText("线路已更新，请重新选择");
                return;
            }
            try {
                if (TunnelService.status().active()) TunnelService.disconnect(this);
                AccountClient.select(this, node);
                renderNodes(nodes);
                choosing = true;
                list.postDelayed(() -> {
                    if (!isFinishing() && !isDestroyed()) finish();
                }, 180);
            } catch (Exception failure) { error(failure); }
        };
        if (TunnelService.status().active())
            confirm("切换线路？", "将停止当前连接。旧授权释放后，可在首页连接新线路。", apply);
        else apply.run();
    }

    private static String tierName(int tier) { return tier == 2 ? "SVIP" : tier == 1 ? "VIP" : "普通"; }
}
