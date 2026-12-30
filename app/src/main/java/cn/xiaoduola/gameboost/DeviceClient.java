package cn.xiaoduola.gameboost;

import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Collections;
import org.json.JSONArray;
import org.json.JSONObject;

/** Validates the platform address and account-issued KCP lease. */
final class DeviceClient {
    static final String ENGINE = "duola-v2";
    private static final int MAX_TUN_MTU = 1280;

    static final class UnsupportedGame extends Exception {
        UnsupportedGame() { super("当前平台未支持此游戏，请先升级主平台"); }
    }
    static final class UnsupportedTransport extends Exception {
        UnsupportedTransport() { super("当前线路未提供 KCP 加速，请升级主平台和节点并配置 KCP 入口"); }
    }
    static String platform(String value) throws Exception {
        URI uri = new URI(value.trim());
        if (!"https".equals(uri.getScheme()) || uri.getHost() == null || uri.getRawUserInfo() != null
                || uri.getRawQuery() != null || uri.getRawFragment() != null
                || !(uri.getPath().isEmpty() || "/".equals(uri.getPath())) || value.length() > 256)
            throw new IllegalArgumentException("请输入不含路径的 HTTPS 平台地址");
        return value.trim().replaceAll("/+$", "");
    }
    static final class Route {
        final String name, endpoint, address, dns;
        final String kcpLease, kcpKey;
        final String transportPolicy;
        final String routeId;
        final int mtu, port;
        final long expiresAt;
        final JSONObject nodeProbe, exitProbe;
        final List<Endpoint> endpoints;
        final boolean relayConfigured;
        final String directEndpoint;
        final boolean maintenanceWarning;
        final String maintenanceMessage;

        Route(JSONObject json, GameCatalog.Game game) throws Exception {
            if (!"kcp".equals(json.optString("transport"))) throw new UnsupportedTransport();
            if (game == null || GameCatalog.find(game.id) != game || !GameCatalog.supported(json).contains(game.id))
                throw new UnsupportedGame();
            name = json.getString("name");
            routeId = json.optString("node_id");
            endpoint = json.getString("endpoint");
            address = json.getString("address");
            dns = json.getString("dns");
            expiresAt = (long) (json.getDouble("expires_at") * 1000);
            JSONObject kcp = json.getJSONObject("kcp");
            kcpLease = kcp.getString("lease_id");
            kcpKey = kcp.getString("key");
            JSONObject policy = json.optJSONObject("transport_policy");
            transportPolicy = policy == null ? "{}" : policy.toString();
            int advertisedMtu = kcp.getInt("mtu");
            if (!kcpLease.matches("[0-9a-f]{32}") || !kcpKey.matches("[0-9a-f]{64}")
                    || advertisedMtu < 576 || advertisedMtu > 1400)
                throw new IllegalStateException("KCP 线路配置无效");
            mtu = Math.min(advertisedMtu, MAX_TUN_MTU);
            nodeProbe = json.optJSONObject("node_probe");
            exitProbe = json.optJSONObject("exit_probe");
            if (nodeProbe != null && (nodeProbe.getInt("protocol") != 2
                    || !nodeProbe.getString("address").equals("10.78.0.1") || nodeProbe.getInt("port") != 51821
                    || !(nodeProbe.get("ready") instanceof Boolean)))
                throw new IllegalStateException("节点探测配置无效");
            if (exitProbe != null && (!platform(exitProbe.getString("url")).equals(exitProbe.getString("url"))
                    || !exitProbe.getString("token").matches("[A-Za-z0-9_-]{75}=")))
                throw new IllegalStateException("探测配置无效");
            if (name.length() > 80 || !endpoint.matches("[A-Za-z0-9.-]+:[0-9]{1,5}")
                    || !validTunnelAddress(address)
                    || !dns.matches("[0-9]{1,3}(\\.[0-9]{1,3}){3}") || expiresAt <= System.currentTimeMillis())
                throw new IllegalStateException("线路配置无效");
            port = Integer.parseInt(endpoint.substring(endpoint.lastIndexOf(':') + 1));
            if (port < 1 || port > 65535) throw new IllegalStateException("线路入口端口无效");
            String directAddress=json.optString("direct_endpoint");
            JSONArray candidates = json.optJSONArray("endpoints");
            ArrayList<Endpoint> parsed = new ArrayList<>();
            if (candidates != null) {
                if (candidates.length() > 64) throw new IllegalStateException("线路入口数量无效");
                for (int i=0;i<candidates.length();i++) {
                    JSONObject item=candidates.getJSONObject(i);
                    Endpoint candidate=new Endpoint(item.optString("ipv4",item.optString("host")),
                            item.getInt("port"),(item.optString("ipv4",item.optString("host"))+":"+item.getInt("port")).equals(directAddress)?"direct":item.getString("kind"),item.optString("name",""),
                            item.optString("node_id"),item.optString("ingress_receipt"));
                    if (!parsed.contains(candidate)) parsed.add(candidate);
                }
            }
            if (parsed.isEmpty() && !json.optBoolean("ingress_endpoints_complete"))
                parsed.add(new Endpoint(host(),port,endpoint.equals(directAddress)
                        || !json.optBoolean("relay_configured") && directAddress.isEmpty()?"direct":"relay",name));
            // Older platforms split recovery candidates from initial candidates.
            // Merge them once into the canonical full pool, never a ready subset.
            JSONArray probes=json.optJSONArray("relay_candidates");
            if (probes!=null) {
                if (probes.length()>64) throw new IllegalStateException("中转恢复入口数量无效");
                for (int i=0;i<probes.length();i++) {
                    JSONObject item=probes.getJSONObject(i);
                    Endpoint candidate=new Endpoint(item.optString("ipv4",item.optString("host")),
                            item.getInt("port"),"relay",item.optString("name",""),
                            item.optString("node_id"),item.optString("ingress_receipt"));
                    if (!candidate.address().equals(directAddress) && !parsed.contains(candidate)) parsed.add(candidate);
                }
            }
            if (parsed.size()>64) throw new IllegalStateException("线路入口数量无效");
            endpoints=directFirst(parsed);
            directEndpoint=directAddress.isEmpty()?endpoints.stream().filter(item -> "direct".equals(item.kind))
                    .map(Endpoint::address).findFirst().orElse(""):directAddress;
            relayConfigured=json.optBoolean("relay_configured") || endpoints.stream().anyMatch(item -> "relay".equals(item.kind));
            maintenanceWarning=json.optBoolean("maintenance_warning",false);
            maintenanceMessage=maintenanceWarning ? json.optString("maintenance_message",
                    "当前落地准备维护，请在本局结束后重新加速") : "";
        }
        String host() { return endpoint.substring(0, endpoint.lastIndexOf(':')); }
        private static boolean validTunnelAddress(String address) {
            if (!address.matches("10\\.78\\.[0-3]\\.[0-9]{1,3}/32")) return false;
            String[] parts = address.substring(0, address.indexOf('/')).split("\\.");
            int last = Integer.parseInt(parts[3]);
            int offset = Integer.parseInt(parts[2]) * 256 + last;
            return last <= 255 && offset >= 2 && offset <= 1022;
        }
        String ipv4() { return address.substring(0, address.indexOf('/')); }
        boolean sameTunnel(Route other) {
            return address.equals(other.address) && dns.equals(other.dns)
                    && mtu == other.mtu && kcpLease.equals(other.kcpLease) && kcpKey.equals(other.kcpKey);
        }
    }

    /** Cold starts try direct first; existing authenticated sessions escape relay first. */
    static List<Endpoint> directFirst(List<Endpoint> endpoints) {
        ArrayList<Endpoint> ordered=new ArrayList<>(endpoints);
        ordered.sort(java.util.Comparator.comparingInt(item -> "direct".equals(item.kind)?0:1));
        return Collections.unmodifiableList(ordered);
    }

    static List<Endpoint> relayFirst(List<Endpoint> endpoints) {
        ArrayList<Endpoint> ordered=new ArrayList<>(endpoints);
        ordered.sort(java.util.Comparator.comparingInt(item -> "relay".equals(item.kind)?0:1));
        return Collections.unmodifiableList(ordered);
    }

    static final class Endpoint {
        final String host, kind, name;
        final String nodeId, ingressReceipt;
        final int port;
        Endpoint(String host,int port,String kind,String name) {
            this(host,port,kind,name,"","");
        }
        Endpoint(String host,int port,String kind,String name,String nodeId,String ingressReceipt) {
            if (host.length()>253 || !host.matches("[A-Za-z0-9][A-Za-z0-9.-]*")
                    || port<1 || port>65535 || !("relay".equals(kind)||"direct".equals(kind))
                    || name.length()>160) throw new IllegalStateException("候选入口配置无效");
            this.host=host.toLowerCase(Locale.ROOT); this.port=port; this.kind=kind; this.name=name;
            this.nodeId=nodeId;
            this.ingressReceipt=ingressReceipt;
        }
        boolean reportable() { return nodeId.matches("[0-9a-f]{16}|[0-9a-f]{32}") && ingressReceipt.matches("[0-9a-f]{64}"); }
        String address() { return host+":"+port; }
        @Override public boolean equals(Object value) {
            return value instanceof Endpoint other && host.equals(other.host) && port==other.port;
        }
        @Override public int hashCode() { return 31*host.hashCode()+port; }
    }

    enum RouteLoad {
        UNKNOWN(0, 0), NORMAL(R.string.route_load_normal, 4),
        MEDIUM(R.string.route_load_medium, 2), FULL(R.string.route_load_full, 1);

        final int label;
        final int filledBars;

        RouteLoad(int label, int filledBars) {
            this.label = label;
            this.filledBars = filledBars;
        }

        static RouteLoad of(JSONObject route) {
            if (route.optBoolean("full")) return FULL;
            return switch (route.optString("load_status")) {
                case "normal" -> NORMAL;
                case "medium" -> MEDIUM;
                case "full" -> FULL;
                default -> UNKNOWN;
            };
        }

        int color() {
            boolean dark = ThemePalette.current().dark;
            return switch (this) {
                case NORMAL -> dark ? 0xFF4ADE80 : 0xFF087E45;
                case MEDIUM -> dark ? 0xFFFACC15 : 0xFF906000;
                case FULL -> dark ? 0xFFF87171 : 0xFFC2324A;
                case UNKNOWN -> ThemePalette.current().muted;
            };
        }

        static void warnFull(android.content.Context context) {
            android.widget.Toast.makeText(context,R.string.route_full_message,android.widget.Toast.LENGTH_SHORT).show();
        }
    }

    static final String INGRESS_REPORT="/api/client/ingress-report";

    static String routeNotice(JSONObject node) {
        if (node.optBoolean("maintenance")) return "线路维护中";
        if (node.optBoolean("disabled")) return "已停用";
        if (ingressBlocked(node)) return "入口异常";
        if (node.optBoolean("locked")) return "需要会员";
        if (RouteLoad.of(node)==RouteLoad.FULL) return "已满";
        if (node.optBoolean("no_nodes")) return "暂无节点";
        return node.optBoolean("usable") ? "" : "暂不可用";
    }

    static boolean ingressBlocked(JSONObject route) {
        return switch (route.optString("ingress_status")) {
            case "suspected_blocked", "port_down" -> true;
            default -> false;
        };
    }

    static void reportIngress(android.content.Context context, android.net.Network network, String access,
                              String country, Route route, Endpoint endpoint, String address, boolean ok, long rtt)
            throws Exception {
        JSONObject payload=AccountClient.data("lease_id",route.kcpLease,"route_id",route.routeId,
                "node_id",endpoint.nodeId,"endpoint",address,"ingress_receipt",endpoint.ingressReceipt,
                "endpoint_ip",endpoint.host,"endpoint_port",endpoint.port,
                "network_country",country,"ok",ok);
        if (!ok) payload.put("reason","udp_timeout");
        else if (rtt>=0) payload.put("rtt_ms",Math.min(15000,rtt));
        AccountClient.sendIngress(context,network,access,payload);
    }

    // A voluntary maintenance move is a fresh generation, never a renewal of the draining lease.
    static JSONObject connectionOptions(boolean renewing,boolean switchLanding) throws Exception {
        if (renewing && switchLanding) throw new IllegalArgumentException("换落地必须重新连接");
        JSONObject options=new JSONObject();
        if (renewing) options.put("renew",true);
        if (switchLanding) options.put("switch_landing",true);
        return options;
    }
}
