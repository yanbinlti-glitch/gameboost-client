package cn.xiaoduola.gameboost;

import android.content.Context;
import android.net.Network;
import android.os.SystemClock;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.URI;
import java.nio.ByteBuffer;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/** Independent from handshake/control workers. Every probe is pinned to the VPN. */
final class ProbeRunner implements AutoCloseable {
    static final class Snapshot {
        final ProbeStats.Result metrics; final String exit;
        final long at=System.currentTimeMillis();
        Snapshot(ProbeStats.Result metrics, String exit) { this.metrics=metrics; this.exit=exit; }
    }
    private static Snapshot empty(String state) {
        return new Snapshot(new ProbeStats.Result("—","—","—",state),"未检测");
    }
    private static volatile Snapshot snapshot=empty("未连接");
    static Snapshot status() {
        Snapshot current=snapshot;
        long age=System.currentTimeMillis()-current.at;
        if (!current.metrics.state.equals("未连接") && (age<0 || age>20000))
            return empty("数据已过期");
        return current;
    }
    private static volatile boolean refreshExit;
    static void refreshExit() { refreshExit=true; }
    private final Context context;
    private final ScheduledExecutorService executor=Executors.newSingleThreadScheduledExecutor();
    private final java.util.concurrent.ExecutorService exitExecutor=Executors.newSingleThreadExecutor();
    private java.util.concurrent.ScheduledFuture<?> nextTask;
    private java.util.concurrent.Future<?> exitTask;
    private DatagramSocket activeSocket;
    private HttpURLConnection activeHttp;
    private boolean exitInFlight, warming;
    private TunnelWarmup warmup;
    private ConnectionDiagnostics.Trace diagnostics;
    private KcpTunnel diagnosticTunnel;
    private volatile UsageDiagnostics.Probe usageProbe;
    UsageDiagnostics.Probe usageProbe() { return usageProbe; }

    // Consume the result of the existing VPN-bound probe once. No extra sends.
    private void recordUsage(long start,String result,double rtt,byte[] packet) {
        if (!warming && connected && diagnostics!=null)
            usageProbe=new UsageDiagnostics.Probe(start,SystemClock.elapsedRealtime(),result,
                    rtt<0?-1:Math.round(rtt),packet==null?null:ConnectionDiagnostics.probeTag(packet));
    }
    private int diagnosticRound, sentCount, replyCount, timeoutCount, invalidCount;
    private int sendErrors, receiveErrors;
    private String diagnosticIssue;
    private ProbeStats.Result latest=new ProbeStats.Result("—","—","—","采样中");
    private volatile DeviceClient.Route route;
    private volatile boolean connected, closed;
    private volatile long generation;
    private long measuredGeneration=-1, sequence, nextAt, lastExit, exitRequest;
    private ProbeStats stats=new ProbeStats();
    private volatile Network previous;
    private volatile String exit="未检测";
    private final SecureRandom random=new SecureRandom();

    ProbeRunner(Context context) {
        this.context=context.getApplicationContext();
    }

    synchronized void setDiagnostics(ConnectionDiagnostics.Trace trace) { diagnostics=trace; }
    synchronized void setDiagnosticTunnel(KcpTunnel tunnel) { diagnosticTunnel=tunnel; }
    private void recordProbe(String code,JSONObject data) {
        if (diagnosticTunnel!=null) diagnosticTunnel.sampleDiagnosticPath(data);
        diagnostics.record(code,data);
    }
    private void cycle(long epoch) {
        try { tick(epoch); }
        finally {
            synchronized (this) {
                if (!closed && connected && generation==epoch && !pastDeadline()) {
                    // Reschedule the remaining time to the same deadline. An
                    // early wake must not skip another entire sampling interval.
                    long delay=Math.max(1,nextAt-SystemClock.elapsedRealtime());
                    nextTask=executor.schedule(() -> cycle(epoch),delay,TimeUnit.MILLISECONDS);
                }
            }
        }
    }
    synchronized void startWarmup(DeviceClient.Route value,long now) {
        startWarmup(value,now,diagnosticRound+1);
    }
    synchronized void startWarmup(DeviceClient.Route value,long now,int startupRound) {
        reset();
        if (closed) return;
        route=value; connected=true; warming=true; warmup=new TunnelWarmup(now);
        // An earlier round may have ended during the handshake, before any UDP probe.
        diagnosticRound=startupRound;
        boolean ready=value.nodeProbe!=null && value.nodeProbe.optBoolean("ready");
        if (!ready) diagnosticIssue="probe_not_ready";
        if (diagnostics!=null) recordProbe("warmup_started",ConnectionDiagnostics.fields("round",diagnosticRound,"probe_ready",ready));
        long epoch=generation;
        nextTask=executor.schedule(() -> cycle(epoch),0,TimeUnit.MILLISECONDS);
    }
    synchronized TunnelWarmup.Result readiness(long now,boolean healthy) {
        return closed || warmup==null ? TunnelWarmup.Result.FAILED : warmup.check(Math.max(now,SystemClock.elapsedRealtime()),healthy,isIpv4(exit));
    }
    synchronized void finishWarmup() { warming=false; usageProbe=null; }
    synchronized String diagnosticReason(boolean healthy) {
        if ("probe_not_ready".equals(diagnosticIssue)) return diagnosticIssue;
        // A final timeout does not erase earlier verified responses in this round.
        if (replyCount>0) return "probe_unstable";
        if (invalidCount>0) return "probe_invalid";
        if (sendErrors>0 && sentCount==0) return "probe_submit_failed";
        if (receiveErrors>0) return "probe_receive_failed";
        if (timeoutCount>0) return "probe_no_reply";
        if (!healthy) return "path_unhealthy";
        return diagnosticIssue==null ? "warmup_failed" : diagnosticIssue;
    }
    synchronized void reportWarmup(String outcome,boolean healthy) {
        if (diagnostics==null || warmup==null) return;
        long now=SystemClock.elapsedRealtime();
        diagnostics.record("warmup_result",ConnectionDiagnostics.fields(
                "outcome",outcome,"reason","ready".equals(outcome)?null:diagnosticReason(healthy),
                "healthy",healthy,"exit_ready",isIpv4(exit),"consecutive",warmup.consecutiveSamples(),
                "fresh",warmup.sampleFresh(now),"round_ms",Math.max(0,now-warmup.startedAt),
                "send_errors",sendErrors,"receive_errors",receiveErrors,
                "round",diagnosticRound,"sent",sentCount,"received",replyCount,"timeouts",timeoutCount,"rejected",invalidCount));
    }
    synchronized void update(DeviceClient.Route value, boolean ready) {
        if (closed) return;
        route=value;
        if (connected != ready) {
            reset(); connected=ready;
            snapshot=empty(ready?"采样中":"等待连接");
            route=value;
            long epoch=generation;
            if (ready) nextTask=executor.schedule(() -> cycle(epoch),0,TimeUnit.MILLISECONDS);
        }
    }
    synchronized void reset() {
        if (closed) return;
        connected=false; route=null; generation++; warming=false;
        usageProbe=null;
        exitRequest++;
        if (warmup!=null) warmup.cancel();
        warmup=null;
        sentCount=replyCount=timeoutCount=invalidCount=0;
        sendErrors=receiveErrors=0;
        diagnosticIssue=null;
        if (nextTask!=null) nextTask.cancel(false);
        if (exitTask!=null) exitTask.cancel(true);
        if (activeSocket!=null) activeSocket.close();
        if (activeHttp!=null) activeHttp.disconnect();
        activeSocket=null; activeHttp=null; exitInFlight=false;
        exit="未检测"; latest=new ProbeStats.Result("—","—","—","采样中");
        refreshExit=false; snapshot=empty("等待连接");
    }
    private synchronized void publish(long epoch, ProbeStats.Result result) {
        if (!closed && connected && generation==epoch && !pastDeadline()) {
            latest=result; snapshot=new Snapshot(result,exit);
        }
    }
    // Called under the runner lock. A reset invalidates both UDP and HTTP work.
    private boolean pastDeadline() {
        return warming && warmup!=null && warmup.expired(SystemClock.elapsedRealtime());
    }
    private void tick(long epoch) {
        long now=SystemClock.elapsedRealtime();
        DeviceClient.Route current=route;
        if (closed || !connected || generation!=epoch || current==null) return;
        if (measuredGeneration != epoch) {
            stats=new ProbeStats(); measuredGeneration=epoch; previous=null;
            sequence=0; nextAt=0; lastExit=0;
        }
        if (now<nextAt) return;
        synchronized (this) {
            if (closed || generation!=epoch || !connected) return;
            if (pastDeadline()) return;
            nextAt=now+(warming?TunnelWarmup.INTERVAL_MS:ProbeStats.INTERVAL_MS);
        }
        Network network=NetworkPaths.tunnel(context,current.address);
        if (network==null) {
            synchronized (this) {
                if (generation==epoch) recordUsage(-1,"unavailable",-1,null);
                if (generation==epoch && warmup!=null) {
                    warmup.unstable();
                    if (warming && !"probe_not_ready".equals(diagnosticIssue)) diagnosticIssue="tunnel_not_found";
                }
            }
            publish(epoch,new ProbeStats.Result("—","—","—","等待隧道")); return;
        }
        if (previous != null && !previous.equals(network)) {
            stats=new ProbeStats(); lastExit=0;
            synchronized (this) {
                if (generation!=epoch) return;
                if (warmup!=null) warmup.unstable();
                exitRequest++;
                if (activeHttp!=null) activeHttp.disconnect();
                if (exitTask!=null) exitTask.cancel(true);
                activeHttp=null; exitInFlight=false; exit="未检测";
            }
        }
        previous=network;
        // Run HTTP independently: a slow exit API cannot serialize the three RTTs.
        startExit(epoch,current,network,now);
        ProbeStats.Result result;
        if (current.nodeProbe==null || !current.nodeProbe.optBoolean("ready")) {
            synchronized (this) {
                if (generation==epoch && warmup!=null) warmup.unstable();
                if (generation==epoch) recordUsage(-1,"unavailable",-1,null);
            }
            stats=new ProbeStats(); result=new ProbeStats.Result("—","—","—","节点检测未就绪");
        } else {
            boolean sent=false;
            byte[] packet=null;
            String stage="socket";
            try {
                packet=new byte[128]; random.nextBytes(packet);
                ByteBuffer.wrap(packet).put(new byte[]{'G','B','Q','2'}).putLong(++sequence);
                double rtt=-1;
                String tag=null,firstInvalid=null;
                int rejected=0;
                String receiveIssue="probe_no_reply";
                long start=SystemClock.elapsedRealtimeNanos();
                try (DatagramSocket socket=new DatagramSocket(null)) {
                    synchronized (this) {
                        if (closed || generation!=epoch || !connected) return;
                        activeSocket=socket;
                    }
                    stage="bind";
                    network.bindSocket(socket); socket.bind(null);
                    stage="connect";
                    socket.connect(InetAddress.getByName(current.nodeProbe.getString("address")),current.nodeProbe.getInt("port"));
                    stage="send";
                    synchronized (this) {
                        if (closed || generation!=epoch || !connected || pastDeadline()) return;
                    }
                    start=SystemClock.elapsedRealtimeNanos();
                    socket.send(new DatagramPacket(packet,packet.length)); sent=true;
                    long budget=2000;
                    synchronized (this) {
                        if (warming && warmup!=null) budget=Math.max(1,Math.min(1500,
                                warmup.startedAt+TunnelWarmup.HARD_LIMIT_MS-SystemClock.elapsedRealtime()));
                        if (warming && generation==epoch) {
                            sentCount++;
                            if (diagnostics!=null) {
                                tag=ConnectionDiagnostics.probeTag(packet);
                                recordProbe("probe_sent",ConnectionDiagnostics.fields("round",diagnosticRound,"sequence",sequence,"probe_tag",tag));
                            }
                        }
                    }
                    long deadline=start+budget*1000000L;
                    while (SystemClock.elapsedRealtimeNanos()<deadline) {
                        long remaining=deadline-SystemClock.elapsedRealtimeNanos();
                        socket.setSoTimeout((int)Math.max(1,(remaining+999999)/1000000));
                        byte[] bytes=new byte[129]; DatagramPacket response=new DatagramPacket(bytes,bytes.length);
                        socket.receive(response);
                        if (validNodeReply(packet,bytes,response.getLength())) {
                            rtt=(SystemClock.elapsedRealtimeNanos()-start)/1000000.0; break;
                        }
                        rejected++;
                        synchronized (this) {
                            if (warming && generation==epoch) {
                                invalidCount++;
                                if (rejected==1) {
                                    firstInvalid=response.getLength()!=128 ? "length" :
                                            bytes[0]!='G' || bytes[1]!='B' || bytes[2]!='R' || bytes[3]!='2' ? "header" : "payload";
                                    // A deadline or cancellation can interrupt the wait for a valid reply.
                                    // Keep the first invalid observation; further rejects are only counted.
                                    if (diagnostics!=null && tag!=null) recordProbe("probe_invalid",ConnectionDiagnostics.fields(
                                            "round",diagnosticRound,"sequence",sequence,"probe_tag",tag,
                                            "validation","invalid","invalid_reason",firstInvalid));
                                }
                            }
                        }
                    }
                } catch (Exception error) {
                    if (!sent) throw error;
                    if (!(error instanceof java.net.SocketTimeoutException)) receiveIssue="probe_receive_failed";
                }
                finally { synchronized (this) { if (generation==epoch) activeSocket=null; } }

                synchronized (this) {
                    if (closed || generation!=epoch || !connected) return;
                    if (pastDeadline()) return;
                    stats.add(sequence,start/1000000,rtt);
                    result=stats.result(SystemClock.elapsedRealtime());
                    publish(epoch,result);
                    if (warmup!=null) warmup.sample(SystemClock.elapsedRealtime(),rtt);
                    boolean receiveError="probe_receive_failed".equals(receiveIssue);
                    String validation=rtt>=0?"valid":rejected>0?"invalid":receiveError?"error":"none";
                    if (warming) {
                        if (rtt>=0) { replyCount++; diagnosticIssue=null; }
                        else {
                            if (receiveError) receiveErrors++;
                            else if (rejected==0) timeoutCount++;
                            diagnosticIssue=rejected>0?"probe_invalid":receiveIssue;
                        }
                        if (diagnostics!=null && tag!=null) recordProbe("probe_sample",ConnectionDiagnostics.fields(
                                "round",diagnosticRound,"sequence",sequence,"probe_tag",tag,"outcome",rtt>=0?"ready":"failed",
                                "validation",validation,
                                "rejected",rejected,"invalid_reason",firstInvalid,
                                "reason",rtt>=0?null:diagnosticIssue,"rtt_ms",rtt>=0?Math.round(rtt):null));
                    } else recordUsage(start/1000000,validation,rtt,packet);
                }
            } catch (Exception error) {
                synchronized (this) {
                    if (generation==epoch) recordUsage(now,sent?"error":"send_failed",-1,packet);
                    if (generation==epoch && warmup!=null) {
                        warmup.unstable();
                        if (warming && !sent) {
                            sendErrors++;
                            diagnosticIssue="probe_submit_failed";
                            if (diagnostics!=null) recordProbe("probe_submit_failed",ConnectionDiagnostics.fields(
                                    "round",diagnosticRound,"sequence",sequence,"stage",stage,"reason",diagnosticIssue,
                                    "probe_tag",packet==null?null:ConnectionDiagnostics.probeTag(packet)));
                        } else if (warming) diagnosticIssue="probe_socket_error";
                    }
                }
                result=new ProbeStats.Result("—","—","—","节点探测暂不可用");
            }
        }
        publish(epoch,result);
        synchronized (this) {
            if (!closed && generation==epoch && warming)
                nextAt=SystemClock.elapsedRealtime()+TunnelWarmup.INTERVAL_MS;
        }
    }
    private synchronized void startExit(long epoch,DeviceClient.Route current,Network network,long now) {
        if (closed || generation!=epoch || !connected || pastDeadline() || exitInFlight
                || (lastExit!=0 && now-lastExit<(isIpv4(exit)?300000:5000) && !refreshExit)) return;
        refreshExit=false; lastExit=now; exit="检测中"; exitInFlight=true;
        long request=++exitRequest;
        exitTask=exitExecutor.submit(() -> {
            String value;
            try {
                value=current.exitProbe==null?"检测未就绪":detectExit(epoch,request,network,
                        new URI(current.exitProbe.getString("url")),current.exitProbe.getString("token"));
            } catch (Exception error) { value="检测失败"; }
            synchronized (this) {
                if (closed || generation!=epoch || request!=exitRequest || !connected || pastDeadline() || !network.equals(previous)) return;
                exit=value; exitInFlight=false; snapshot=new Snapshot(latest,exit);
            }
        });
    }
    static boolean validNodeReply(byte[] sent,byte[] reply,int length) {
        return length==128 && sent.length==128 && reply.length>=128
                && reply[0]=='G' && reply[1]=='B' && reply[2]=='R' && reply[3]=='2'
                && Arrays.equals(Arrays.copyOfRange(sent,4,128),Arrays.copyOfRange(reply,4,128));
    }
    private String detectExit(long epoch,long request,Network network,URI base,String token) throws Exception {
        byte[] nonce=new byte[16]; random.nextBytes(nonce); StringBuilder text=new StringBuilder();
        for (byte b:nonce) text.append(String.format(java.util.Locale.ROOT,"%02x",b&255));
        String challenge=text.toString();
        HttpURLConnection http=(HttpURLConnection)network.openConnection(
                new URI(base+"/api/probe/exit?challenge="+challenge).toURL(),java.net.Proxy.NO_PROXY);
        try {
            synchronized (this) {
                if (closed || generation!=epoch || request!=exitRequest || !connected || !network.equals(previous)) throw new java.io.IOException();
                activeHttp=http;
            }
            http.setInstanceFollowRedirects(false); http.setConnectTimeout(2000); http.setReadTimeout(2000);
            http.setRequestProperty("Authorization","Probe "+token);
            long deadline=SystemClock.elapsedRealtime()+8000;
            if (http.getResponseCode()!=200) throw new java.io.IOException();
            try (InputStream input=http.getInputStream(); ByteArrayOutputStream output=new ByteArrayOutputStream()) {
                byte[] buffer=new byte[512]; int count;
                while ((count=input.read(buffer))!=-1) {
                    if (closed || generation!=epoch || SystemClock.elapsedRealtime()>=deadline || output.size()+count>2048)
                        throw new java.io.IOException();
                    output.write(buffer,0,count);
                }
                JSONObject value=new JSONObject(output.toString("UTF-8"));
                String ip=value.getString("ip");
                if (!challenge.equals(value.getString("challenge")) || !isIpv4(ip))
                    throw new java.io.IOException();
                return ip;
            }
        } finally {
            http.disconnect();
            synchronized (this) { if (activeHttp==http) activeHttp=null; }
        }
    }
    static boolean isIpv4(String ip) {
        if (ip==null || !ip.matches("[0-9]{1,3}(\\.[0-9]{1,3}){3}")) return false;
        for (String part:ip.split("\\.")) if (Integer.parseInt(part)>255) return false;
        return true;
    }
    @Override public synchronized void close() {
        if (closed) return;
        reset(); closed=true; snapshot=empty("未连接"); executor.shutdownNow(); exitExecutor.shutdownNow();
    }
}
