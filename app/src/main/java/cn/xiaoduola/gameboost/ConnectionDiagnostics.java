package cn.xiaoduola.gameboost;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.ConnectivityManager;
import android.net.Network;
import android.os.Bundle;
import android.os.SystemClock;
import org.json.JSONArray;
import org.json.JSONObject;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

/** Small authenticated outbox with no dependency on the VPN or lease workers. */
final class ConnectionDiagnostics {
    private static final long MAX_AGE_MS = 3 * 86400000L;
    // Two slots, two rounds of up to 15s entry + 10s warmup, with a 500ms
    // path retry. Keep room for start/result pairs and the actual UDP samples.
    private static final int STARTUP_EVENTS = 480, MAX_MILESTONES = 90, MAX_EVENTS = 512, BATCH = 24;
    // The existing diagnostics endpoint accepts a 16 KiB JSON body.
    private static final int BATCH_BYTES = 14 * 1024, OFFLINE_SUMMARIES = 30;
    private static final ScheduledExecutorService STORAGE = Executors.newSingleThreadScheduledExecutor();
    private static final ExecutorService NETWORK = Executors.newSingleThreadExecutor();
    // One drain task for the entire buffer. Never submit one unbounded executor
    // task per frame when SharedPreferences or the storage thread is stalled.
    private static final ArrayDeque<JSONObject> PENDING = new ArrayDeque<>();
    private static boolean resumeQueued;
    private static ScheduledFuture<?> flushTask;
    private static boolean inFlight,waitingForUpgrade,pendingDuringUpload;
    private static long capabilityUntil, retryMs = 2000;
    private static boolean supported,businessSupported;

    private ConnectionDiagnostics() {}

    static String id() { return UUID.randomUUID().toString().replace("-", ""); }

    static JSONObject fields(Object... entries) {
        JSONObject value = new JSONObject();
        try {
            for (int i = 0; i < entries.length; i += 2) value.put((String) entries[i], entries[i + 1]);
        } catch (org.json.JSONException ignored) { /* Numeric fields are bounded at their source. */ }
        return value;
    }

    static Trace begin(Context context) { return begin(context, id()); }

    static Trace begin(Context context, String attempt) {
        Trace trace = new Trace(context, attempt, AccountClient.diagnosticDevice(context),
                AccountClient.selected(context), SystemClock.elapsedRealtime());
        if (!trace.device.isEmpty()) {
            String network="unknown";
            try { network=networkName(context, NetworkPaths.underlying(context)); }
            catch (RuntimeException ignored) { /* Missing network metadata is permitted. */ }
            trace.record("started", fields("app_version", BuildConfig.VERSION_NAME,"network",network));
        }
        return trace;
    }

    static Trace restore(Context context, Bundle saved) {
        if (saved == null) return null;
        String attempt = saved.getString("id", "");
        if (!attempt.matches("[0-9a-f]{32}")) return null;
        Trace trace = new Trace(context, attempt, saved.getString("device", ""), saved.getString("route", ""),
                saved.getLong("started", SystemClock.elapsedRealtime()));
        trace.sequence = saved.getInt("event_seq", 0);
        trace.milestones = saved.getInt("milestones", 0);
        trace.startupEvents = saved.getInt("startup_events", 0);
        trace.leaseRef = saved.getString("lease_ref", "");
        return trace;
    }

    static String networkName(Context context, Network network) {
        try {
            ConnectivityManager manager = context.getSystemService(ConnectivityManager.class);
            if (manager == null || network == null) return "unknown";
            return switch (NetworkPaths.type(manager, network)) {
                case NetworkRecovery.WIFI -> "wifi";
                case NetworkRecovery.CELL -> "cellular";
                case NetworkRecovery.OTHER -> "other";
                default -> "unknown";
            };
        } catch (RuntimeException ignored) { return "unknown"; }
    }

    static String probeTag(byte[] packet) {
        return digestPrefix(Arrays.copyOfRange(packet, 4, packet.length), 8);
    }

    static String diagnosticId(String device, String attempt) {
        if (device.isEmpty()) return "";
        String digest = digestPrefix(("gb-diag-v1:" + device + ":" + attempt).getBytes(StandardCharsets.UTF_8), 12);
        return digest.isEmpty() ? "" : "GB-" + digest;
    }

    private static String digestPrefix(byte[] bytes, int length) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(bytes);
            StringBuilder result = new StringBuilder(length * 2);
            for (int i = 0; i < length; i++) {
                result.append(Character.forDigit((digest[i] >>> 4) & 15, 16));
                result.append(Character.forDigit(digest[i] & 15, 16));
            }
            return result.toString();
        } catch (NoSuchAlgorithmException ignored) { return ""; }
    }

    static final class Trace {
        final String id, device;
        private final String route;
        private final long started;
        private final Context app;
        private int milestones, startupEvents, sequence;
        private String leaseRef = "";
        private boolean interfaceReady;

        private Trace(Context context, String id, String device, String route, long started) {
            this.app = context.getApplicationContext();
            this.id = id;
            this.device = device;
            this.route = route;
            this.started = started;
        }

        String diagnosticId() {
            return device.equals(AccountClient.diagnosticDevice(app))
                    ? ConnectionDiagnostics.diagnosticId(device, id) : "";
        }

        synchronized void bindLease(String leaseId) {
            // Same-tunnel renewals keep the original binding. Never persist the raw authorization.
            if (leaseRef.isEmpty() && leaseId != null && leaseId.matches("[a-f0-9]{32}"))
                leaseRef = digestPrefix(leaseId.getBytes(StandardCharsets.US_ASCII), 8);
        }

        synchronized String leaseReference(){return leaseRef;}

        synchronized void interfaceEstablished() {
            interfaceReady=true;
            record("vpn_established",fields());
        }

        synchronized String startupFailure() {
            if (leaseRef.isEmpty()) return "lease_unavailable";
            return interfaceReady ? "tunnel_start_failed" : "vpn_start_failed";
        }

        synchronized Bundle save() {
            Bundle value = new Bundle();
            value.putString("id", id);
            value.putString("device", device);
            value.putString("route", route);
            value.putLong("started", started);
            value.putInt("event_seq", sequence);
            value.putInt("milestones", milestones);
            value.putInt("startup_events", startupEvents);
            value.putString("lease_ref", leaseRef);
            return value;
        }

        synchronized int record(String code, JSONObject data) {
            if (device.isEmpty()) return 0;
            if (!important(code) && !code.startsWith("usage_") && !business(code)) {
                if (data.has("round")) {
                    if (startupEvents++ >= STARTUP_EVENTS) return 0;
                } else if (milestones++ >= MAX_MILESTONES) return 0;
            }
            try {
                if (startupEvents>STARTUP_EVENTS && important(code)) data.put("evidence_limited",true);
                if (milestones>MAX_MILESTONES) data.put("history_limited",true);
                data.put("elapsed_ms", Math.max(0, SystemClock.elapsedRealtime() - started));
                data.put("event_seq", ++sequence);
                // A failed DNS lookup or socket setup has no installed path generation.
                // Reuse its opening event number instead of creating a new identifier.
                if ("handshake_started".equals(code)) data.put("path_seq", sequence);
                if ("usage_fault".equals(code) || "game_fault".equals(code)) data.put("fault_seq", sequence);
                if ("failback_round_started".equals(code)) data.put("failback_round_seq",sequence);
                if ("candidate_prepare".equals(code)) data.put("candidate_seq",sequence);
                if (!leaseRef.isEmpty()) data.put("lease_ref", leaseRef);
            }
            catch (org.json.JSONException ignored) { return 0; }
            long at = System.currentTimeMillis();
            JSONObject event = fields("attempt", id, "event_id", ConnectionDiagnostics.id(), "route_id", route,
                    "at", at / 1000d, "code", code, "details", data);
            enqueue(app,fields("device",device,"at",at,"event",event));
            if (switch(code) {
                case "failed","dropped","usage_fault","game_fault","game_report",
                     "failback_alert","failback_restore_unconfirmed","failback_exit" -> true;
                default -> false;
            }) {
                try {
                    // Use the event's original binding, even if the user has switched accounts.
                    String publicId=ConnectionDiagnostics.diagnosticId(device,id);
                    if ("failed".equals(code)||"dropped".equals(code))
                        LocalOperationLog.failure(at,device,publicId,"dropped".equals(code),data.optString("reason"),sequence);
                    else LocalOperationLog.incident(at,device,publicId,sequence,code,data.optString("issue"));
                } catch (RuntimeException ignored) { /* UI history must not block teardown. */ }
            }
            return sequence;
        }
    }

    static boolean business(String code) {
        return code.startsWith("game_") || code.startsWith("failback_") || code.startsWith("candidate_");
    }

    private static boolean important(String code) {
        return "failed".equals(code) || "cancelled".equals(code) || "connected".equals(code)
                || "warmup_result".equals(code) || "entry_result".equals(code)
                || "dropped".equals(code) || "disconnected".equals(code);
    }

    static void resume(Context context) {
        Context app = context.getApplicationContext();
        synchronized (PENDING) {
            if (resumeQueued) return;
            resumeQueued=true;
            STORAGE.execute(() -> {
                synchronized (PENDING) { resumeQueued=false; }
                schedule(app,0);
            });
        }
    }

    private static int priority(JSONObject entry) {
        String code=entry.optJSONObject("event").optString("code");
        return switch (code) {
            case "usage_summary","game_snapshot" -> 0;
            case "usage_sample","game_window","failback_waiting","failback_signal" -> 1;
            case "usage_fault","usage_recovered","usage_unrecovered","game_fault","game_report",
                 "game_recovered","game_reconnected","failback_alert","failback_restore_unconfirmed","failback_exit",
                 "failback_committed","failback_active","failback_game_verified","failback_tunnel_verified" -> 3;
            default -> important(code)?4:2;
        };
    }

    private static boolean sameTrace(JSONObject a,JSONObject b) {
        return a.optString("device").equals(b.optString("device"))
                && a.optJSONObject("event").optString("attempt").equals(b.optJSONObject("event").optString("attempt"));
    }

    private static void truncated(JSONObject entry) {
        JSONObject data=entry.optJSONObject("event").optJSONObject("details");
        if (data!=null) try { data.put("history_limited",true); } catch (org.json.JSONException ignored) { }
    }

    private static void enqueue(Context app,JSONObject entry) {
        synchronized (PENDING) {
            if (priority(entry)==0) {
                int kept=0;
                for (var it=PENDING.descendingIterator();it.hasNext();) {
                    JSONObject older=it.next();
                    if (priority(older)==0 && sameTrace(older,entry) && ++kept>=OFFLINE_SUMMARIES) {
                        it.remove();
                        truncated(entry);
                        break;
                    }
                }
            }
            if (PENDING.size()>=MAX_EVENTS) {
                JSONObject victim=null;
                int lowest=priority(entry);
                for (JSONObject older:PENDING) {
                    int rank=priority(older);
                    if (rank<lowest || (victim==null && rank==lowest)) {
                        victim=older;
                        lowest=rank;
                        if (rank==0) break;
                    }
                }
                JSONObject lost=victim==null?entry:victim;
                if (victim!=null) PENDING.removeFirstOccurrence(victim);
                if (victim!=null && sameTrace(lost,entry)) truncated(entry);
                else {
                    // Never mutate persisted or in-flight evidence, or flag another account.
                    for (var it=PENDING.descendingIterator();it.hasNext();) {
                        JSONObject newer=it.next();
                        if (sameTrace(lost,newer)) { truncated(newer); break; }
                    }
                }
                if (victim==null) return;
            }
            boolean first=PENDING.isEmpty();
            PENDING.addLast(entry);
            if (first) STORAGE.execute(() -> drain(app));
        }
    }

    private static void drain(Context app) {
        JSONObject[] writes;
        synchronized (PENDING) {
            writes=PENDING.toArray(new JSONObject[0]);
            PENDING.clear();
        }
        // No lock shared with the VPN thread during JSON parsing or disk access.
        JSONArray queue=read(app);
        trim(queue);
        for (JSONObject entry:writes) {
            queue.put(entry);
            if (priority(entry)==0) {
                int kept=0;
                for (int i=queue.length()-1;i>=0;i--) {
                    JSONObject older=queue.optJSONObject(i);
                    if (priority(older)==0 && sameTrace(older,entry) && ++kept>OFFLINE_SUMMARIES) {
                        queue.remove(i);
                        truncated(entry);
                    }
                }
            }
            if (queue.length()>MAX_EVENTS) evict(queue);
        }
        persist(app,queue);
        schedule(app,300);
    }

    private static SharedPreferences prefs(Context app) {
        return app.getSharedPreferences("connection_diagnostics", Context.MODE_PRIVATE);
    }

    private static JSONArray read(Context app) {
        try { return new JSONArray(prefs(app).getString("outbox", "[]")); }
        catch (org.json.JSONException ignored) { return new JSONArray(); }
    }

    private static void persist(Context app, JSONArray queue) {
        prefs(app).edit().putString("outbox", queue.toString()).apply();
    }

    private static void trim(JSONArray queue) {
        long cutoff = System.currentTimeMillis() - MAX_AGE_MS;
        for (int i = queue.length() - 1; i >= 0; i--) {
            JSONObject entry = queue.optJSONObject(i);
            if (entry == null || entry.optJSONObject("event") == null || entry.optLong("at") < cutoff) queue.remove(i);
        }
        while (queue.length()>MAX_EVENTS) evict(queue);
    }

    private static void evict(JSONArray queue) {
        int index=0, lowest=5;
        for (int i=0;i<queue.length();i++) {
            int rank=priority(queue.optJSONObject(i));
            if (rank<lowest) { index=i; lowest=rank; }
            if (lowest==0) break;
        }
        JSONObject evicted=queue.optJSONObject(index);
        queue.remove(index);
        // A different user or a reconnect may have filled the last slot.
        // Report the gap on the newest surviving event of the affected trace.
        for (int i=queue.length()-1;i>=0;i--) {
            JSONObject retained=queue.optJSONObject(i);
            if (sameTrace(evicted,retained)) {
                truncated(retained);
                break;
            }
        }
    }

    private static void schedule(Context app, long delay) {
        if (inFlight) { pendingDuringUpload=true; return; }
        if (waitingForUpgrade && flushTask!=null && delay<=300) {
            waitingForUpgrade=false;
            flushTask.cancel(false);
        }
        if (flushTask == null || flushTask.isDone())
            flushTask = STORAGE.schedule(() -> flush(app), delay, TimeUnit.MILLISECONDS);
    }

    private static void flush(Context app) {
        flushTask = null;
        waitingForUpgrade=pendingDuringUpload=false;
        String device = AccountClient.diagnosticDevice(app);
        JSONArray queue = read(app);
        int before = queue.length();
        trim(queue);
        if (before != queue.length()) persist(app, queue);
        if (device.isEmpty()) return;
        boolean pending=false;
        for (int i=0;i<queue.length();i++)
            if (device.equals(queue.optJSONObject(i).optString("device"))) { pending=true; break; }
        if (!pending) return;
        inFlight = true;
        // The queue is a private immutable snapshot. Capability negotiation and HTTP never
        // hold a path lock, the account request lock, or the storage executor.
        NETWORK.execute(() -> {
            Set<String> ids = new HashSet<>();
            boolean delivered = false, deferred=false;
            long now = SystemClock.elapsedRealtime();
            try {
                if (now >= capabilityUntil) {
                    JSONObject caps=AccountClient.monitorCapabilities(app);
                    supported=caps.optInt("connection_monitor")==1;
                    businessSupported=supported && caps.optInt("business_monitor")==1;
                    capabilityUntil = now + (businessSupported ? 3600000 : 900000);
                }
                if (supported) {
                    JSONArray batch = new JSONArray();
                    Set<String> extended = new HashSet<>();
                    int bytes=0;
                    for (int i=0;i<queue.length() && batch.length()<BATCH;i++) {
                        JSONObject entry=queue.optJSONObject(i);
                        if (!device.equals(entry.optString("device"))) continue;
                        JSONObject event=entry.optJSONObject("event");
                        boolean optional=business(event.optString("code"));
                        if (optional && !businessSupported) continue;
                        int size=event.toString().getBytes(StandardCharsets.UTF_8).length+1;
                        if (bytes+size>BATCH_BYTES && batch.length()>0) break;
                        bytes+=size;
                        batch.put(event);
                        String id=event.optString("event_id");
                        ids.add(id);
                        if (optional) extended.add(id);
                    }
                    deferred=batch.length()==0;
                    JSONObject reply = deferred ? null : AccountClient.uploadDiagnostics(app, device, batch);
                    if (reply != null && reply.optBoolean("ok")) {
                        // A rolled-back server can acknowledge only lifecycle events.
                        if (!extended.isEmpty()) {
                            Set<String> handled=new HashSet<>();
                            for(String key:new String[]{"business_ack","business_rejected"}) {
                                JSONArray list=reply.optJSONArray(key);
                                if(list!=null) for(int i=0;i<list.length();i++) handled.add(list.optString(i));
                            }
                            extended.removeAll(handled);
                            ids.removeAll(extended);
                            if(!reply.has("business_ack") && !reply.has("business_rejected")) {
                                businessSupported=false;
                                capabilityUntil=now+60000;
                            }
                        }
                        JSONArray retry = reply.has("retry_ids") ? reply.getJSONArray("retry_ids") : new JSONArray();
                        for (int i=0;i<retry.length();i++) ids.remove(retry.getString(i));
                        delivered = !ids.isEmpty();
                    }
                }
            } catch (Exception ignored) { /* Retry independently when the platform is reachable. */ }
            boolean accepted = delivered;
            long wait = (!supported || deferred) && capabilityUntil > now ? capabilityUntil - now : 0;
            boolean oldPlatform=deferred;
            STORAGE.execute(() -> {
                if (oldPlatform) {
                    inFlight=false;
                    waitingForUpgrade=!pendingDuringUpload;
                    schedule(app,pendingDuringUpload?300:Math.max(1000,wait));
                } else complete(app, ids, accepted, wait);
            });
        });
    }

    private static void complete(Context app, Set<String> ids, boolean delivered, long capabilityWait) {
        inFlight = false;
        if (delivered) {
            JSONArray queue = read(app);
            for (int i = queue.length() - 1; i >= 0; i--) {
                JSONObject entry = queue.optJSONObject(i);
                JSONObject event = entry == null ? null : entry.optJSONObject("event");
                if (event != null && ids.contains(event.optString("event_id"))) queue.remove(i);
            }
            persist(app, queue);
            retryMs = 2000;
            schedule(app, 1200);
        } else {
            schedule(app, Math.max(retryMs, capabilityWait));
            retryMs = Math.min(120000, retryMs * 2);
        }
    }
}
