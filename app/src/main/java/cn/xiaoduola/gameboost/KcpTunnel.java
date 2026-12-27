package cn.xiaoduola.gameboost;

import android.net.ConnectivityManager;
import android.net.LinkProperties;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkRequest;
import android.net.VpnService;
import android.os.ParcelFileDescriptor;
import android.os.SystemClock;
import android.system.Os;
import android.system.OsConstants;
import cn.duola.kernel.mobilev2.Client;
import cn.duola.kernel.mobilev2.Mobilev2;
import org.json.JSONObject;
import java.io.FileDescriptor;
import java.io.IOException;
import java.net.InetAddress;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Objects;
import java.util.HashSet;
import java.util.List;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLongArray;

/** Keeps the VPN interface and one lease stable while the physical paths change. */
final class KcpTunnel implements AutoCloseable {
    private static final long RECONCILE_MS = 100;
    private static final long RETRY_MS = 500;
    private final VpnService service;
    private final ConnectivityManager connectivity;
    private volatile DeviceClient.Route route;
    private final Phoenix phoenix;
    private final IngressObserver ingressObserver;
    private final ConnectionDiagnostics.Trace diagnostics;
    private final FailbackDiagnostics failback;
    final GameTrafficDiagnostics gameTraffic;
    private final GameSelection observedGames;
    private int diagnosticActiveSlot = -1;
    private int diagnosticGeneration = -1;
    private int diagnosticRound = 1;
    private int diagnosticPhysical=-1, diagnosticStaleSlot=-1;
    private final ParcelFileDescriptor tun;
    private final Client client;
    private final TunnelTasks tasks;
    private final Object pathChanges = new Object();
    private final AtomicLongArray degradedSince = new AtomicLongArray(2);
    private final NetworkRecovery networkRecovery = new NetworkRecovery();
    private final Network[] observedNetworks = new Network[2];
    private final long[] observedSince = new long[2];
    private int initialPreferred, initialRetrySlot = -1;
    private long initialRetryAt;
    private final ProbeRound[] probeRounds = new ProbeRound[2];
    private final Path[] path = {new Path(), new Path()};
    private Network[] advertised = {};
    private Network singleNetwork;
    private ConnectivityManager.NetworkCallback cellularRequest;
    private final ConnectivityManager.NetworkCallback physicalChanges = new ConnectivityManager.NetworkCallback() {
        @Override public void onLost(Network network) {
            invalidate(network,null);
        }
        @Override public void onLinkPropertiesChanged(Network network,LinkProperties properties) {
            invalidate(network,properties);
        }
    };
    private boolean watchingPhysical;
    private long nextRequestAt;
    private boolean closed;

    private static final class Path {
        Network installed;
        Network wanted;
        LinkProperties link;
        long retryAt;
        long connectedAt;
        long revision;
        int generation;
        int startSequence, startRound;
        String switchReason="unknown";
        boolean timeoutObserved;
        long handshakeRtt = -1;
        DeviceClient.Endpoint endpoint;
        String address;
        boolean reportedReady;
        boolean reportedTimeout;
    }

    interface IngressObserver {
        void report(DeviceClient.Route route,DeviceClient.Endpoint endpoint,String address,Network network,boolean ok,long rtt);
        default ConnectionDiagnostics.Trace diagnostics() { return null; }
    }

    KcpTunnel(VpnService service, DeviceClient.Route route, GameSelection games,
              ConnectivityManager.NetworkCallback warmedCellular,
              TunnelTasks tasks,IngressObserver ingressObserver) throws Exception {
        this.service = service;
        this.tasks = tasks;
        this.route = route;
        this.ingressObserver = ingressObserver;
        this.diagnostics = ingressObserver.diagnostics();
        failback=new FailbackDiagnostics(diagnostics==null||diagnostics.device.isEmpty()?null:diagnostics::record);
        observedGames=games;
        gameTraffic=diagnostics==null||diagnostics.device.isEmpty()?null:
                new GameTrafficDiagnostics(diagnostics::record,games.primary().id,failback);
        phoenix = new Phoenix(route.endpoints);
        phoenix.relayConfigured=route.relayConfigured;
        phoenix.directEndpoint=route.directEndpoint;
        connectivity = service.getSystemService(ConnectivityManager.class);
        tun = TunnelConfig.build(service, route, games).establish();
        if (tun == null) throw new IOException("VPN 授权不可用");
        if (diagnostics!=null) diagnostics.interfaceEstablished();
        try {
            client = Mobilev2.newClient(tun.getFd(), route.kcpLease, route.kcpKey, route.ipv4(), route.mtu,
                    route.expiresAt, route.transportPolicy, this::onKernelEvent);
        } catch (Exception | LinkageError error) {
            tun.close();
            throw new IOException("无法启动 Duola 内核", error);
        }
        if (gameTraffic!=null) {
            try { client.enableGameMonitor(diagnostics.leaseReference()); }
            catch (RuntimeException | LinkageError unavailable) { /* Older adapters report a gap. */ }
        }
        client.setGoogleBillingEnabled(StartupSettings.googleBilling(service));
        cellularRequest = warmedCellular;
        try {
            connectivity.registerNetworkCallback(new NetworkRequest.Builder()
                    .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                    .addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN).build(),physicalChanges);
            watchingPhysical=true;
        } catch (RuntimeException ignored) { /* Periodic reconciliation also checks network identity. */ }
        tasks.repeat(() -> reconcile(0));
        tasks.repeat(() -> reconcile(1));
        tasks.repeat(() -> autoFailback(0));
        tasks.repeat(() -> autoFailback(1));
    }

    private void onKernelEvent(String kind, long slot, String reason, long atUnixMillis) {
        failback.signal(kind,slot,reason,SystemClock.elapsedRealtime());
        if ("PathDegraded".equals(kind) && slot>=0 && slot<path.length
                && (reason == null || !reason.startsWith("candidate "))) {
            degradedSince.set((int)slot, Math.max(1, SystemClock.elapsedRealtime()));
        }
    }

    private int degradedMask(long now, long[] idle) {
        int result = 0;
        for (int slot = 0; slot < idle.length; slot++) {
            long since = degradedSince.get(slot);
            if (since == 0) continue;
            if (idle[slot] >= 0 && now - idle[slot] > since) {
                // An authenticated reply newer than the event is evidence this
                // disturbance ended. Do not clear a concurrent newer event.
                if (!degradedSince.compareAndSet(slot, since, 0)) result |= 1 << slot;
            } else result |= 1 << slot;
        }
        return result;
    }

    boolean ready() { return client.ready(); }
    synchronized boolean recordActivePath() {
        if (diagnostics==null || closed) return false;
        int slot=(int)client.activeSlot();
        if (slot<0 || slot>=path.length || !client.pathReady(slot)) return false;
        Path active=path[slot];
        if (active.endpoint==null || (slot==diagnosticActiveSlot && active.generation==diagnosticGeneration)) return false;
        diagnosticActiveSlot=slot;
        diagnosticGeneration=active.generation;
        diagnosticInstalled("path_active",slot,active.handshakeRtt);
        return true;
    }

    /** Sample the active slot at observation time. This cannot attest to a packet's actual route. */
    synchronized void sampleDiagnosticPath(JSONObject data) {
        if (closed || client==null) return;
        try {
            int slot=(int)client.activeSlot();
            if (slot>=0 && slot<path.length && client.pathReady(slot)) describeInstalled(slot,data);
        } catch (RuntimeException ignored) { /* Monitoring must not affect probe outcomes. */ }
    }

    private void describeInstalled(int slot,JSONObject data) {
        Path installed=path[slot];
        if (installed.endpoint==null || installed.installed==null || installed.generation<1) return;
        try {
            data.put("slot",slot);
            data.put("path_generation",installed.generation);
            if (installed.startSequence>0) data.put("path_seq",installed.startSequence);
            // A failover candidate may already have advanced. Label only the installed socket.
            String direct=phoenix.directEndpoint;
            boolean same=!direct.isEmpty() && (direct.equals(installed.address)||direct.equals(installed.endpoint.address()));
            data.put("path",same?"direct":installed.endpoint.kind);
            data.put("endpoint_id",installed.endpoint.nodeId);
        } catch (org.json.JSONException ignored) { /* Optional metadata. */ }
    }

    private void diagnosticInstalled(String code,int slot,long rtt) {
        if (diagnostics==null || path[slot].endpoint==null) return;
        int round="path_active".equals(code) || "path_timeout".equals(code)
                ? diagnosticRound : path[slot].startRound;
        JSONObject data=ConnectionDiagnostics.fields("network",ConnectionDiagnostics.networkName(service,path[slot].installed),
                "round",round>0?round:null,"rtt_ms",rtt>=0?rtt:null);
        describeInstalled(slot,data);
        diagnostics.record(code,data);
    }

    private int diagnosticPath(String code,int slot,DeviceClient.Endpoint endpoint,Network network,
                               int round,int pathSequence,String stage) {
        if (diagnostics==null || endpoint==null) return 0;
        return diagnostics.record(code,ConnectionDiagnostics.fields("path",endpoint.kind,"endpoint_id",endpoint.nodeId,
                "slot",slot,"network",ConnectionDiagnostics.networkName(service,network),"round",round>0?round:null,
                "path_seq",pathSequence>0?pathSequence:null,"stage",stage));
    }

    static String pathFailure(String stage,Exception error) {
        // mobilev2 SetPath waits for challenge and Ready. Only its own deadline
        // is a handshake timeout. Never persist exception text or endpoint addresses.
        return "install".equals(stage) && "context deadline exceeded".equals(error.getMessage())
                ? "handshake_timeout" : "handshake_failed";
    }

    private void observePathTimeout(int slot) {
        Path current=path[slot];
        if (current.timeoutObserved) return;
        current.timeoutObserved=true;
        // An installed slot already passed SetPath, even if the first readiness poll missed it.
        diagnosticInstalled("path_timeout",slot,-1);
    }
    boolean closed() { return client.closed(); }
    long uploadBytes() { return client.uploadBytes(); }
    long downloadBytes() { return client.downloadBytes(); }

    // Read only the existing transport counters and the installed socket.
    // Never forward raw telemetry, IPs, or a prospective Phoenix candidate.
    UsageDiagnostics.Frame usageFrame(long now,boolean ready) {
        if (client==null) return null;
        int slot,generation;
        synchronized (this) {
            if (closed) return null;
            slot=(int)client.activeSlot();
            generation=slot>=0 && slot<path.length?path[slot].generation:-1;
        }
        // A native read can overlap a same-slot reinstall. Keep the potentially
        // blocking read outside the path lock and discard any crossed observation.
        JSONObject metrics;
        try { metrics=new JSONObject(client.telemetryJSON()); }
        catch (org.json.JSONException | RuntimeException | LinkageError unavailable) { metrics=new JSONObject(); }
        synchronized (this) {
            long measuredAt=SystemClock.elapsedRealtime();
            if (closed || measuredAt-now>UsageDiagnostics.MAX_SPAN_MS || slot!=client.activeSlot()
                    || slot!=metrics.optInt("active_slot",slot)
                    || (generation>=0 && generation!=path[slot].generation)) return null;
            String physical=switch(diagnosticPhysical) {
                case -1 -> "unknown";
                case 0 -> "offline";
                case NetworkRecovery.WIFI -> "wifi";
                case NetworkRecovery.CELL -> "cellular";
                default -> (diagnosticPhysical&NetworkRecovery.BOTH)==NetworkRecovery.BOTH?"dual":"other";
            };
            UsageDiagnostics.Link link=null;
            long idle=-1;
            if (slot>=0 && slot<path.length && path[slot].installed!=null) {
                idle=client.pathIdleMillis(slot);
                JSONObject data=new JSONObject();
                describeInstalled(slot,data);
                if (data.has("path_generation")) {
                    Path p=path[slot];
                    link=new UsageDiagnostics.Link(slot,p.generation,p.startSequence,data.optString("path","unknown"),
                            p.endpoint.nodeId,ConnectionDiagnostics.networkName(service,p.installed),p.switchReason);
                }
            }
            return new UsageDiagnostics.Frame(measuredAt,metrics.optBoolean("ready",ready),physical,link,
                    metrics.has("upload_bytes")?metrics.optLong("upload_bytes",-1):client.uploadBytes(),
                    metrics.has("download_bytes")?metrics.optLong("download_bytes",-1):client.downloadBytes(),
                    metrics.optLong("retrans_sent",-1),metrics.optLong("tun_write_failures",-1),
                    metrics.optLong("local_drops",-1),idle,slot>=0 && diagnosticStaleSlot==slot);
        }
    }

    void observeBusiness(UsageDiagnostics.Frame frame,UsageDiagnostics.Probe probe) {
        failback.observe(frame,probe);
        if (gameTraffic==null) return;
        JSONObject sample=GameTrafficReader.sample(client,connectivity,service,observedGames);
        // UID lookup may overlap a network switch. Discard ambiguous intervals.
        synchronized(this){
            if(closed)return;
            var link=frame.link();
            if(SystemClock.elapsedRealtime()-frame.at()>UsageDiagnostics.MAX_SPAN_MS
                    || link==null || link.slot()!=client.activeSlot()
                    || link.generation()!=path[link.slot()].generation) sample=null;
        }
        gameTraffic.observe(frame,probe,sample);
    }

    void endMonitoring(long now) {
        if (gameTraffic!=null) gameTraffic.close(now);
        if (failback!=null) failback.close(now);
    }

    /** Start the loading grace once, after the first warmup gate has passed. */
    synchronized void markConnected(long now) {
        if (!closed) {
            diagnosticRound=0;
            initialPreferred = 0;
            initialRetrySlot = -1;
            phoenix.connected(now);
            failback.connected(now);
        }
    }

    synchronized void checkNetwork(long now) {
        if (!closed) networkRecovery.checkNow(now);
    }

    synchronized boolean retryInitialPath() {
        if (closed) return false;
        int slot = (int)client.activeSlot();
        Network previous = slot >= 0 ? path[slot].installed : NetworkPaths.underlying(service);
        Network retry = NetworkPaths.alternative(service, previous);
        if (retry == null) return false;
        initialPreferred = NetworkPaths.type(connectivity, retry);
        if (initialPreferred == 0) return false;
        initialRetrySlot = initialPreferred == NetworkRecovery.CELL ? 1 : 0;
        initialRetryAt = SystemClock.elapsedRealtime();
        diagnosticRound=2;
        path[initialRetrySlot].retryAt = 0;
        return true;
    }

    synchronized boolean initialPathReady() {
        int slot = (int)client.activeSlot();
        return slot >= 0 && path[slot].connectedAt >= initialRetryAt
                && NetworkPaths.type(connectivity, path[slot].installed) == initialPreferred && client.pathReady(slot);
    }

    synchronized NetworkRecovery.Status networkStatus(long now) {
        if (closed) return NetworkRecovery.Status.NORMAL;
        Network wifi = NetworkPaths.underlying(service, NetworkCapabilities.TRANSPORT_WIFI);
        Network cell = NetworkPaths.underlying(service, NetworkCapabilities.TRANSPORT_CELLULAR);
        Network preferred = NetworkPaths.underlying(service);
        int physical = NetworkPaths.type(connectivity, wifi) | NetworkPaths.type(connectivity, cell)
                | NetworkPaths.type(connectivity, preferred);
        int healthy = 0, unhealthy = 0, active = 0;
        int activeSlot = (int)client.activeSlot();
        long[] age = {client.pathIdleMillis(0), client.pathIdleMillis(1)};
        int degraded = degradedMask(now, age);
        diagnosticPhysical=physical;
        diagnosticStaleSlot=-1;
        for (int slot = 0; slot < path.length; slot++) {
            Path sample = path[slot];
            Network expected = slot == 0 ? (wifi != null ? wifi
                    : NetworkPaths.type(connectivity, preferred) == NetworkRecovery.OTHER ? preferred : null) : cell;
            if (!Objects.equals(expected, observedNetworks[slot])) {
                observedNetworks[slot] = expected;
                observedSince[slot] = now;
            }
            int link = isAvailable(sample.installed) ? NetworkPaths.type(connectivity, sample.installed) : 0;
            if (slot == activeSlot) active = link;
            long idle = age[slot];
            boolean stale = idle >= Phoenix.ESCAPE_MS || idle >= 1000 && (degraded & (1 << slot)) != 0;
            if (stale && slot==activeSlot) diagnosticStaleSlot=slot;
            if (link != 0 && client.pathReady(slot) && idle >= 0 && !stale) healthy |= link;
            else if (link != 0 && stale) unhealthy |= link;
            if (expected != null && now - observedSince[slot] >= Phoenix.FIRST_HANDSHAKE_MS)
                unhealthy |= NetworkPaths.type(connectivity, expected) & ~healthy;
        }
        return networkRecovery.update(now, StartupSettings.dualNetwork(service), physical, healthy, unhealthy, active);
    }

    synchronized void refreshGoogleBilling() {
        if (!closed) client.setGoogleBillingEnabled(StartupSettings.googleBilling(service));
    }

    synchronized void notifyGameStarted() {
        if (!closed) client.notifyGameStarted();
    }

    synchronized void updateRoute(DeviceClient.Route next) {
        if (!route.sameTunnel(next)) throw new IllegalArgumentException("租约身份已改变");
        for (ProbeRound round:probeRounds) if (round!=null) {
            for (Map.Entry<Long,ProbeCandidate> candidate:round.candidates.entrySet())
                if (!next.endpoints.contains(candidate.getValue().endpoint)) {
                    client.cancelRelayProbe(candidate.getKey());
                    failback.stage(candidate.getValue().evidence,"candidate_no_result","revoked",-1);
                }
        }
        client.setExpiry(next.expiresAt);
        phoenix.update(next.endpoints);
        phoenix.relayConfigured=next.relayConfigured;
        phoenix.directEndpoint=next.directEndpoint;
        route=next;
    }

    boolean maintenanceWarning() { return route.maintenanceWarning; }
    String maintenanceMessage() { return route.maintenanceMessage; }
    synchronized String connectionDescription() {
        int active=(int)client.activeSlot();
        if (active < 0 || active >= path.length || !client.pathReady(active)) active=-1;
        return phoenix.description(active,new long[]{client.pathIdleMillis(0),client.pathIdleMillis(1)},
                SystemClock.elapsedRealtime(),active>=0 && probeRounds[active]!=null);
    }

    /** Pure per-slot policy. Socket replacement never owns the TUN or the shared Go client. */
    static final class Phoenix {
        static final long FIRST_HANDSHAKE_MS=4500;
        static final long ESCAPE_MS=5500;
        static final long FIRST_FAILBACK_MS=12000;
        static final long FAILBACK_MS=15000;
        static final class Cooldown { long interval, until; }
        final Map<DeviceClient.Endpoint,Cooldown> cooldowns=new HashMap<>();
        static final class Attempt {
            DeviceClient.Endpoint endpoint;
            String remoteAddress;
            long startedAt;
            boolean started;
            long probeAt;
            long probeInterval=FAILBACK_MS;
            long returnedAt=-1;
            boolean everRelayed;
            boolean authenticated;
            final HashSet<DeviceClient.Endpoint> tried=new HashSet<>();
        }
        private List<DeviceClient.Endpoint> candidates;
        final Attempt[] slots={new Attempt(),new Attempt()};
        boolean everReady;
        private long connectedAt=-1;
        boolean relayConfigured;
        private boolean relayForDiagnostics;
        String directEndpoint="";
        Phoenix(List<DeviceClient.Endpoint> candidates) { update(candidates); }
        void connected(long now) { if (connectedAt<0) connectedAt=now; }
        void update(List<DeviceClient.Endpoint> next) {
            candidates=DeviceClient.relayFirst(next);
            relayForDiagnostics=hasRelay();
            cooldowns.keySet().retainAll(next);
            // Keep selected endpoints even when a fresh snapshot omits them: a healthy
            // authenticated socket may continue until it fails or its lease expires.
        }
        private List<DeviceClient.Endpoint> handshakeCandidates(int slot) {
            return slots[slot].authenticated?candidates:DeviceClient.directFirst(candidates);
        }
        DeviceClient.Endpoint begin(int slot,long now) {
            Attempt current=slots[slot];
            List<DeviceClient.Endpoint> available=handshakeCandidates(slot);
            if (!available.contains(current.endpoint))
                current.endpoint=available.isEmpty()?null:available.get(0);
            current.started=true; current.startedAt=now;
            return current.endpoint;
        }
        boolean observe(int slot,long idle) {
            if (idle<0 || idle>=ESCAPE_MS) return false;
            everReady=true;
            slots[slot].authenticated=true;
            if (slots[slot].endpoint!=null && !isDirect(slot)) slots[slot].everRelayed=true;
            slots[slot].tried.clear();
            return true;
        }
        boolean timedOut(int slot,long now,long idle) {
            if (observe(slot,idle)) return false;
            Attempt current=slots[slot];
            return current.started && (idle>=ESCAPE_MS
                    || now-current.startedAt >= handshakeTimeout(slot));
        }
        long handshakeTimeout(int slot) {
            return slots[slot].authenticated ? ESCAPE_MS : FIRST_HANDSHAKE_MS;
        }
        boolean hasAlternatives(int slot) {
            List<DeviceClient.Endpoint> available=handshakeCandidates(slot);
            return available.size()>1 || !available.contains(slots[slot].endpoint);
        }
        DeviceClient.Endpoint advance(int slot,long now,long[] idle) {
            List<DeviceClient.Endpoint> candidates=handshakeCandidates(slot);
            Attempt current=slots[slot], other=slots[1-slot];
            if (current.returnedAt>=0 && now-current.returnedAt<30000) {
                Cooldown cooldown=cooldowns.computeIfAbsent(current.endpoint,key -> new Cooldown());
                cooldown.interval=Math.min(60000,Math.max(FAILBACK_MS,cooldown.interval*2));
                cooldown.until=now+cooldown.interval;
            }
            current.returnedAt=-1;
            current.probeAt=0;
            current.probeInterval=FAILBACK_MS;
            if (candidates.isEmpty()) {
                current.endpoint=null;
                current.started=false;
                return null;
            }
            if (current.endpoint!=null) current.tried.add(current.endpoint);
            DeviceClient.Endpoint next=null;
            if (other.endpoint!=null && candidates.contains(other.endpoint) && !current.tried.contains(other.endpoint)
                    && observe(1-slot,idle[1-slot])) next=other.endpoint;
            int start=candidates.indexOf(current.endpoint);
            for (int pass=0;next==null && pass<2;pass++) {
                for (int step=1;step<=candidates.size();step++) {
                    DeviceClient.Endpoint candidate=candidates.get(Math.floorMod(start+step,candidates.size()));
                    if (!current.tried.contains(candidate) && (pass==1 || !candidate.equals(other.endpoint))) {
                        next=candidate; break;
                    }
                }
            }
            if (next==null) {
                current.tried.clear();
                next=candidates.get(Math.floorMod(start+1,candidates.size()));
            }
            current.endpoint=next;
            current.started=false;
            return next;
        }
        boolean canFailback(int slot,long[] idle) {
            return hasRelay() && idle[slot]>=0 && idle[slot]<ESCAPE_MS && slots[slot].endpoint!=null
                    && isDirect(slot);
        }
        boolean isDirect(int slot) {
            Attempt current=slots[slot];
            return (!directEndpoint.isEmpty() && (directEndpoint.equals(current.remoteAddress)
                    || (current.endpoint!=null && directEndpoint.equals(current.endpoint.address()))))
                    || (current.endpoint!=null && "direct".equals(current.endpoint.kind));
        }
        private boolean hasRelay() {
            return candidates.stream().anyMatch(endpoint -> "relay".equals(endpoint.kind));
        }
        List<DeviceClient.Endpoint> probesDue(int slot,long now,long[] idle) {
            Attempt current=slots[slot];
            if (connectedAt<0) return List.of();
            if (current.returnedAt>=0 && now-current.returnedAt>=60000 && observe(slot,idle[slot])) {
                cooldowns.remove(current.endpoint);
                current.returnedAt=-1;
            }
            if (!canFailback(slot,idle)) {
                current.probeAt=0; current.probeInterval=FAILBACK_MS; return List.of();
            }
            if (current.probeAt==0)
                current.probeAt=current.everRelayed?now+FAILBACK_MS:Math.max(now,connectedAt+FIRST_FAILBACK_MS);
            if (now<current.probeAt) return List.of();
            current.probeAt=now+current.probeInterval;
            current.probeInterval=Math.min(60000,current.probeInterval*2);
            List<DeviceClient.Endpoint> due=new ArrayList<>();
            for (DeviceClient.Endpoint endpoint:candidates) {
                Cooldown cooldown=cooldowns.get(endpoint);
                if ("relay".equals(endpoint.kind) && (cooldown==null || now>=cooldown.until)) due.add(endpoint);
            }
            return due;
        }
        void returned(int slot,DeviceClient.Endpoint endpoint,long now) {
            Attempt current=slots[slot];
            current.endpoint=endpoint; current.started=true; current.startedAt=now;
            current.remoteAddress=null;
            current.returnedAt=now; current.probeAt=0; current.tried.clear();
            current.everRelayed=true;
            current.authenticated=true;
            current.probeInterval=FAILBACK_MS;
        }
        String description(int active,long[] idle,long now,boolean probing) {
            int healthy=0;
            boolean activeHealthy=false;
            for (int slot=0;slot<slots.length;slot++) {
                if (!observe(slot,idle[slot]) || slots[slot].endpoint==null) continue;
                healthy++;
                if (slot==active) activeHealthy=true;
            }
            if (!activeHealthy) return everReady?"不死鸟护航 · 正在切换入口":"正在验证候选入口";
            if (!isDirect(active)) return healthy==2?"隧道已连接 · 中转护航 · 双通道":"隧道已连接 · 中转护航";

            boolean relayAvailable=hasRelay();
            if (slots[active].everRelayed && (relayConfigured || relayAvailable))
                return "不死鸟护航 · 已直连落地";
            if (relayAvailable) {
                if (probing || connectedAt<0 || now-connectedAt<FIRST_FAILBACK_MS)
                    return "隧道已连接 · 通道优化中";
                return "隧道已连接 · 直连落地 · 等待回巢";
            }
            return healthy==2?"隧道已连接 · 直连落地 · 双通道":"隧道已连接 · 直连落地 · 单通道";
        }

        static boolean discoveryExpired(long elapsed, boolean committing) {
            return !committing && elapsed>=FIRST_HANDSHAKE_MS;
        }
    }

    private Network desiredNetwork(int slot) {
        Network wifi = NetworkPaths.underlying(service, NetworkCapabilities.TRANSPORT_WIFI);
        Network cell = NetworkPaths.underlying(service, NetworkCapabilities.TRANSPORT_CELLULAR);
        boolean dual = StartupSettings.dualNetwork(service);
        int forced = initialPreferred != 0 ? initialPreferred : networkRecovery.preferred();
        updateCellularRequest((dual && (wifi != null || cellularRequest != null))
                || forced == NetworkRecovery.CELL || (forced == NetworkRecovery.WIFI
                && client.activeSlot() == 1 && isAvailable(path[1].installed)));
        if (forced != 0) {
            Network target = switch (forced) {
                case NetworkRecovery.WIFI -> wifi;
                case NetworkRecovery.CELL -> cell;
                default -> NetworkPaths.underlying(service);
            };
            if (target != null) {
                int desired = forced == NetworkRecovery.CELL ? 1 : 0;
                if (slot == desired) return target;
                // Do not remove the old active path until the target has authenticated and taken over.
                if (client.activeSlot() == slot && isAvailable(path[slot].installed))
                    return path[slot].installed;
                return null;
            }
        }
        if (dual && wifi != null && cell != null) {
            singleNetwork = null;
            return slot == 0 ? wifi : cell;
        }
        Network preferred = NetworkPaths.underlying(service);
        if (!dual) {
            if (!isAvailable(singleNetwork)) {
                singleNetwork = preferred;
                for (int i = 0; i < path.length; i++) {
                    if (isAvailable(path[i].installed) && client.pathReady(i)) {
                        singleNetwork = path[i].installed;
                        if (singleNetwork.equals(preferred)) break;
                    }
                }
            }
            preferred = singleNetwork;
        } else singleNetwork = null;
        boolean cellular = preferred != null && preferred.equals(cell);
        return slot == (cellular ? 1 : 0) ? preferred : null;
    }

    private boolean isAvailable(Network network) {
        if (network == null) return false;
        NetworkCapabilities caps = connectivity.getNetworkCapabilities(network);
        return caps != null && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN);
    }

    static ConnectivityManager.NetworkCallback warmCellular(VpnService service) {
        if (!StartupSettings.dualNetwork(service)
                || NetworkPaths.underlying(service, NetworkCapabilities.TRANSPORT_WIFI)==null) return null;
        return requestCellular(service.getSystemService(ConnectivityManager.class));
    }

    private static ConnectivityManager.NetworkCallback requestCellular(ConnectivityManager connectivity) {
        ConnectivityManager.NetworkCallback callback = new ConnectivityManager.NetworkCallback();
        try {
            connectivity.requestNetwork(new NetworkRequest.Builder()
                    .addTransportType(NetworkCapabilities.TRANSPORT_CELLULAR)
                    .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET).build(), callback);
            return callback;
        } catch (RuntimeException error) {
            return null;
        }
    }

    static void releaseCellular(ConnectivityManager connectivity, ConnectivityManager.NetworkCallback callback) {
        try { connectivity.unregisterNetworkCallback(callback); }
        catch (IllegalArgumentException ignored) { }
    }

    private void updateCellularRequest(boolean wanted) {
        if (!wanted) {
            if (cellularRequest != null) releaseCellular(connectivity,cellularRequest);
            cellularRequest = null;
            return;
        }
        long now = SystemClock.elapsedRealtime();
        if (cellularRequest != null || now < nextRequestAt) return;
        cellularRequest = requestCellular(connectivity);
        if (cellularRequest==null) nextRequestAt = now + 15000;
    }

    private long reconcile(int slot) {
        synchronized (this) { if (closed) return 0; }
        refresh(slot);
        return RECONCILE_MS;
    }

    private static boolean sameLink(LinkProperties left,LinkProperties right) {
        if (left == null || right == null) return left == right;
        return Objects.equals(left.getInterfaceName(),right.getInterfaceName())
                && left.getLinkAddresses().equals(right.getLinkAddresses());
    }

    private synchronized void invalidate(Network network,LinkProperties properties) {
        if (closed) return;
        for (int slot=0;slot<path.length;slot++) {
            Path current=path[slot];
            if (network.equals(current.installed) && (properties==null || !sameLink(current.link,properties)))
                removePath(slot);
        }
        advertise();
    }

    private void removePath(int slot) {
        cancelProbeRound(slot);
        reportReady(slot);
        client.removePath(slot);
        Path current=path[slot];
        current.revision++;
        current.installed=null;
        current.link=null;
        current.retryAt=0;
        current.endpoint=null;
        current.address=null;
        current.handshakeRtt=-1;
    }

    private static final class ProbeCandidate {
        final DeviceClient.Endpoint endpoint;
        final String address;
        final FailbackDiagnostics.Candidate evidence;
        ProbeCandidate(DeviceClient.Endpoint endpoint,String address,FailbackDiagnostics.Candidate evidence) {
            this.endpoint=endpoint; this.address=address; this.evidence=evidence;
        }
    }
    private static final class ProbeRound {
        final Network network;
        final LinkProperties link;
        final DeviceClient.Endpoint parent;
        final long connectedAt, startedAt;
        final Map<Long,ProbeCandidate> candidates=new LinkedHashMap<>();
        long committing;
        FailbackDiagnostics.Round evidence;
        ProbeRound(Path path,long now) {
            network=path.installed; link=path.link; parent=path.endpoint;
            connectedAt=path.connectedAt; startedAt=now;
        }
    }
    private void cancelProbeRound(int slot) { cancelProbeRound(slot,"replaced"); }
    private void cancelProbeRound(int slot,String reason) {
        ProbeRound round=probeRounds[slot];
        probeRounds[slot]=null;
        if (round!=null) {
            for (long id:round.candidates.keySet()) client.cancelRelayProbe(id);
            failback.end(round.evidence,reason,SystemClock.elapsedRealtime());
        }
    }
    private long autoFailback(int slot) {
        synchronized (this) {
            if (closed) return 0;
            long now=SystemClock.elapsedRealtime();
            long[] idle={client.pathIdleMillis(0),client.pathIdleMillis(1)};
            ProbeRound round=probeRounds[slot];
            Path current=path[slot];
            if (round!=null) {
                if (round.committing!=0) {
                    ProbeCandidate committing=round.candidates.get(round.committing);
                    if (committing==null || !route.endpoints.contains(committing.endpoint)) {
                        cancelProbeRound(slot,"revoked"); return RECONCILE_MS;
                    }
                }
                if (!phoenix.canFailback(slot,idle) || current.connectedAt!=round.connectedAt
                        || !Objects.equals(current.installed,round.network)
                        || !sameLink(round.link,connectivity.getLinkProperties(round.network))
                        || Phoenix.discoveryExpired(now-round.startedAt,round.committing!=0)) {
                    String reason=current.connectedAt!=round.connectedAt?"replaced":
                            !Objects.equals(current.installed,round.network)?"network_changed":
                            !phoenix.isDirect(slot)?"non_direct":idle[slot]<0||idle[slot]>=Phoenix.ESCAPE_MS?"not_ready":
                            Phoenix.discoveryExpired(now-round.startedAt,round.committing!=0)?"timeout":"changed";
                    cancelProbeRound(slot,reason); return RECONCILE_MS;
                }
                // A committed challenge has its own bounded native handshake.
                // The discovery deadline must not cancel it midway through.
                if (round.committing!=0) return RECONCILE_MS;
                long best=0,rtt=Long.MAX_VALUE;
                for (Map.Entry<Long,ProbeCandidate> entry:round.candidates.entrySet()) {
                    if (!route.endpoints.contains(entry.getValue().endpoint)) { client.cancelRelayProbe(entry.getKey()); continue; }
                    long sample=client.relayProbeRTTMillis(entry.getKey());
                    if (sample>=0) failback.stage(entry.getValue().evidence,"candidate_challenge_ok",null,sample);
                    if (sample>=0 && sample<rtt) { best=entry.getKey(); rtt=sample; }
                }
                if (best!=0) {
                    long selected=best, measured=rtt;
                    round.committing=selected;
                    failback.stage(round.candidates.get(selected).evidence,"candidate_selected",null,measured);
                    tasks.execute(() -> commitRelayProbe(slot,round,selected,measured));
                }
            } else {
                List<DeviceClient.Endpoint> due=phoenix.probesDue(slot,now,idle);
                if (due.isEmpty() || current.installed==null) {
                    if (diagnostics!=null && current.installed!=null && phoenix.connectedAt>=0)
                        failback.waiting(slot,current.generation,now,phoenix.slots[slot].probeAt,
                                phoenix.relayForDiagnostics,phoenix.relayConfigured,phoenix.isDirect(slot),
                                idle[slot]>=0 && idle[slot]<Phoenix.ESCAPE_MS);
                    return RECONCILE_MS;
                }
                ProbeRound next=new ProbeRound(current,now); probeRounds[slot]=next;
                next.evidence=failback.start(slot,current.generation,now,phoenix.slots[slot].probeAt,due.size());
                // Each candidate resolves and starts independently; a dead DNS name
                // cannot serialize the pool or hold either live-path worker.
                for (DeviceClient.Endpoint endpoint:due) tasks.execute(() -> startRelayProbe(slot,next,endpoint));
            }
        }
        return RECONCILE_MS;
    }

    private void commitRelayProbe(int slot, ProbeRound round, long id, long rtt) {
        synchronized (pathChanges) {
            ProbeCandidate candidate;
            synchronized (this) {
                if (closed || probeRounds[slot]!=round || path[slot].connectedAt!=round.connectedAt) return;
                candidate=round.candidates.get(id);
                if (candidate==null || !route.endpoints.contains(candidate.endpoint)) return;
            }
            try {
                failback.stage(candidate.evidence,"failback_commit_started",null,rtt);
                client.commitRelayProbe(id);
            } catch (Exception error) {
                synchronized (this) {
                    if (probeRounds[slot]==round) {
                        failback.stage(candidate.evidence,"failback_commit_failed",
                                error instanceof java.net.SocketTimeoutException || "context deadline exceeded".equals(error.getMessage())
                                        ?"commit_timeout":"commit",-1);
                        round.candidates.remove(id);
                        round.committing=0;
                    }
                }
                return;
            }
            synchronized (this) {
                if (closed) return;
                Path current=path[slot];
                if (probeRounds[slot]!=round || current.connectedAt!=round.connectedAt
                        || !route.endpoints.contains(candidate.endpoint)) {
                    failback.end(round.evidence,"superseded",SystemClock.elapsedRealtime());
                    removePath(slot);
                    advertise();
                    return;
                }
                long now=SystemClock.elapsedRealtime();
                degradedSince.set(slot, 0);
                current.endpoint=candidate.endpoint;
                current.address=candidate.address;
                current.generation++;
                current.startSequence=current.startRound=0;
                current.switchReason="failback";
                current.timeoutObserved=false;
                current.connectedAt=now;
                current.handshakeRtt=rtt;
                current.reportedReady=false;
                current.reportedTimeout=false;
                phoenix.returned(slot,candidate.endpoint,now);
                failback.committed(candidate.evidence,current.generation,now);
                phoenix.slots[slot].remoteAddress=candidate.address;
                reportReady(slot);
                cancelProbeRound(slot);
            }
        }
    }
    private void startRelayProbe(int slot,ProbeRound round,DeviceClient.Endpoint endpoint) {
        FailbackDiagnostics.Candidate evidence=round.evidence==null?null:
                failback.prepare(round.evidence,endpoint.nodeId,ConnectionDiagnostics.networkName(service,round.network));
        String stage="resolve";
        try {
            InetAddress ip=publicEndpoint(round.network,endpoint);
            failback.stage(evidence,"candidate_resolved",null,-1);
            stage="socket";
            FileDescriptor fd=Os.socket(OsConstants.AF_INET,OsConstants.SOCK_DGRAM,OsConstants.IPPROTO_UDP);
            try (ParcelFileDescriptor descriptor=ParcelFileDescriptor.dup(fd)) {
                stage="protect";
                if (!service.protect(descriptor.getFd())) {
                    failback.stage(evidence,"candidate_prepare_failed",stage,-1);
                    return;
                }
                stage="bind";
                round.network.bindSocket(fd);
                stage="connect";
                Os.connect(fd,ip,endpoint.port);
                synchronized (this) {
                    stage="network_changed";
                    if (closed || probeRounds[slot]!=round || !route.endpoints.contains(endpoint)
                            || !sameLink(round.link,connectivity.getLinkProperties(round.network))) {
                        failback.stage(evidence,"candidate_prepare_failed",closed?"stopped":
                                probeRounds[slot]!=round?"replaced":!route.endpoints.contains(endpoint)?"revoked":stage,-1);
                        return;
                    }
                    stage="start";
                    long id=client.startRelayProbe(slot,descriptor.getFd());
                    round.candidates.put(id,new ProbeCandidate(endpoint,ip.getHostAddress()+":"+endpoint.port,evidence));
                    stage=null;
                    failback.stage(evidence,"candidate_started",null,-1);
                }
            } finally { Os.close(fd); }
        } catch (Exception ignored) {
            if (stage!=null) failback.stage(evidence,"candidate_prepare_failed",stage,-1);
        }
    }

    private void reportReady(int slot) {
        Path current=path[slot];
        if (current.installed==null || current.reportedReady) return;
        if (!client.pathReady(slot)) return;
        long rtt=current.handshakeRtt;
        current.reportedReady=true;
        phoenix.everReady=true;
        diagnosticInstalled("handshake_ok",slot,rtt);
        reportIngress(current,true,rtt);
    }

    private void refresh(int slot) {
        Network wanted=null;
        DeviceClient.Endpoint endpoint=null;
        int round=0,pathSequence=0;
        String stage="resolve";
        String switchReason="unknown";
        boolean observed=false;
        try {
            LinkProperties link;
            long revision;
            boolean promoteExisting;
            synchronized (this) {
                if (closed) return;
                wanted = desiredNetwork(slot);
                Path current = path[slot];
                if (!Objects.equals(current.wanted,wanted)) current.retryAt=0;
                current.wanted=wanted;
                link=wanted==null?null:connectivity.getLinkProperties(wanted);
                long now = SystemClock.elapsedRealtime();
                long[] idle={client.pathIdleMillis(0),client.pathIdleMillis(1)};
                int activeSlot=(int)client.activeSlot();
                int degraded=degradedMask(now,idle);
                boolean activeTimedOut=activeSlot>=0 && activeSlot<idle.length
                        && (idle[activeSlot]>=Phoenix.ESCAPE_MS || idle[activeSlot]>=1000 && (degraded&(1<<activeSlot))!=0);
                boolean revalidate = initialRetrySlot == slot && wanted != null;
                boolean preferThis = networkRecovery.preferred() != 0
                        && networkRecovery.preferred() == NetworkPaths.type(connectivity, wanted);
                promoteExisting=activeSlot!=slot && client.pathReady(slot)
                        && (!client.ready() || activeTimedOut || preferThis);
                switchReason=activeTimedOut?"path_timeout":preferThis?"preferred":
                        promoteExisting?"unready":current.generation>0?"reinstalled":"unknown";
                phoenix.observe(0,idle[0]); phoenix.observe(1,idle[1]);
                if (current.installed != null) {
                    reportReady(slot);
                    boolean sameNetwork=current.installed.equals(wanted) && sameLink(current.link,link);
                    if (sameNetwork) {
                        boolean signalled=idle[slot]>=1000 && (degraded&(1<<slot))!=0;
                        boolean timeout=signalled || phoenix.timedOut(slot,now,idle[slot]);
                        boolean genuineTimeout=timeout && (idle[slot]>=0 || now-current.connectedAt>=phoenix.handshakeTimeout(slot));
                        Path other=path[1-slot];
                        boolean otherHealthy=Objects.equals(other.address,current.address)
                                && idle[1-slot]>=0 && idle[1-slot]<Phoenix.ESCAPE_MS;
                        // Sibling health affects ingress penalties, not the observation of this slot.
                        if (genuineTimeout) observePathTimeout(slot);
                        if (genuineTimeout && !otherHealthy && !current.reportedTimeout) {
                            current.reportedTimeout=true;
                            reportIngress(current,false,0);
                        }
                        boolean escape=genuineTimeout && (client.activeSlot()==slot || phoenix.hasAlternatives(slot));
                        if (now<current.retryAt) return;
                        if (!revalidate && client.pathReady(slot) && !escape && !promoteExisting) return;
                        if (!revalidate && !promoteExisting && !networkRecovery.testingDual()
                                && activeSlot!=slot && client.ready() && !activeTimedOut) return;
                        if (!promoteExisting) phoenix.advance(slot,now,idle);
                    } else {
                        switchReason="network_changed";
                        removePath(slot);
                        advertise();
                    }
                }
                if (wanted == null || now < current.retryAt) return;
                endpoint=phoenix.begin(slot,now);
                if (endpoint==null) return;
                revision=current.revision;
                round=diagnosticRound;
            }
            // Each slot has a separate worker, so a slow DNS response cannot hold the other up.
            pathSequence=diagnosticPath("handshake_started",slot,endpoint,wanted,round,0,null);
            InetAddress ip = publicEndpoint(wanted,endpoint);
            stage="socket";
            FileDescriptor fd = Os.socket(OsConstants.AF_INET, OsConstants.SOCK_DGRAM, OsConstants.IPPROTO_UDP);
            try (ParcelFileDescriptor descriptor = ParcelFileDescriptor.dup(fd)) {
                if (!service.protect(descriptor.getFd())) throw new IOException("无法保护 Duola 套接字");
                stage="bind";
                wanted.bindSocket(fd);
                stage="connect";
                Os.connect(fd, ip, endpoint.port);
                synchronized (pathChanges) {
                    synchronized (this) {
                        if (closed || revision!=path[slot].revision || !wanted.equals(desiredNetwork(slot))
                                || !sameLink(link,connectivity.getLinkProperties(wanted))) return;
                    }
                    stage="install";
                    long started=SystemClock.elapsedRealtime();
                    client.setPath(slot, descriptor.getFd());
                    synchronized (this) {
                    if (closed) return;
                    if (revision!=path[slot].revision || !wanted.equals(desiredNetwork(slot))
                            || !sameLink(link,connectivity.getLinkProperties(wanted))) {
                        removePath(slot);
                        advertise();
                        return;
                    }
                    cancelProbeRound(slot);
                    path[slot].installed = wanted;
                    path[slot].link = link;
                    Path installed=path[slot];
                    installed.endpoint=endpoint;
                    installed.address=ip.getHostAddress()+":"+endpoint.port;
                    phoenix.slots[slot].remoteAddress=installed.address;
                    installed.generation++;
                    installed.startSequence=pathSequence;
                    installed.startRound=round;
                    installed.switchReason=switchReason;
                    installed.timeoutObserved=false;
                    installed.connectedAt=SystemClock.elapsedRealtime();
                    installed.handshakeRtt=Math.max(1,installed.connectedAt-started);
                    if (initialRetrySlot == slot) initialRetrySlot = -1;
                    installed.reportedReady=false;
                    installed.reportedTimeout=false;
                    observed=true;
                    if (round>0) diagnosticInstalled("path_installed",slot,installed.handshakeRtt);
                    degradedSince.set(slot, 0);
                    advertise();
                    }
                }
            } finally {
                Os.close(fd);
            }
        } catch (Exception error) {
            synchronized (this) {
                if (closed) return;
                if (!observed) {
                    observed=true;
                    diagnosticPath(pathFailure(stage,error),slot,endpoint,wanted,round,pathSequence,stage);
                }
                long now=SystemClock.elapsedRealtime();
                phoenix.advance(slot,now,new long[]{client.pathIdleMillis(0),client.pathIdleMillis(1)});
                path[slot].retryAt=now+RETRY_MS;
            }
        } finally {
            if (pathSequence>0 && !observed)
                diagnosticPath("handshake_superseded",slot,endpoint,wanted,round,pathSequence,stage);
        }
    }

    private void reportIngress(Path path,boolean ok,long rtt) {
        if (path.endpoint!=null && path.endpoint.reportable() && path.address.equals(path.endpoint.host+":"+path.endpoint.port))
            ingressObserver.report(route,path.endpoint,path.address,path.installed,ok,rtt);
    }

    private InetAddress publicEndpoint(Network network,DeviceClient.Endpoint endpoint) throws IOException {
        for (InetAddress address : network.getAllByName(endpoint.host))
            if (RouteLatencyProbe.isGlobalIpv4(address)) return address;
        throw new IOException("Duola 入口没有公网 IPv4");
    }

    private void advertise() {
        ArrayList<Network> current = new ArrayList<>(2);
        for (Path value : path) if (value.installed != null) current.add(value.installed);
        Network[] networks = current.toArray(new Network[0]);
        if (!Arrays.equals(advertised, networks) && service.setUnderlyingNetworks(networks)) advertised = networks;
    }

    @Override public synchronized void close() {
        if (closed) return;
        closed = true;
        endMonitoring(SystemClock.elapsedRealtime());
        if (watchingPhysical) releaseCellular(connectivity,physicalChanges);
        try { client.close(); }
        finally {
            try { tun.close(); } catch (IOException ignored) { }
            finally { updateCellularRequest(false); }
        }
    }
}
