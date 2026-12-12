package cn.xiaoduola.gameboost;

import android.net.VpnService;
import android.content.pm.PackageManager;
import java.net.InetAddress;
import java.net.UnknownHostException;

/** Includes the selected game, installed Google providers and tunnel-bound probes. Account HTTP uses a physical network. */
final class TunnelConfig {
    static VpnService.Builder build(VpnService service, DeviceClient.Route route, GameCatalog.Game game) throws Exception {
        if (game == null || GameCatalog.find(game.id) != game) throw new IllegalArgumentException("不支持的游戏");
        if (!game.installed(service)) throw new IllegalStateException("未检测到国际服");
        VpnService.Builder builder=service.new Builder().setSession("游戏加速").setMtu(route.mtu).addAddress(ipv4(route.ipv4()), 32)
                .addRoute(ipv4("0.0.0.0"), 0).addDnsServer(ipv4(route.dns)).addAllowedApplication(game.packageName)
                .addAllowedApplication(service.getPackageName());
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
