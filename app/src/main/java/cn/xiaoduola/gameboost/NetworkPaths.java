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
        ConnectivityManager cm = context.getSystemService(ConnectivityManager.class);
        Network active = cm.getActiveNetwork(), candidate = null;
        int best = -1;
        for (Network network : cm.getAllNetworks()) {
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
