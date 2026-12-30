package cn.xiaoduola.gameboost;

import java.util.ArrayList;
import org.json.JSONObject;
import static cn.xiaoduola.gameboost.ConnectionDiagnostics.fields;

/** Passive, per-tunnel journal. It never calls Phoenix, opens sockets or schedules retries. */
final class FailbackDiagnostics {
    interface Sink { int add(String code, JSONObject details); }
    private final Sink sink;
    private final Slot[] slots={new Slot(),new Slot()};
    private long connected=-1;
    private boolean closed;
    private static final class Slot {
        int generation=-1,committedGeneration=-1,misses;
        long committedAt=-1,due=-1,lastSignal=-1,activeSince=-1,eligibleSince=-1;
        String waiting="";
        boolean overdue,tunnel,business;
        Candidate committed;
        Round round;
    }
    static final class Round {
        final int slot,seq,generation;
        final long start,next;
        boolean ended;
        final ArrayList<Candidate> candidates=new ArrayList<>();
        Round(int slot,int seq,int generation,long start,long next){
            this.slot=slot;this.seq=seq;this.generation=generation;this.start=start;this.next=next;
        }
    }
    static final class Candidate {
        final Round round;
        final int seq;
        final String endpoint,network;
        boolean started,responded,failed,excluded;
        Candidate(Round r,int seq,String endpoint,String network){
            this.round=r;this.seq=seq;this.endpoint=endpoint;this.network=network;
        }
    }
    FailbackDiagnostics(Sink sink){this.sink=sink;}

    private int add(String code,JSONObject details){
        if(closed || sink==null)return 0;
        try{return sink.add(code,details);}
        catch(RuntimeException|LinkageError unavailable){return 0;}
    }
    synchronized void connected(long now){if(connected<0)connected=now;}

    private Slot forGeneration(int slot,int generation,long now){
        Slot s=slots[slot];
        if(generation<s.generation)return null;
        if(generation>s.generation){
            if(s.round!=null)end(s.round,"replaced",now);
            slots[slot]=s=new Slot();
            s.generation=generation;
        }
        return s;
    }

    synchronized void waiting(int slot,int generation,long now,long probeAt,boolean relay,boolean configured,
                              boolean direct,boolean healthy){
        if(sink==null||connected<0||closed)return;
        Slot s=forGeneration(slot,generation,now);
        if(s==null||!direct||(!configured&&!relay))return;
        // Waiting is called only if probesDue returned no candidates. If the
        // scheduler moved the deadline, eligible relays were still cooling down.
        boolean cooling=s.due>0&&((now>=s.due&&probeAt>s.due)
                || probeAt==s.due&&"cooldown".equals(s.waiting));
        String reason=!healthy?"not_ready":!relay?"no_candidate":probeAt<=0||cooling?"cooldown":"waiting";
        if(!healthy) s.eligibleSince=-1;
        else if(s.eligibleSince<0)s.eligibleSince=now;
        boolean scheduled=relay&&healthy&&probeAt>0;
        if(!reason.equals(s.waiting)){
            add(scheduled&&!cooling?"failback_scheduled":"failback_waiting",fields("slot",slot,"path","direct",
                    "path_generation",generation,"issue",reason,"next_ms",scheduled?Math.max(0,probeAt-now):null));
            s.waiting=reason;
        }
        if(scheduled){if(probeAt!=s.due)s.overdue=false;s.due=probeAt;}
        if(!healthy||!relay)s.due=-1;
        if(healthy&&!relay&&configured&&now-s.eligibleSince>=60000&&!s.overdue){
            s.overdue=true;
            add("failback_alert",fields("slot",slot,"path","direct","path_generation",generation,
                    "issue","no_candidate","duration_ms",now-s.eligibleSince));
        }
    }

    synchronized Round start(int slot,int generation,long now,long next,int count){
        if(closed||sink==null)return null;
        Slot s=forGeneration(slot,generation,now);
        if(s==null)return null;
        if(s.round!=null)end(s.round,"replaced",now);
        s.waiting="waiting";s.due=-1;s.overdue=false;s.eligibleSince=now;
        int id=add("failback_round_started",fields("slot",slot,"path","direct","path_generation",generation,
                "candidates",count,"misses",s.misses,"next_ms",Math.max(0,next-now)));
        s.round=id>0?new Round(slot,id,generation,now,next):null;
        return s.round;
    }
    private static JSONObject info(Round r,Candidate c,int generation,String path,String issue,long rtt){
        return fields("slot",r.slot,"path",path,"path_generation",generation,"failback_round_seq",r.seq,
                "candidate_seq",c==null?null:c.seq,"network",c==null?null:c.network,
                "endpoint_id",c==null?null:c.endpoint,"issue",issue,"rtt_ms",rtt<0?null:rtt);
    }
    synchronized Candidate prepare(Round r,String endpoint,String network){
        if(closed||r==null||r.ended)return null;
        int id=add("candidate_prepare",fields("slot",r.slot,"path","relay","path_generation",r.generation,
                "endpoint_id",endpoint,"network",network,"failback_round_seq",r.seq));
        if(id<=0)return null;
        var c=new Candidate(r,id,endpoint,network);
        r.candidates.add(c);return c;
    }
    synchronized void stage(Candidate c,String code,String issue,long rtt){
        if(c==null||closed||c.failed||c.round.ended)return;
        if(code.equals("candidate_challenge_ok")){
            if(c.responded||rtt<0)return;
            c.responded=true;
        }
        if(code.equals("candidate_started"))c.started=true;
        if(code.endsWith("_failed")||code.equals("candidate_no_result")){
            c.failed=true;
            c.excluded=switch(issue==null?"":issue){
                case "revoked","replaced","stopped","cancelled","network_changed","selected","superseded","changed" -> true;
                default -> false;
            };
        }
        add(code,info(c.round,c,c.round.generation,"relay",issue,rtt));
    }
    synchronized void committed(Candidate c,int generation,long now){
        if(c==null||c.failed||c.round.ended||closed||slots[c.round.slot].round!=c.round)return;
        Round r=c.round;
        for(Candidate other:r.candidates)if(other!=c&&!other.failed&&!other.responded)
            stage(other,"candidate_no_result","selected",-1);
        r.ended=true;
        Slot s=slots[r.slot];
        s.round=null;s.misses=0;s.due=-1;s.activeSince=-1;s.generation=generation;
        s.committedAt=now;s.committedGeneration=generation;
        s.committed=c;s.tunnel=false;s.business=false;s.waiting="";
        add("failback_committed",info(r,c,generation,"relay",null,-1));
    }
    synchronized void end(Round r,String reason,long now){
        if(r==null||r.ended||closed)return;
        Slot s=slots[r.slot];
        for(Candidate c:r.candidates)if(!c.failed&&!c.responded)
            stage(c,c.started?"candidate_no_result":"candidate_prepare_failed",reason,-1);
        r.ended=true;
        if(s.round==r)s.round=null;
        boolean timeout="timeout".equals(reason);
        if(timeout && r.candidates.stream().noneMatch(c->c.failed&&!c.excluded)){
            reason="cancelled";
            timeout=false;
        }
        if(timeout){s.misses++;s.due=r.next;}
        else {s.waiting="";s.due=-1;}
        long wait=timeout?Math.max(0,r.next-now):0;
        add(timeout?"failback_backoff":"failback_cancelled",fields("slot",r.slot,"path","direct",
                "path_generation",r.generation,"failback_round_seq",r.seq,"issue",reason,"misses",s.misses,
                "next_ms",wait,"duration_ms",Math.max(0,now-r.start)));
        if(timeout && (s.misses==3 || s.misses%10==0)){
            add("failback_alert",fields("slot",r.slot,"path","direct","path_generation",r.generation,
                    "failback_round_seq",r.seq,"issue","misses","misses",s.misses,"next_ms",wait));
        }
    }

    /** The native callback lacks a candidate ID. Preserve it as a slot-level signal only. */
    synchronized void signal(String kind,long slot,String reason,long now){
        if(closed||sink==null||slot<0||slot>=slots.length||reason==null)return;
        String issue=switch(reason){
            case "candidate probe failed" -> "probe_failed";
            case "candidate commit failed" -> "commit_failed";
            case "original return-path validation not confirmed" -> "restore";
            default -> null;
        };
        if(issue==null)return;
        Slot s=slots[(int)slot];
        boolean restore="restore".equals(issue);
        if(!restore && s.lastSignal>=0&&now-s.lastSignal<1000)return;
        if(!restore)s.lastSignal=now;
        add(restore?"failback_restore_unconfirmed":"failback_signal",fields("slot",slot,"issue",issue));
    }

    synchronized void observe(UsageDiagnostics.Frame f,UsageDiagnostics.Probe probe){
        if(closed||sink==null||f==null||!f.ready()||f.link()==null)return;
        var link=f.link();
        for(int i=0;i<slots.length;i++){
            Slot s=slots[i];Candidate c=s.committed;
            boolean same=link.slot()==i && link.generation()==s.generation;
            if(same&&"direct".equals(link.kind())&&s.due>0&&s.round==null&&!s.overdue&&f.at()-s.due>5000){
                s.overdue=true;
                add("failback_alert",fields("slot",i,"path","direct","path_generation",s.generation,
                        "issue","overdue","duration_ms",f.at()-s.due));
            }
            if(c==null||f.at()<s.committedAt)continue;
            if(link.slot()!=i||link.generation()!=s.committedGeneration||!"relay".equals(link.kind())){
                if(s.activeSince>=0){
                    long duration=f.at()-s.activeSince;
                    if(duration>=0&&duration<60000)
                        add("failback_exit",fields("slot",i,"path","relay","path_generation",s.committedGeneration,
                                "failback_round_seq",c.round.seq,"candidate_seq",c.seq,"duration_ms",duration,"issue","exit"));
                    s.committed=null;
                }else if(link.slot()==i && link.generation()>s.committedGeneration)s.committed=null;
                continue;
            }
            if(s.activeSince<0){
                s.activeSince=f.at();
                add("failback_active",info(c.round,c,s.committedGeneration,"relay",null,-1));
            }
            if(!s.tunnel&&probe!=null&&"valid".equals(probe.result())&&probe.sent()>s.activeSince
                    &&probe.at()>=probe.sent()&&probe.at()<=f.at()&&f.at()-probe.sent()<=8000){
                s.tunnel=true;
                add("failback_tunnel_verified",fields("slot",i,"path","relay","path_generation",s.committedGeneration,
                        "failback_round_seq",c.round.seq,"candidate_seq",c.seq,"probe_result","valid",
                        "probe_tag",probe.tag(),"probe_age_ms",f.at()-probe.at(),"rtt_ms",probe.rtt()));
            }
        }
    }
    synchronized void game(UsageDiagnostics.Frame f,long since,String game,String flow,long up,long down){
        if(closed||f==null||!f.ready()||f.link()==null||!"relay".equals(f.link().kind())||up<=0||down<=0)return;
        int slot=f.link().slot();
        Slot s=slots[slot];Candidate c=s.committed;
        if(c==null||s.business||s.committedGeneration!=f.link().generation()||s.activeSince<0||since<=s.activeSince)return;
        s.business=true;
        add("failback_game_verified",fields("slot",slot,"path","relay","path_generation",s.committedGeneration,
                "failback_round_seq",c.round.seq,"candidate_seq",c.seq,"confidence","owner",
                "game",game,"flow_ref",flow,"tx",up,"rx",down,"span_ms",f.at()-since));
    }
    synchronized void close(long now){
        for(Slot s:slots)end(s.round,"stopped",now);
        closed=true;
    }
}
