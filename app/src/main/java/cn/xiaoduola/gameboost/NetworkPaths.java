package cn.xiaoduola.gameboost;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.LinkProperties;
import android.net.Network;
import android.net.NetworkCapabilities;
import java.net.HttpURLConnection;
import java.net.URL;

/** Select each socket's network explicitly; never bind the whole process. */
final class NetworkPaths {
    static Network underlying(Context context) {
        return underlying(context, -1);
    }

    static Network underlying(Context context, int transport) {
        return underlying(context, transport, null);
    }

    static Network alternative(Context context, Network previous) {
        Network other = underlying(context, -1, previous);
        return other != null ? other : underlying(context);
    }

    static boolean hasValidatedPhysicalNetwork(Context context) {
        ConnectivityManager manager = context.getSystemService(ConnectivityManager.class);
        for (Network network : manager.getAllNetworks()) {
            NetworkCapabilities caps = manager.getNetworkCapabilities(network);
            if (caps != null && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
                    && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
                    && !caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) return true;
        }
        return false;
    }

    static int type(ConnectivityManager manager, Network network) {
        NetworkCapabilities caps = network == null ? null : manager.getNetworkCapabilities(network);
        if (caps == null) return 0;
        if (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) return NetworkRecovery.WIFI;
        if (caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) return NetworkRecovery.CELL;
        return NetworkRecovery.OTHER;
    }

    private static Network underlying(Context context, int transport, Network excluded) {
        ConnectivityManager cm = context.getSystemService(ConnectivityManager.class);
        Network active = cm.getActiveNetwork(), candidate = null;
        int best = -1;
        for (Network network : cm.getAllNetworks()) {
            if (network.equals(excluded)) continue;
            NetworkCapabilities caps = cm.getNetworkCapabilities(network);
            if (caps == null || caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
                    || !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
                    || !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                    || (transport >= 0 && !caps.hasTransport(transport))) continue;
            int score = (network.equals(active) ? 8 : 0)
                    + (caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) ? 4 : 0)
                    + (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ? 2 : 0);
            if (score > best) { candidate = network; best = score; }
        }
        return candidate;
    }

    static Network tunnel(Context context, String address) {
        ConnectivityManager cm = context.getSystemService(ConnectivityManager.class);
        String ip = address.split("/")[0];
        for (Network network : cm.getAllNetworks()) {
            NetworkCapabilities caps = cm.getNetworkCapabilities(network);
            LinkProperties link = cm.getLinkProperties(network);
            if (caps == null || link == null || !caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) continue;
            for (android.net.LinkAddress item : link.getLinkAddresses())
                if (item.getAddress().getHostAddress().equals(ip)) return network;
        }
        return null;
    }

    static HttpURLConnection direct(Context context, URL url) throws Exception {
        Network network = underlying(context);
        if (network == null) throw new java.io.IOException("手机网络不可用");
        return (HttpURLConnection) network.openConnection(url, java.net.Proxy.NO_PROXY);
    }

}
