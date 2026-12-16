package cn.xiaoduola.gameboost;

import android.net.VpnService;
import android.content.pm.PackageManager;
import java.net.InetAddress;
import java.net.UnknownHostException;

/** Includes the selected games, installed Google providers and tunnel-bound probes. Account HTTP uses a physical network. */
final class TunnelConfig {
    static VpnService.Builder build(VpnService service, DeviceClient.Route route, GameCatalog.Game game) throws Exception {
        if (game == null || GameCatalog.find(game.id) != game) throw new IllegalArgumentException("不支持的游戏");
        return build(service, route, new GameSelection(game, java.util.Collections.emptyList()));
    }

    static VpnService.Builder build(VpnService service, DeviceClient.Route route, GameSelection selection) throws Exception {
        GameCatalog.Game missing = selection.firstMissing(service);
        if (missing != null) throw new IllegalStateException("未检测到" + missing.name + "国际服");
        VpnService.Builder builder=service.new Builder().setSession("游戏加速").setMtu(route.mtu).addAddress(ipv4(route.ipv4()), 32)
                .addRoute(ipv4("0.0.0.0"), 0).addDnsServer(ipv4(route.dns))
                .addAllowedApplication(selection.primary().packageName)
                .addAllowedApplication(service.getPackageName());
        for (GameCatalog.Game game : selection.secondary()) builder.addAllowedApplication(game.packageName);
        for (String optional : new String[]{"com.android.vending","com.google.android.gms"}) {
            try {
                if (service.getPackageManager().getApplicationInfo(optional,0).enabled)
                    builder.addAllowedApplication(optional);
            } catch (PackageManager.NameNotFoundException ignored) { /* Google apps are optional. */ }
        }
        return builder;
    }

    private static InetAddress ipv4(String address) throws UnknownHostException {
        String[] parts = address.split("\\.");
        byte[] bytes = new byte[4];
        for (int i = 0; i < bytes.length; i++) {
            int part = Integer.parseInt(parts[i]);
            if (part > 255) throw new IllegalArgumentException("线路 IPv4 地址无效");
            bytes[i] = (byte) part;
        }
        return InetAddress.getByAddress(bytes);
    }
}
