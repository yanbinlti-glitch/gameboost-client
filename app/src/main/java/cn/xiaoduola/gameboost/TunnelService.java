package cn.xiaoduola.gameboost;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.VpnService;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.Message;
import android.os.Messenger;
import android.os.PowerManager;
import android.os.RemoteException;
import android.os.SystemClock;
import java.util.concurrent.Executors;
import java.util.Locale;
import java.util.UUID;

/** Foreground controller for the KCP tunnel. */
public final class TunnelService extends VpnService {
    static final String STOP = "cn.xiaoduola.gameboost.STOP";
    enum Phase { IDLE, CONNECTING, WARMING_UP, CONNECTED, STOPPING, FAILED }
    static final class Snapshot {
        final Phase phase; final String message, gameId; final long generation;
        final boolean maintenanceWarning;
        final String maintenanceMessage;
        final NetworkRecovery.Status networkStatus;
        final int startupNotice;
        Snapshot(Phase phase, String message, String gameId, long generation) {
            this(phase,message,gameId,generation,false,"");
        }
        Snapshot(Phase phase,String message,String gameId,long generation,boolean warning,String maintenance) {
            this(phase,message,gameId,generation,warning,maintenance,NetworkRecovery.Status.NORMAL,0);
        }
        Snapshot(Phase phase,String message,String gameId,long generation,boolean warning,String maintenance,
                 NetworkRecovery.Status networkStatus,int startupNotice) {
            this.phase=phase; this.message=message; this.gameId=gameId; this.generation=generation;
            maintenanceWarning=warning; maintenanceMessage=maintenance;
            this.networkStatus=networkStatus; this.startupNotice=startupNotice;
        }
        boolean active() { return phase == Phase.CONNECTING || phase == Phase.WARMING_UP || phase == Phase.CONNECTED || phase == Phase.STOPPING; }
        boolean connectedTo(GameCatalog.Game game) { return phase == Phase.CONNECTED && game != null && game.id.equals(gameId); }
    }
    private static volatile Snapshot snapshot = new Snapshot(Phase.IDLE, "尚未连接", null, 0);
    static Snapshot status() { return snapshot; }
    static synchronized void clearLastFailure() {
        if (snapshot.phase==Phase.FAILED) snapshot=new Snapshot(Phase.IDLE,"尚未连接",null,snapshot.generation);
    }

    static synchronized GameSelection activeGames() {
        TunnelService current = instance;
        return current != null && current.currentConnection() && snapshot.active() ? current.games : null;
    }
    record TrafficSnapshot(long generation,long sampledAt,long up,long down) {}
    private static volatile TrafficSnapshot traffic=new TrafficSnapshot(0,0,0,0);
    static TrafficSnapshot traffic(){TrafficSnapshot sample=traffic;Snapshot state=snapshot;long age=SystemClock.elapsedRealtime()-sample.sampledAt();return state.phase==Phase.CONNECTED&&sample.generation()==state.generation&&age>=0&&age<=2500?sample:new TrafficSnapshot(state.generation,0,0,0);}

    static String connectionDescription() { return snapshot.message; }
    static boolean maintenanceWarning() { return snapshot.maintenanceWarning; }
    static String maintenanceMessage() { return snapshot.maintenanceMessage; }
    private static final long RENEW_MS = 30000;
    private static final long MAINTENANCE_CHECK_MS = 4000;
    private static final long INITIAL_TIMEOUT_MS = 15000;
    private static final java.util.concurrent.atomic.AtomicLong requests=new java.util.concurrent.atomic.AtomicLong();
    private static final java.util.concurrent.ExecutorService teardown = Executors.newSingleThreadExecutor();
    private static final java.util.concurrent.ExecutorService releases = Executors.newSingleThreadExecutor();
    private final java.util.Map<String,Long> ingressReportTimes = new java.util.HashMap<>();
    private static TunnelService instance;
    private GameCatalog.Game game;
    private GameSelection games;
    private GameCatalog.Game foregroundGame;
    private GameCatalog.Game reconnectGame;
    private boolean switchLanding;
    private long generation;
    private String attempt = UUID.randomUUID().toString().replace("-", "");
    private ConnectionDiagnostics.Trace diagnostics;
    private volatile UsageDiagnostics usage;
    private volatile KcpTunnel monitoredTunnel;
    private final java.util.concurrent.atomic.AtomicBoolean samplingUsage=new java.util.concurrent.atomic.AtomicBoolean();
    private final TunnelTasks tasks = new TunnelTasks();
    private final java.util.concurrent.atomic.AtomicBoolean reportInFlight = new java.util.concurrent.atomic.AtomicBoolean();
    private KcpTunnel kcp;
    private FloatingOverlayManager overlay;
    private final Handler overlayHandler=new Handler(Looper.getMainLooper());
    private volatile boolean overlayRequested;
    private ConnectivityManager.NetworkCallback warmedCellular;
    private ProbeRunner probes;
    private volatile DeviceClient.Route route;
    private PowerManager.WakeLock wakeLock;
    private volatile boolean stopping;
    private volatile String failure;
    private boolean started;
    private boolean destroyed, localClosed;
    private boolean kcpWasReady, warmupStarted, leaseInFlight;
    private boolean controlRetried, pathRetried;
    private long initialPathAt = -1;
    private Network initialLeaseNetwork;
    private int startupNotice;
    private NetworkRecovery.Status networkStatus = NetworkRecovery.Status.NORMAL;
    // One request per initial connection. A foreground Activity owns the
    // optional permission guide; rotation releases its claim for the next one.
    private boolean autoLaunchPending;
    private Object autoLaunchOwner;
    private long startedAt, lastReportAt, nextLeaseAt;
    private LocalGrowth.Session growthSession;
    private long retryLeaseMs = 2000;
    private long releaseWaitAt, trafficAt, lastUp, lastDown;
    private volatile LeaseResult leaseResult;
    private record LeaseNotice(boolean warning,String message) { }
    private volatile LeaseNotice maintenance=new LeaseNotice(false,"");
    private volatile boolean noticeInFlight;
    private volatile long noticeObservedAt;
    private long nextNoticeAt;

    static void setGoogleBillingEnabled(Context context,boolean enabled) {
        StartupSettings.setGoogleBilling(context,enabled);
        TunnelService current;
        synchronized (TunnelService.class) { current=instance; }
        if (current!=null && !current.stopping) current.tasks.execute(() -> {
            KcpTunnel tunnel=current.kcp();
            if (tunnel!=null && current.currentConnection()) tunnel.refreshGoogleBilling();
        });
    }

    static void gameOpened(String gameId,long generation) {
        TunnelService current;
        synchronized (TunnelService.class) { current=instance; }
        if (current!=null && current.generation==generation && current.game!=null
                && current.game.id.equals(gameId) && snapshot.connectedTo(current.game) && current.currentConnection()) {
            synchronized (TunnelService.class) {
                current.foregroundGame=current.game;
                current.autoLaunchPending=false; current.autoLaunchOwner=null;
            }
            current.tasks.execute(() -> {
                KcpTunnel tunnel=current.kcp();
                if (tunnel!=null && current.currentConnection()) tunnel.notifyGameStarted();
            });
            current.overlayRequested=true;
            current.showOverlay(true);
        }
    }

    static synchronized boolean claimAutomaticGameLaunch(Context context,GameCatalog.Game game,long generation,Object owner) {
        TunnelService current=instance;
        if (current==null || !current.currentConnection() || current.generation!=generation
                || !snapshot.connectedTo(game) || current.game!=game || !current.autoLaunchPending) return false;
        if (!StartupSettings.autoLaunchGame(context)) {
            current.autoLaunchPending=false; current.autoLaunchOwner=null; return false;
        }
        if (current.autoLaunchOwner!=null || current.route==null
                || current.route.expiresAt<=System.currentTimeMillis()) return false;
        KcpTunnel tunnel=current.kcp();
        if (tunnel==null || tunnel.closed() || !tunnel.ready()) return false;
        current.autoLaunchOwner=owner;
        return true;
    }

    static synchronized void releaseAutomaticGameLaunch(Object owner,long generation,boolean completed) {
        TunnelService current=instance;
        if (current!=null && current.generation==generation && current.autoLaunchOwner==owner) {
            current.autoLaunchOwner=null;
            if (completed) current.autoLaunchPending=false;
        }
    }

    static synchronized boolean automaticGameLaunchReady(Object owner,long generation) {
        TunnelService current=instance;
        if (current==null || current.generation!=generation || current.autoLaunchOwner!=owner
                || !current.autoLaunchPending || !current.currentConnection() || !snapshot.connectedTo(current.game)
                || current.route==null || current.route.expiresAt<=System.currentTimeMillis()) return false;
        KcpTunnel tunnel=current.kcp();
        return tunnel!=null && !tunnel.closed() && tunnel.ready();
    }

    static void refreshOverlay() {
        TunnelService current;
        synchronized (TunnelService.class) { current=instance; }
        if (current!=null && current.overlayRequested) current.showOverlay();
    }

    private void showOverlay() {
        showOverlay(false);
    }
    private void showOverlay(boolean gameEntry) {
        long entryGeneration=generation;
        overlayHandler.post(() -> {
            if (overlay!=null && currentConnection() && snapshot.phase==Phase.CONNECTED && overlayRequested) {
                overlay.start();
                if (gameEntry && generation==entryGeneration) overlay.gameEntered();
            }
        });
    }

    private static final class LeaseResult {
        final DeviceClient.Route route;
        final Exception error;
        LeaseResult(DeviceClient.Route route, Exception error) {
            this.route = route;
            this.error = error;
        }
    }

    private static final class KcpUnavailable extends Exception {
        final String diagnosticReason;
        KcpUnavailable(String message,String diagnosticReason) { super(message); this.diagnosticReason=diagnosticReason; }
    }

    record StoreConnection(Network network, String routeName, long generation) {
        boolean sameSession(StoreConnection other) {
            return other != null && generation == other.generation && network.equals(other.network);
        }
    }

    static StoreConnection storeConnection(Context context) {
        TunnelService service;
        Snapshot state;
        synchronized (TunnelService.class) {
            service = instance;
            state = snapshot;
        }
        if (service == null || service.stopping || state.phase != Phase.CONNECTED) return null;
        DeviceClient.Route route = service.route;
        KcpTunnel tunnel = service.kcp();
        if (route == null || tunnel == null || route.expiresAt <= System.currentTimeMillis()
                || !tunnel.ready()) return null;
        Network network = NetworkPaths.tunnel(context, route.ipv4());
        synchronized (TunnelService.class) {
            if (network == null || instance != service || service.stopping || snapshot != state) return null;
        }
        return new StoreConnection(network, route.name, state.generation);
    }

    // The store runs in another process and must use this process's live tunnel state.
    static Messenger storeConnectionSource(Context context) {
        Context app = context.getApplicationContext();
        return new Messenger(new Handler(Looper.getMainLooper(), request -> {
            if (request.replyTo == null) return false;
            StoreConnection connection = storeConnection(app);
            Message reply = Message.obtain(null, request.what);
            if (connection != null) {
                Bundle data = new Bundle();
                data.putParcelable("network", connection.network());
                data.putLong("generation", connection.generation());
                reply.setData(data);
            }
            try { request.replyTo.send(reply); }
            catch (RemoteException ignored) { /* The store window has already closed. */ }
            return true;
        }));
    }
    static synchronized void connect(Context context, GameCatalog.Game game) {
        if (game == null || GameCatalog.find(game.id) != game) return;
        connect(context, new GameSelection(game, java.util.Collections.emptyList()), false);
    }
    static synchronized void connect(Context context, GameSelection games) {
        connect(context, games, false);
    }
    static synchronized void connect(Context context, GameSelection games, ConnectionDiagnostics.Trace trace) {
        connect(context,games,false,trace);
    }
    private static synchronized void connect(Context context, GameSelection games, boolean switchLanding) {
        connect(context,games,switchLanding,null);
    }
    private static synchronized void connect(Context context, GameSelection games, boolean switchLanding, ConnectionDiagnostics.Trace trace) {
        if (snapshot.active()) {
            if (trace!=null) trace.record("cancelled",ConnectionDiagnostics.fields());
            return;
        }
        if(trace==null || !trace.device.equals(AccountClient.diagnosticDevice(context)))
            trace=ConnectionDiagnostics.begin(context);
        GameCatalog.Game game = games.primary();
        long request=requests.incrementAndGet();
        snapshot = new Snapshot(Phase.CONNECTING, "正在建立加速通道...", game.id, request);
        trace.record("vpn_requested",ConnectionDiagnostics.fields());
        try { context.startForegroundService(new Intent(context, TunnelService.class)
                .putExtra("game_id",game.id).putExtra("generation",request).putExtra("switch_landing",switchLanding)
                .putExtra("connection_diagnostics",trace.save())
                .putExtra("secondary_game_ids", games.secondaryIds())
                .putExtra("overlay_requested",switchLanding)); }
        catch (RuntimeException error) {
            trace.record("failed",ConnectionDiagnostics.fields("reason","vpn_start_failed","stage","dispatch"));
            snapshot = new Snapshot(Phase.FAILED,"系统未允许启动，请重新授权 VPN",game.id,request);
        }
    }
    static synchronized void disconnect(Context context) {
        if (instance!=null) instance.reconnectGame=null;
        Snapshot current=snapshot;
        if (!current.active() || current.phase==Phase.STOPPING) return;
        snapshot=new Snapshot(Phase.STOPPING,"正在停止连接",current.gameId,current.generation);
        if (instance==null) {
            snapshot=new Snapshot(Phase.IDLE,"尚未连接",null,current.generation);
        } else if (instance.started) {
            instance.requestStop(null);
        }
        // A queued start still has to enter the foreground before it can stop.
    }
    // Deliberate post-match move to a different landing. Ordinary Phoenix recovery
    // never calls this: only an explicit UI action may replace the lease and TUN.
    static synchronized boolean reconnectAfterMaintenance() {
        TunnelService current=instance;
        if (current==null || current.stopping || current.route==null || !current.maintenance.warning())
            return false;
        current.reconnectGame=current.game;
        current.requestStop(null);
        return true;
    }
    @Override public void onRevoke() {
        synchronized (TunnelService.class) { reconnectGame=null; }
        requestStop("VPN 已断开或授权被撤销","tunnel_closed");
    }
    @Override public void onCreate() {
        super.onCreate();
        synchronized (TunnelService.class) {
            instance = this;
            generation = snapshot.generation;
        }
        probes=new ProbeRunner(this);
        overlay=new FloatingOverlayManager(this,new FloatingOverlayManager.Controls() {
            @Override public FloatingOverlayManager.State state() {
                DeviceClient.Route current=route;
                return new FloatingOverlayManager.State(started && currentConnection() && snapshot.phase==Phase.CONNECTED,startedAt,
                        current==null?"":current.name,snapshot.message,maintenance.warning(),
                        snapshot.networkStatus);
            }
            @Override public GameTrafficDiagnostics.Status gameStatus() {
                KcpTunnel owner=monitoredTunnel;
                if (owner==null||owner.gameTraffic==null||!currentConnection()) return null;
                return owner.gameTraffic.status(foregroundGame().id,SystemClock.elapsedRealtime());
            }
            @Override public boolean recordGameIssue() {
                KcpTunnel owner=monitoredTunnel;
                return currentConnection() && owner!=null && owner.gameTraffic!=null
                        && owner.gameTraffic.report(foregroundGame().id,SystemClock.elapsedRealtime());
            }
            @Override public boolean networkCheckAvailable() { return true; }
            @Override public void checkNetwork() {
                KcpTunnel current = kcp();
                if (current != null && currentConnection()) {
                    current.checkNetwork(SystemClock.elapsedRealtime());
                    ProbeRunner.refreshExit();
                }
            }
            @Override public void switchNode() {
                if (!reconnectAfterMaintenance()) android.widget.Toast.makeText(TunnelService.this,
                        R.string.overlay_switch_unavailable,android.widget.Toast.LENGTH_SHORT).show();
            }
            @Override public void endGame() { endCurrentGame(); }
            @Override public void startGame() {
                GameCatalog.Game target = foregroundGame == null ? game : foregroundGame;
                if (openConnectedGame(target) && target == game) gameOpened(target.id, generation);
            }
            @Override public java.util.List<GameCatalog.Game> switchableGames() {
                return games != null && !games.secondary().isEmpty() ? games.games() : java.util.Collections.emptyList();
            }
            @Override public boolean canSwitchGames() {
                return GameSelection.enabled(getSharedPreferences("prototype", MODE_PRIVATE))
                        && !switchableGames().isEmpty();
            }
            @Override public GameCatalog.Game foregroundGame() {
                return foregroundGame == null ? game : foregroundGame;
            }
            @Override public boolean switchGame(GameCatalog.Game target) {
                return canSwitchGames() && openConnectedGame(target);
            }
        });
        getSystemService(NotificationManager.class).createNotificationChannel(
                new NotificationChannel("tunnel", "游戏连接", NotificationManager.IMPORTANCE_LOW));
    }
    private boolean openConnectedGame(GameCatalog.Game target) {
        synchronized (TunnelService.class) {
            if (instance != this || !currentConnection() || snapshot.phase != Phase.CONNECTED
                    || target == null || (games == null ? target != game : !games.contains(target))) return false;
        }
        try {
            Intent launch = getPackageManager().getLaunchIntentForPackage(target.packageName);
            if (launch == null || !target.installed(this)) throw new IllegalStateException();
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            startActivity(launch);
            foregroundGame = target;
            return true;
        } catch (RuntimeException error) {
            android.widget.Toast.makeText(this, "暂时无法打开游戏，请检查安装状态", android.widget.Toast.LENGTH_SHORT).show();
            return false;
        }
    }
    private void endCurrentGame() {
        // The overlay belongs to this service generation; a stale window must
        // never stop a replacement session or clean up a different game.
        synchronized (TunnelService.class) {
            if (instance!=this || !currentConnection()) return;
            reconnectGame=null;
        }
        GameCatalog.Game target=foregroundGame == null ? game : foregroundGame;
        Context app=getApplicationContext();
        try {
            app.startActivity(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (RuntimeException ignored) { /* Keep teardown available on launch errors. */ }
        overlayRequested=false;
        if (overlay!=null) overlay.close();
        overlayHandler.postDelayed(() -> {
            synchronized (TunnelService.class) {
                if (instance!=this || !currentConnection()) return;
                requestStop(null);
            }
            if (target==null) return;
            try {
                android.app.ActivityManager manager=app.getSystemService(android.app.ActivityManager.class);
                if (manager!=null) manager.killBackgroundProcesses(target.packageName);
            } catch (RuntimeException ignored) { /* OEM restrictions never interrupt teardown. */ }
        },200);
    }
    @android.annotation.SuppressLint("WakelockTimeout") // Released on every session exit.
    @Override public int onStartCommand(Intent intent, int flags, int id) {
        if (intent == null) { stopSelf(); return START_NOT_STICKY; }
        if (STOP.equals(intent.getAction())) {
            if (!started) stopSelfResult(id);
            else if (intent.getLongExtra("generation",-1)==generation) disconnect(this);
            return START_NOT_STICKY;
        }
        if (started) return START_NOT_STICKY;
        game=GameCatalog.find(intent.getStringExtra("game_id"));
        switchLanding=intent.getBooleanExtra("switch_landing",false);
        overlayRequested=intent.getBooleanExtra("overlay_requested",false);
        generation=intent.getLongExtra("generation",-1);
        diagnostics=ConnectionDiagnostics.restore(this,intent.getBundleExtra("connection_diagnostics"));
        if (diagnostics!=null && !diagnostics.device.equals(AccountClient.diagnosticDevice(this)))
            diagnostics=ConnectionDiagnostics.begin(this);
        if (diagnostics!=null) attempt=diagnostics.id;
        try {
            if (Build.VERSION.SDK_INT >= 34) startForeground(21, notification("正在连接测试节点"), ServiceInfo.FOREGROUND_SERVICE_TYPE_SYSTEM_EXEMPTED);
            else startForeground(21, notification("正在连接测试节点"));
        } catch (RuntimeException error) {
            diagnostic("failed","reason","vpn_start_failed","stage","foreground");
            if (game!=null) publish(Phase.FAILED, "前台连接启动失败，请检查 VPN 授权");
            stopSelf(); return START_NOT_STICKY;
        }
        if (game==null || generation!=snapshot.generation || snapshot.phase!=Phase.CONNECTING) {
            diagnostic("cancelled");
            stopSelfResult(id); return START_NOT_STICKY;
        }
        if (diagnostics==null) diagnostics=ConnectionDiagnostics.begin(this,attempt);
        probes.setDiagnostics(diagnostics);
        games = GameSelection.fromIds(game, intent.getStringArrayExtra("secondary_game_ids"));
        foregroundGame = game;
        started = true;
        startedAt = SystemClock.elapsedRealtime();
        String growthOwner=LocalGrowth.owner(this);
        Context growthContext=getApplicationContext();
        growthSession=new LocalGrowth.Session(growthOwner,millis->{if(ServerGrowth.snapshot(growthContext,growthOwner)==null)LocalGrowth.addAcceleration(growthContext,growthOwner,millis);});
        try {
            synchronized (this) {
                if (currentConnection()) {
                    wakeLock = getSystemService(PowerManager.class).newWakeLock(
                            PowerManager.PARTIAL_WAKE_LOCK, "GameBoost:Tunnel");
                    wakeLock.setReferenceCounted(false);
                    wakeLock.acquire();
                }
            }
        } catch (RuntimeException error) {
            requestStop("无法保持 VPN 后台运行，请重新连接","vpn_start_failed","wake_lock");
            return START_NOT_STICKY;
        }
        diagnostic("vpn_started");
        tasks.repeat(this::cycle);
        if (overlayRequested) showOverlay();
        return START_NOT_STICKY;
    }
    private boolean currentConnection() {
        return !stopping && snapshot.generation==generation && snapshot.phase!=Phase.STOPPING;
    }
    private long cycle() {
        tick();
        return currentConnection() ? (warmupStarted && !kcpWasReady ? 50 : kcpWasReady ? 500 : 100) : 0;
    }
    private synchronized void closeKcp() {
        if (kcp != null) { kcp.close(); kcp = null; }
        if (warmedCellular!=null) {
            KcpTunnel.releaseCellular(getSystemService(ConnectivityManager.class), warmedCellular);
            warmedCellular=null;
        }
    }
    private synchronized KcpTunnel kcp() { return kcp; }
    private void open(DeviceClient.Route next) throws Exception {
        if (!currentConnection()) return;
        if (diagnostics!=null) {
            diagnostics.bindLease(next.kcpLease);
            diagnostic("lease_acquired","probe_ready",next.nodeProbe!=null && next.nodeProbe.optBoolean("ready"));
        }
        if(growthSession!=null)growthSession.pause();
        probes.reset();
        synchronized (this) {
            if (!currentConnection()) return;
            if (kcp!=null) { kcp.close(); kcp=null; }
            kcp = new KcpTunnel(this,next,games,warmedCellular,tasks,new KcpTunnel.IngressObserver() {
                @Override public void report(DeviceClient.Route route,DeviceClient.Endpoint entry,String address,Network network,boolean ok,long rtt) {
                    reportIngress(route,entry,address,network,ok,rtt);
                }
                @Override public ConnectionDiagnostics.Trace diagnostics() { return diagnostics; }
            });
            probes.setDiagnosticTunnel(kcp);
            warmedCellular = null;
            kcpWasReady = false;
            warmupStarted = false;
            initialPathAt = SystemClock.elapsedRealtime();
            trafficAt = lastUp = lastDown = 0;
        }
        route = next;
        updateMaintenance(next.maintenanceWarning,next.maintenanceMessage);
        publish(Phase.CONNECTING, "正在验证可用网络");
    }
    private void tick() {
        if (!currentConnection()) return;
        try {
            // Check again in the service; game removal must never result in an empty inclusion list.
            if (game == null || !game.installed(this))
                throw new KcpUnavailable("连接失败：请检查设备授权、游戏安装及节点 UDP 入口","game_missing");
            long now = SystemClock.elapsedRealtime();
            consumeLeaseResult(now);
            if (!currentConnection()) return;
            if (!leaseInFlight && now >= nextLeaseAt) {
                Network network = route == null && controlRetried
                        ? NetworkPaths.alternative(this, initialLeaseNetwork) : NetworkPaths.underlying(this);
                if (network != null) requestLease(network);
                else if (route == null) {
                    startupNotice = R.string.network_start_checking;
                    publish(Phase.CONNECTING,"等待手机网络恢复");
                }
            }
            if (route == null) {
                if (!leaseInFlight && (releaseWaitAt==0 ? now-startedAt>=INITIAL_TIMEOUT_MS : now-releaseWaitAt>=12000))
                    throw new KcpUnavailable(getString(R.string.network_start_unavailable),"lease_unavailable");
                return;
            }
            if (System.currentTimeMillis() >= route.expiresAt) throw new KcpUnavailable("连接授权已到期","lease_expired");
            if (!noticeInFlight && now>=nextNoticeAt && NetworkPaths.underlying(this)!=null) {
                nextNoticeAt=now+MAINTENANCE_CHECK_MS;
                requestMaintenance(route);
            }
            KcpTunnel current = kcp();
            if (current == null || current.closed())
                throw new KcpUnavailable("本机 VPN 隧道已关闭，请重新连接","tunnel_closed");
            boolean healthy=current.ready();
            boolean pathChanged=healthy && current.recordActivePath();
            if (!kcpWasReady) {
                if (initialPathAt < 0) initialPathAt = now;
                if (pathRetried) healthy = healthy && current.initialPathReady();
                if (!warmupStarted && healthy) {
                    warmupStarted=true;
                    probes.startWarmup(route,now,pathRetried?2:1);
                    publish(Phase.WARMING_UP,"正在检测出口 IP 与通道稳定度...");
                }
                if (warmupStarted) {
                    TunnelWarmup.Result result=probes.readiness(now,healthy);
                    if (result==TunnelWarmup.Result.FAILED) {
                        retryInitialPath(current, now, "通道预热未通过",probes.diagnosticReason(healthy),healthy);
                        return;
                    }
                    if (result==TunnelWarmup.Result.READY) {
                        kcpWasReady=true;
                        startupNotice=0;
                        networkStatus=current.networkStatus(now);
                        startedAt=now; // Game time starts at readiness, on the monotonic clock.
                        probes.reportWarmup("ready",healthy);
                        diagnostic("connected");
                        probes.finishWarmup();
                        current.markConnected(now);
                        monitoredTunnel=current;
                        if (diagnostics!=null && !diagnostics.device.isEmpty()) usage=new UsageDiagnostics(diagnostics);
                        synchronized (TunnelService.class) {
                            if (currentConnection()) autoLaunchPending=StartupSettings.autoLaunchGame(this);
                        }
                        connected(now,current);
                        if (overlayRequested) showOverlay();
                    }
                } else if (now - initialPathAt >= INITIAL_TIMEOUT_MS) {
                    retryInitialPath(current, now, "加速入口未响应","entry_timeout",healthy);
                } else {
                    if (now-initialPathAt>=KcpTunnel.Phoenix.FIRST_HANDSHAKE_MS && startupNotice==0)
                        startupNotice=R.string.network_start_checking;
                    publish(Phase.CONNECTING,"正在建立加速通道...");
                }
            } else {
                networkStatus=current.networkStatus(now);
                if (healthy) connected(now,current);
                else {
                    recordGrowth(now,false);
                    probes.update(route,false);
                    // Keep the TUN and lease while the path workers recover.
                    publish(Phase.CONNECTED,current.connectionDescription());
                }
            }
            if (kcpWasReady) observeUsage(current,now,healthy,pathChanged);
        } catch (Exception error) {
            probes.reset();
            requestStop(error instanceof DeviceClient.UnsupportedGame || error instanceof AccountClient.Error
                    || error instanceof DeviceClient.UnsupportedTransport
                    || error instanceof KcpUnavailable ? error.getMessage()
                     : "连接失败：请检查设备授权、游戏安装及节点 UDP 入口",diagnosticReason(error));
        }
    }
    private void observeUsage(KcpTunnel current,long now,boolean healthy,boolean pathChanged) {
        UsageDiagnostics observer=usage;
        if (observer==null || (!pathChanged && !observer.due(now,healthy)) || !samplingUsage.compareAndSet(false,true)) return;
        // Serialize at most one optional telemetry read, away from the service tick and path workers.
        tasks.execute(() -> {
            try {
                if (!currentConnection() || current!=kcp()) return;
                var frame=current.usageFrame(SystemClock.elapsedRealtime(),healthy);
                if (frame!=null && currentConnection() && observer==usage) {
                    var probe=probes.usageProbe();
                    observer.observe(frame,probe);
                    current.observeBusiness(frame,probe);
                }
            } catch (RuntimeException | LinkageError ignored) {
                // Missing diagnostics must not stop the VPN or alter recovery.
            } finally { samplingUsage.set(false); }
        });
    }
    /** Last observed round only. This message must not infer carrier, server or return-path blame. */
    static String warmupHint(String code) {
        return switch (code==null?"":code) {
            case "probe_not_ready" -> "本轮未取得就绪的探测参数";
            case "probe_submit_failed" -> "手机未能发出本轮探测";
            case "probe_no_reply" -> "本轮等待期间未收到探测回包";
            case "probe_invalid" -> "收到探测回包，但校验未通过";
            case "probe_unstable" -> "已收到有效回包，尚未达到预热条件";
            case "probe_receive_failed" -> "手机接收探测回包时出错";
            case "path_unhealthy" -> "预热时通道连接中断";
            case "tunnel_not_found" -> "本轮未找到可用的 VPN 网络";
            case "probe_socket_error" -> "手机未能建立探测通道";
            default -> "";
        };
    }
    private void retryInitialPath(KcpTunnel current, long now, String reason, String failureCode, boolean healthy) throws KcpUnavailable {
        if (pathRetried || !current.retryInitialPath()) {
            if (warmupStarted) probes.reportWarmup("failed",healthy);
            else diagnostic("entry_result","round",pathRetried?2:1,"outcome","failed","reason",failureCode);
            int result = NetworkPaths.underlying(this) == null
                    ? R.string.network_start_unavailable : NetworkPaths.hasValidatedPhysicalNetwork(this)
                    ? R.string.network_start_routes_unavailable : R.string.network_start_unvalidated;
            String hint=warmupStarted?warmupHint(failureCode):"";
            String advice=hint.isEmpty()?getString(result):hint+"。"+
                    (result==R.string.network_start_routes_unavailable?"请重试或更换线路":getString(result));
            throw new KcpUnavailable(reason+"。"+advice,failureCode);
        }
        if (warmupStarted) probes.reportWarmup("retry",healthy);
        else diagnostic("entry_result","round",1,"outcome","retry","reason",failureCode);
        pathRetried=true;
        initialPathAt=now;
        warmupStarted=false;
        probes.reset();
        startupNotice=R.string.network_start_retry;
        publish(Phase.CONNECTING,reason);
    }

    private void reportIngress(DeviceClient.Route route,DeviceClient.Endpoint endpoint,String address,
                               Network network,boolean ok,long rtt) {
        if (!currentConnection()) return;
        long now=SystemClock.elapsedRealtime();
        synchronized (ingressReportTimes) {
            if (!recordIngressReport(ingressReportTimes,route.kcpLease,address,ok,now)) return;
        }
        sendIngress(route,endpoint,address,network,ok,rtt,0);
    }

    static boolean recordIngressReport(java.util.Map<String,Long> times,String lease,String address,boolean ok,long now) {
        times.values().removeIf(previous -> now-previous>=30000);
        String base=lease+":"+address+":";
        String key=base+ok;
        Long success=times.get(base+true), failure=times.get(base+false);
        // A real recovery after a timeout must reach the platform immediately,
        // even when this lease reported an earlier success within 30 seconds.
        if (ok && failure!=null && (success==null || failure>=success)) times.remove(key);
        if (times.size()>=128 || times.containsKey(key)) return false;
        times.put(key,now);
        return true;
    }

    private void sendIngress(DeviceClient.Route route,DeviceClient.Endpoint endpoint,String address,
                             Network network,boolean ok,long rtt,int attempt) {
        Context app=getApplicationContext();
        tasks.execute(() -> {
            if (!currentConnection()) return;
            try {
                org.json.JSONObject store=AccountClient.state(app);
                org.json.JSONObject account=store.optJSONObject("account");
                if (account==null) return;
                DeviceClient.reportIngress(app,network,account.getString("access_token"),radioCountry(app),
                        route,endpoint,address,ok,rtt);
            } catch (Exception error) {
                boolean retryable=!(error instanceof AccountClient.Error api)
                        || api.status==401 || api.status>=500;
                if (ok && retryable && attempt<5 && currentConnection()) {
                    overlayHandler.postDelayed(() -> {
                        if (currentConnection()) sendIngress(route,endpoint,address,network,true,rtt,attempt+1);
                    },1000L<<attempt);
                }
            }
        });
    }

    private void requestMaintenance(DeviceClient.Route expected) {
        noticeInFlight=true;
        tasks.execute(() -> {
            try {
                org.json.JSONObject data=AccountClient.leaseStatus(this,expected.kcpLease);
                if (currentConnection() && route!=null && route.kcpLease.equals(expected.kcpLease)) {
                    boolean warning=data.getBoolean("maintenance_warning");
                    updateMaintenance(warning,data.optString("maintenance_message"));
                    noticeObservedAt=SystemClock.elapsedRealtime();
                }
            } catch (Exception ignored) { /* The regular renewal remains authoritative for authorization. */ }
            finally { noticeInFlight=false; }
        });
    }

    void updateMaintenance(boolean warning,String message) {
        LeaseNotice next=new LeaseNotice(warning,warning?message:"");
        if (next.equals(maintenance)) return;
        maintenance=next;
        FloatingOverlayManager current=overlay;
        if (current!=null) current.refresh();
    }

    private static String radioCountry(Context context) {
        try {
            android.telephony.TelephonyManager phone=context.getSystemService(android.telephony.TelephonyManager.class);
            String country=phone==null?null:phone.getNetworkCountryIso();
            return country==null?"":country.toLowerCase(java.util.Locale.ROOT);
        } catch (RuntimeException unavailable) {
            return ""; // The platform can still classify the HTTPS source by CIDR.
        }
    }

    private void requestLease(Network network) {
        leaseInFlight = true;
        boolean renewing = route != null;
        if (!renewing) {
            diagnostic("lease_requested","network",ConnectionDiagnostics.networkName(this,network));
            initialLeaseNetwork = network;
            startupNotice = controlRetried ? R.string.network_start_retry : 0;
            publish(Phase.CONNECTING,"正在建立加速通道...");
            if (releaseWaitAt == 0) synchronized (this) {
                if (currentConnection() && warmedCellular == null) warmedCellular = KcpTunnel.warmCellular(this);
            }
        }
        tasks.execute(() -> {
            try {
                leaseResult = new LeaseResult(AccountClient.route(this,game,attempt,renewing,
                        !renewing && switchLanding,this::currentConnection,renewing ? null : network),null);
            } catch (Exception error) {
                leaseResult = new LeaseResult(null,error);
            }
        });
    }

    private void consumeLeaseResult(long now) throws Exception {
        LeaseResult result = leaseResult;
        if (result == null) return;
        leaseResult = null;
        leaseInFlight = false;
        if (!currentConnection()) return;
        if (route == null && result.error != null) {
            if (result.error instanceof AccountClient.Error
                    && "lease_releasing".equals(((AccountClient.Error)result.error).code)) {
                if (releaseWaitAt == 0) releaseWaitAt = now;
                if (now-releaseWaitAt < 12000) {
                    nextLeaseAt = now+650;
                    publish(Phase.CONNECTING,"旧连接授权待释放");
                    return;
                }
            }
            if (result.error instanceof java.io.IOException
                    && !(result.error instanceof javax.net.ssl.SSLHandshakeException)
                    && !(result.error instanceof javax.net.ssl.SSLPeerUnverifiedException)) {
                if (controlRetried) throw new KcpUnavailable(getString(R.string.network_start_platform_unavailable),"lease_unavailable");
                controlRetried = true;
                nextLeaseAt = now + 800;
                startupNotice = R.string.network_start_checking;
                publish(Phase.CONNECTING,"正在建立加速通道...");
                return;
            }
            throw result.error;
        }
        if (result.error instanceof AccountClient.Error && terminalLeaseError((AccountClient.Error)result.error))
            throw result.error;
        if (result.route == null || (route != null && !route.sameTunnel(result.route))) {
            nextLeaseAt = now+retryLeaseMs;
            retryLeaseMs = Math.min(retryLeaseMs*2,8000);
            return;
        }
        nextLeaseAt = now+RENEW_MS;
        retryLeaseMs = 2000;
        if (route == null) {
            open(result.route);
        } else {
            route = result.route;
            if (noticeObservedAt==0 || now-noticeObservedAt>=2*MAINTENANCE_CHECK_MS)
                updateMaintenance(route.maintenanceWarning,route.maintenanceMessage);
            KcpTunnel current = kcp();
            if (current != null) current.updateRoute(route);
        }
        if (overlay!=null) overlay.refresh();
    }

    static boolean terminalLeaseError(AccountClient.Error error) {
        if ("lease_revoked".equals(error.code) || "lease_ended".equals(error.code)) return true;
        return error.authorizationEnded();
    }
    private void connected(long now,KcpTunnel current) {
        recordGrowth(now,true);
        probes.update(route,true);
        publish(Phase.CONNECTED, current.connectionDescription());
        if (trafficAt==0 || now-trafficAt>=1000) {
            long up=current.uploadBytes(), down=current.downloadBytes();
            long elapsed=now-trafficAt;
            long upRate=trafficAt==0?0:(up-lastUp)*1000/Math.max(1,elapsed);
            long downRate=trafficAt==0?0:(down-lastDown)*1000/Math.max(1,elapsed);
            trafficAt=now; lastUp=up; lastDown=down;
            if(currentConnection())traffic=new TrafficSnapshot(generation,now,Math.max(0,upRate),Math.max(0,downRate));
            synchronized (TunnelService.class) {
                if (currentConnection()) getSystemService(NotificationManager.class).notify(21,
                        notification(route.name,maintenance.warning()?getString(R.string.overlay_maintenance_notification)
                                :rate(upRate)+" ↑    "+rate(downRate)+" ↓"));
            }
        }
        if (now-lastReportAt>=10000 && AccountClient.logged(this) && reportInFlight.compareAndSet(false,true)) {
            lastReportAt=now;
            tasks.execute(() -> {
                try { if (currentConnection()) AccountClient.report(this,attempt); }
                finally { reportInFlight.set(false); }
            });
        }
    }
    private void recordGrowth(long now,boolean healthy){
        LocalGrowth.Session session=growthSession;
        if(session!=null)session.sample(now,healthy&&currentConnection()&&kcpWasReady,LocalGrowth.owner(this));
    }
    private Notification notification(String message) {
        return notification("游戏加速 · 个人测试", message);
    }
    static String rate(long bytes) {
        if (bytes<1024) return Math.max(0,bytes)+" B/s";
        if (bytes<1048576) return String.format(Locale.ROOT,"%.1f KB/s",bytes/1024.0);
        return String.format(Locale.ROOT,"%.1f MB/s",bytes/1048576.0);
    }
    private Notification notification(String title,String message) {
        PendingIntent open = PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class), PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
        Intent stopIntent=new Intent(this,TunnelService.class).setAction(STOP).putExtra("generation",generation)
                .setData(android.net.Uri.parse("gameboost://stop/"+generation));
        PendingIntent stop = PendingIntent.getService(this, 1, stopIntent, PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
        return NotificationBrand.build(this, new Notification.Builder(this, "tunnel").setSmallIcon(R.drawable.ic_stat_gameboost)
                .setColor(0xFF2B7BFF)
                .setContentTitle(title).setContentText(message).setContentIntent(open)
                .setOngoing(true).setOnlyAlertOnce(true).addAction(new Notification.Action.Builder(null, "停止连接", stop).build()));
    }
    private void publish(Phase phase, String message) {
        synchronized (TunnelService.class) {
            if (stopping || snapshot.generation != generation || snapshot.phase==Phase.STOPPING) return;
            if (phase==Phase.FAILED) { failure=message; phase=Phase.STOPPING; }
            LeaseNotice notice=maintenance;
            boolean warning=notice.warning();
            String maintenance=notice.message();
            if (snapshot.phase == phase && snapshot.message.equals(message)
                    && snapshot.maintenanceWarning==warning && snapshot.maintenanceMessage.equals(maintenance)
                    && snapshot.networkStatus.equals(networkStatus) && snapshot.startupNotice==startupNotice) return;
            snapshot = new Snapshot(phase,message,game.id,generation,warning,maintenance,networkStatus,startupNotice);
            getSystemService(NotificationManager.class).notify(21,warning
                    ?notification(getString(R.string.overlay_maintenance_notification),message):notification(message));
        }
        FloatingOverlayManager current=overlay;
        if (current!=null) current.refresh();
    }
    private void diagnostic(String code,Object... fields) {
        if (diagnostics!=null) diagnostics.record(code,ConnectionDiagnostics.fields(fields));
    }
    private String diagnosticReason(Exception error) {
        if (error instanceof KcpUnavailable unavailable) return unavailable.diagnosticReason;
        if (error instanceof AccountClient.Error account) {
            return account.code.isEmpty() ? "lease_error" : account.code;
        }
        if (route!=null) return "tunnel_closed";
        return diagnostics==null ? "lease_unavailable" : diagnostics.startupFailure();
    }
    private void requestStop(String reason) { requestStop(reason,null); }
    private void requestStop(String reason,String diagnosticReason) {
        requestStop(reason,diagnosticReason,"vpn_start_failed".equals(diagnosticReason)?"tun":null);
    }
    private void requestStop(String reason,String diagnosticReason,String stage) {
        synchronized (TunnelService.class) {
            if (stopping) return;
            stopping = true;
            autoLaunchPending=false; autoLaunchOwner=null;
            failure = reason==null ? failure : reason;
            if (snapshot.generation==generation && snapshot.active())
                snapshot=new Snapshot(Phase.STOPPING,"正在停止连接",snapshot.gameId,generation);
        }
        KcpTunnel observed=monitoredTunnel;
        monitoredTunnel=null;
        if (observed!=null) try { observed.endMonitoring(SystemClock.elapsedRealtime()); }
        catch (RuntimeException | LinkageError ignored) { /* Optional journal. */ }
        UsageDiagnostics observer=usage;
        if (observer!=null) {
            usage=null;
            try { observer.finish(SystemClock.elapsedRealtime(),diagnosticReason!=null || reason!=null); }
            catch (RuntimeException ignored) { /* Never block teardown on monitoring. */ }
        }
        if (diagnosticReason!=null || reason!=null)
            diagnostic(kcpWasReady ? "dropped" : "failed","reason",diagnosticReason==null ? "tunnel_closed" : diagnosticReason,
                    "stage",stage);
        else diagnostic(kcpWasReady ? "disconnected" : "cancelled","reason","manual_stop");
        overlayHandler.post(() -> { if (overlay!=null) overlay.close(); });
        // Abort blocking probe I/O now, before any queued native/remote teardown.
        if (probes!=null) probes.close();
        teardown.execute(() -> {
            // Android can remain bound until all descriptors for this TUN close.
            // Run teardown independently of lease HTTP and before stopping the service.
            try {
                closeKcp();
            } finally {
                if(growthSession!=null)growthSession.close();
                tasks.close();
                synchronized (this) {
                    if (wakeLock!=null && wakeLock.isHeld()) wakeLock.release();
                    wakeLock=null;
                }
                if (probes!=null) probes.close();
                if (started) releases.execute(() -> AccountClient.disconnect(getApplicationContext(),attempt));
                new Handler(Looper.getMainLooper()).post(() -> {
                    localClosed=true;
                    if (destroyed) finishStop();
                    else {
                        stopForeground(STOP_FOREGROUND_REMOVE);
                        stopSelf();
                    }
                });
            }
        });
    }

    private void finishStop() {
        synchronized (TunnelService.class) {
            if (instance==this) instance=null;
            if (snapshot.generation==generation && snapshot.active())
                snapshot=failure==null ? new Snapshot(Phase.IDLE,"尚未连接",null,generation)
                        : new Snapshot(Phase.FAILED,failure,game==null?null:game.id,generation);
            GameCatalog.Game next=reconnectGame;
            reconnectGame=null;
            if (next!=null && failure==null && snapshot.generation==generation && !snapshot.active())
                connect(getApplicationContext(), games, true);
        }
    }
    @Override public void onDestroy() {
        destroyed=true;
        if (overlay!=null) overlay.close();
        super.onDestroy();
        if (localClosed) finishStop();
        else if (started) requestStop(null,"tunnel_closed");
        else {
            tasks.close();
            if (probes!=null) probes.close();
            finishStop();
        }
    }
}
