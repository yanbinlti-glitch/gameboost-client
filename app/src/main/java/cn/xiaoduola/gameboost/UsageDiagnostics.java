package cn.xiaoduola.gameboost;

import java.util.ArrayDeque;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Per-tunnel observer. No timers, sends, routing decisions or game-liveness claims. */
final class UsageDiagnostics {
    static final long SAMPLE_MS=1000, MAX_SPAN_MS=2500, WINDOW_MS=5000, SUMMARY_MS=30000;
    private static final long RECENT_MS=15000, PROBE_FRESH_MS=8000, STALL_MS=3000;
    record Probe(long sent,long at,String result,long rtt,String tag) {
        boolean failed() {
            return switch (result) {
                case "none","invalid","error","send_failed" -> true;
                default -> false;
            };
        }
    }
    record Link(int slot,int generation,int pathSeq,String kind,String endpoint,String network,String reason) {
        boolean same(Link other) {
            return other!=null && slot==other.slot && generation==other.generation;
        }
    }
    record Frame(long at,boolean ready,String physical,Link link,long up,long down,long retrans,
                 long tunFailures,long localDrops,long idle,boolean degraded) { }

    private final ConnectionDiagnostics.Trace trace;
    private final ArrayDeque<JSONObject> recent=new ArrayDeque<>();
    private final int[] observedGeneration=new int[2];
    private Frame previous,base;
    private Link lastLink,boundaryLink;
    private Probe lastProbe;
    private long origin, activity=-1, oneWay=-1, failedAt=-1, boundary, windowUntil=-1, switchedAt=-1;
    private int badProbes, summaryGood, summaryBad, fault, tail, switchSeq;
    private boolean closed, reportedFailure, summaryGap, summaryMixed;
    private String issue;

    UsageDiagnostics(ConnectionDiagnostics.Trace trace) { this.trace=trace; }

    synchronized boolean due(long now,boolean ready) {
        return !closed && (previous==null || previous.ready!=ready || now-previous.at>=SAMPLE_MS);
    }

    private static void put(JSONObject data,String key,Object value) {
        try { data.put(key,value); } catch (JSONException ignored) { }
    }

    private int emit(String code,JSONObject frame,Object... pairs) {
        JSONObject data=ConnectionDiagnostics.fields(pairs);
        var keys=frame.keys();
        while (keys.hasNext()) {
            String key=keys.next();
            put(data,key,frame.opt(key));
        }
        return trace.record(code,data);
    }

    private JSONArray before(long now) {
        JSONArray history=new JSONArray();
        for (JSONObject value:recent) {
            long age=now-origin-value.optLong("since_ms");
            if (age>0 && age<=WINDOW_MS) history.put(value);
        }
        return history;
    }

    private static void delta(JSONObject row,String name,long value,long prior) {
        // A counter reset or unavailable telemetry is missing evidence, not zero traffic.
        if (prior>=0 && value>=prior) put(row,name,value-prior);
    }

    private JSONObject describe(Frame f,Frame from,Probe p,boolean fresh,boolean gap) {
        JSONObject data=ConnectionDiagnostics.fields("since_ms",f.at-origin,"physical",f.physical,
                "ready",f.ready,"degraded",f.degraded,"idle_ms",f.idle<0?null:f.idle,
                "recent_active",activity>=0 && f.at-activity<=RECENT_MS,"gap",gap,
                "probe_result",p==null?"missing":p.result,"probe_new",fresh);
        if (from!=null) {
            put(data,"span_ms",f.at-from.at);
            delta(data,"tx_bytes",f.up,from.up);
            delta(data,"rx_bytes",f.down,from.down);
            delta(data,"retrans",f.retrans,from.retrans);
            delta(data,"tun_failures",f.tunFailures,from.tunFailures);
            delta(data,"local_drops",f.localDrops,from.localDrops);
        }
        Link path=f.link;
        if (path!=null) {
            put(data,"path",path.kind);
            put(data,"slot",path.slot);
            put(data,"path_generation",path.generation);
            if (path.pathSeq>0) put(data,"path_seq",path.pathSeq);
            put(data,"network",path.network);
            if (path.endpoint!=null && !path.endpoint.isEmpty()) put(data,"endpoint_id",path.endpoint);
        }
        if (p!=null) {
            if (p.sent>=0 && p.sent<=switchedAt) put(data,"probe_before_switch",true);
            put(data,"probe_age_ms",f.at-p.at);
            if (p.sent>=0) put(data,"probe_sent_ago_ms",f.at-p.sent);
            if (p.rtt>=0) put(data,"rtt_ms",p.rtt);
            if (p.tag!=null) put(data,"probe_tag",p.tag);
        }
        return data;
    }

    private void summary(Frame f,Probe p,boolean fresh) {
        emit("usage_summary",describe(f,base,p,fresh,summaryGap),"probe_ok",summaryGood,"probe_bad",summaryBad,
                "mixed_path",summaryMixed);
        base=f;
        summaryGood=summaryBad=0;
        summaryGap=summaryMixed=false;
    }

    private void open(long now,String why,JSONObject data) {
        issue=why;
        boundary=now;
        switchSeq=0;
        reportedFailure=false;
        fault=emit("usage_fault",data,"issue",why,"before",before(now));
        tail=fault;
        windowUntil=now+WINDOW_MS;
    }

    private static String switchReason(Link from,Link to,boolean reused) {
        if (!reused && "failback".equals(to.reason)) return "failback";
        if (!to.network.equals(from.network) && !"unknown".equals(to.network)
                && !"unknown".equals(from.network)) return "network_changed";
        return reused?"unknown":to.reason;
    }

    synchronized void observe(Frame f,Probe probe) {
        if (closed || previous!=null && f.at<=previous.at) return;
        if (previous==null) origin=f.at;
        if (probe!=null && (probe.at>f.at || f.at-probe.at>PROBE_FRESH_MS)) probe=null;
        boolean gap=previous!=null && (f.at-previous.at>MAX_SPAN_MS || f.up<0 || f.down<0 ||
                previous.up<0 || previous.down<0 || f.up<previous.up || f.down<previous.down);
        boolean up=!gap && previous!=null && f.up>previous.up;
        boolean down=!gap && previous!=null && f.down>previous.down;
        boolean changed=f.link!=null && lastLink!=null && !f.link.same(lastLink);
        // A slot can become active more than once without being reinstalled. Its
        // installation cause explains only the first observation of that generation.
        boolean reused=f.link!=null && observedGeneration[f.link.slot]==f.link.generation;
        if (f.link!=null) observedGeneration[f.link.slot]=f.link.generation;
        if (changed) switchedAt=f.at;
        boolean fresh=probe!=null && probe!=lastProbe;
        boolean current=fresh && (probe.sent<0 || probe.sent>switchedAt);
        boolean valid=current && "valid".equals(probe.result);
        boolean failed=current && probe.failed();
        if (fresh) lastProbe=probe;
        if (gap || changed) {
            oneWay=-1;
            badProbes=0;
            if (gap) activity=-1;
            summaryGap|=gap;
            summaryMixed|=changed;
        }
        if (valid) {
            badProbes=0;
            summaryGood++;
        } else if (failed) {
            badProbes=failedAt>=0 && f.at-failedAt<=RECENT_MS ? badProbes+1 : 1;
            failedAt=f.at;
            summaryBad++;
        }
        if (!up || down || valid || changed) oneWay=-1;
        else if (oneWay<0) oneWay=previous.at;
        boolean active=activity>=0 && f.at-activity<=RECENT_MS;
        boolean stalled=active && oneWay>=0 && f.at-oneWay>=STALL_MS && up
                && (failed || f.degraded || !f.ready);
        boolean timedOut=changed && !reused && "path_timeout".equals(f.link.reason);
        boolean unavailable="offline".equals(f.physical);
        JSONObject row=describe(f,previous,probe,fresh,gap);
        if (changed) put(row,"mixed_path",true);
        boolean emitted=false;
        if (fault==0) {
            String why=unavailable?"network_unavailable":stalled?"flow_stall":!f.ready?"tunnel_unready":
                    (timedOut || f.degraded && active && !valid && (failed || up && !down))?"active_timeout":
                    failed && badProbes>=2?"probe_failures":null;
            if (why!=null) { open(f.at,why,row); boundaryLink=f.link; emitted=true; }
        }
        if (changed) {
            int change=emit("usage_switch",row,"fault_seq",fault==0?null:fault,"switch_reason",switchReason(lastLink,f.link,reused),
                    "from_path",lastLink.kind,"from_slot",lastLink.slot,"from_generation",lastLink.generation,
                    "from_network",lastLink.network,"before",before(f.at));
            if (fault!=0) {
                switchSeq=change;
                boundary=f.at;
                boundaryLink=f.link;
                reportedFailure=false;
                windowUntil=f.at+WINDOW_MS;
            }
            emitted=true;
        }
        if (fault!=0 && f.at>boundary) {
            boolean after=fresh && probe.sent>boundary && f.at-probe.sent<=PROBE_FRESH_MS;
            boolean stable=f.ready && !unavailable && !f.degraded && f.link!=null;
            // Exclude the interval containing the switch and every pre-switch probe.
            // Outer counters include control packets. They cannot clear a failed inner probe.
            boolean traffic=stable && up && down && previous.ready && !previous.degraded
                    && !"offline".equals(previous.physical) && f.link.same(previous.link)
                    && previous.at>=boundary && (boundaryLink==null || f.link.same(boundaryLink))
                    && !(fresh && probe.sent>=0 && probe.sent<=boundary)
                    && !"probe_failures".equals(issue) && (probe==null || !probe.failed());
            boolean verified=after && valid && f.ready && !unavailable;
            if (verified || traffic) {
                emit("usage_recovered",row,"fault_seq",fault,"switch_seq",switchSeq>0?switchSeq:null,
                        "proof",verified?"probe":"traffic","before",before(f.at));
                fault=0;
                badProbes=0;
                windowUntil=f.at+WINDOW_MS;
                emitted=true;
            } else if (switchSeq>0 && !reportedFailure && (after && failed ||
                    f.at-boundary>=WINDOW_MS && (unavailable || !f.ready || f.degraded))) {
                emit("usage_unrecovered",row,"fault_seq",fault,"switch_seq",switchSeq,"before",before(f.at));
                reportedFailure=true;
                emitted=true;
            }
        }
        if (!emitted && tail>0 && f.at<=windowUntil)
            emit("usage_sample",row,"fault_seq",tail);
        if (base==null || f.at-base.at>=SUMMARY_MS) summary(f,probe,fresh);
        if (valid || up && down && f.ready && !changed) activity=f.at;
        if (f.link!=null) lastLink=f.link;
        previous=f;
        recent.addLast(row);
        while (recent.size()>5) recent.removeFirst();
    }

    synchronized void finish(long now,boolean dropped) {
        if (closed) return;
        closed=true;
        if (previous==null) return;
        if (dropped && fault==0) {
            // A sudden close may have no preceding unhealthy tick. No invented counters.
            open(now,"abrupt_drop",ConnectionDiagnostics.fields("since_ms",Math.max(0,now-origin),
                    "probe_result","missing","gap",true));
        }
        if (previous!=base) summary(previous,lastProbe!=null && previous.at-lastProbe.at<=PROBE_FRESH_MS
                ? lastProbe:null,false);
    }
}
