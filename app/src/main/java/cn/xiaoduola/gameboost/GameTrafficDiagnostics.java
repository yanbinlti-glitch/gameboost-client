package cn.xiaoduola.gameboost;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import org.json.JSONArray;
import org.json.JSONObject;

import static cn.xiaoduola.gameboost.ConnectionDiagnostics.fields;
import static cn.xiaoduola.gameboost.UsageDiagnostics.Frame;
import static cn.xiaoduola.gameboost.UsageDiagnostics.Probe;

/**
 * Observes attributed gameplay separately from the outer counters. These times
 * affect the journal and display only. Nothing here can initiate a route change.
 */
final class GameTrafficDiagnostics {
    private static final long WARN=3000, STALL=6000, RECENT=15000, STALE=3500;
    private static final int MAX_FLOWS=56;
    record Status(String state,String label,boolean alert){}
    record Interval(long at,long up,long down,long sent,long received,int flags){}
    private static final class Flow {
        final String game,ref,protocol;
        final long generation,born;
        final ArrayDeque<Interval> before=new ArrayDeque<>(),after=new ArrayDeque<>();
        long observed=-1,up,down,sent,received,inReset,outReset,writeFail,filtered,fin;
        long lastUp=-1,lastDown=-1,duplex=-1,waiting=-1,waitingPackets,waitingBytes,lastTx=-1;
        long faultAt=-1,postUntil=-1;
        int attempts,seq,postSeq;
        boolean warned,ended;
        String issue="";
        Flow(JSONObject row,long now){
            ref=row.optString("flow_ref");game=row.optString("game");protocol=row.optString("protocol");
            generation=row.optLong("generation");born=now;
        }
        void restartWait(){
            waiting=-1;attempts=0;waitingPackets=waitingBytes=0;warned=false;lastTx=-1;
        }
        void resetInterval(){
            restartWait();lastUp=lastDown=duplex=-1;
        }
        boolean sameGame(Flow other){
            return game.equals(other.game)&&protocol.equals(other.protocol);
        }
    }

    private final FailbackDiagnostics.Sink sink;
    private final FailbackDiagnostics failback;
    private final LinkedHashMap<String,Flow> flows=new LinkedHashMap<>();
    private final HashMap<String,Status> statuses=new HashMap<>();
    private final HashMap<String,Flow> focus=new HashMap<>();
    private final String primary;
    private Frame previous;
    private Probe currentProbe;
    private long lastGap=-1,lastSnapshot=-1,lastReport=-1,boundary=-1,lost;
    private boolean missing,closed;

    GameTrafficDiagnostics(FailbackDiagnostics.Sink sink,String primary,FailbackDiagnostics failback){
        this.sink=sink;this.primary=primary;this.failback=failback;
    }

    private static Status describe(String state){
        return switch(state){
            case "stalled" -> new Status(state,"游戏回包中断",true);
            case "reset" -> new Status(state,"游戏连接已重置",true);
            case "local" -> new Status(state,"游戏数据交付异常",true);
            case "suspected" -> new Status(state,"游戏回包待确认",false);
            case "duplex" -> new Status(state,"游戏近期有双向收发",false);
            case "recovered" -> new Status(state,"游戏收发已恢复",false);
            case "reconnected" -> new Status(state,"游戏新连接有双向收发",false);
            case "idle" -> new Status(state,"游戏暂无活跃收发",false);
            case "gap" -> new Status(state,"游戏收发数据缺失",false);
            default -> new Status("unknown","游戏连接未确认",false);
        };
    }
    synchronized Status status(long now){return status(primary,now);}
    synchronized Status status(String game,long now){
        if(closed||previous==null)return describe("unknown");
        if(missing||now-previous.at()>STALE)return describe("gap");
        return statuses.getOrDefault(game,describe("unknown"));
    }
    private static int priority(String state){
        return switch(state){
            case "stalled","reset","local" -> 5;
            case "suspected" -> 4;
            case "recovered","reconnected" -> 3;
            case "duplex" -> 2;
            default -> 1;
        };
    }
    private void show(Flow flow,String state){
        Status old=statuses.get(flow.game);
        if(old!=null&&priority(old.state())>priority(state))return;
        statuses.put(flow.game,describe(state));focus.put(flow.game,flow);
    }
    private int emit(String code,JSONObject data){
        try{return sink.add(code,data);}
        catch(RuntimeException|LinkageError ignored){return 0;}
    }
    private static void put(JSONObject row,String key,Object value){
        try{row.put(key,value);}catch(org.json.JSONException ignored){}
    }
    private JSONObject data(Frame f,Flow flow,String game,String state,String issue){
        var link=f.link();
        JSONObject row=fields("game",game,"state",state,"issue",issue,"ready",f.ready(),
                "physical",f.physical(),"degraded",f.degraded(),"confidence",flow==null?"unknown":"owner");
        if(link!=null){
            put(row,"slot",link.slot());put(row,"path_generation",link.generation());
            put(row,"path",link.kind());put(row,"network",link.network());
            put(row,"endpoint_id",link.endpoint());if(link.pathSeq()>0)put(row,"path_seq",link.pathSeq());
        }
        if(flow!=null){
            put(row,"flow_ref",flow.ref);put(row,"generation",flow.generation);put(row,"protocol",flow.protocol);
            if(flow.lastUp>=0)put(row,"tx_age_ms",Math.max(0,f.at()-flow.lastUp));
            if(flow.lastDown>=0)put(row,"rx_age_ms",Math.max(0,f.at()-flow.lastDown));
        }
        Probe p=currentProbe;
        if(p!=null&&p.at()<=f.at()&&p.at()>=p.sent()&&p.sent()>=0&&f.at()-p.sent()<=8000){
            put(row,"probe_result",p.result());put(row,"probe_age_ms",f.at()-p.at());
            put(row,"probe_before_switch",p.sent()<=boundary);put(row,"probe_tag",p.tag());
            if(p.rtt()>=0)put(row,"rtt_ms",p.rtt());
        }else put(row,"probe_result","missing");
        return row;
    }
    private static JSONArray history(Iterable<Interval> intervals,long now){
        JSONArray rows=new JSONArray();
        for(var sample:intervals){
            long age=now-sample.at();
            if(age>=0&&age<=45000)rows.put(new JSONArray().put(age).put(sample.up()).put(sample.down())
                    .put(sample.sent()).put(sample.received()).put(sample.flags()));
        }
        return rows;
    }
    private void window(Flow flow,Frame f,boolean partial){
        if(flow.postSeq==0)return;
        JSONObject row=data(f,flow,flow.game,"unknown",null);
        put(row,"fault_seq",flow.postSeq);put(row,"frames",history(flow.after,f.at()));
        if(partial)put(row,"partial",true);
        emit("game_window",row);flow.after.clear();flow.postSeq=0;
    }
    private void collect(Flow flow,Frame f,Interval delta){
        while(flow.before.size()>=30)flow.before.removeFirst();
        flow.before.addLast(delta);
        if(flow.postSeq>0){
            if(flow.after.size()<15)flow.after.addLast(delta);
            if(flow.after.size()>=15||f.at()>=flow.postUntil)window(flow,f,false);
        }
    }
    private void gap(Frame f,String reason){
        if(lastGap<0||f.at()-lastGap>=30000){
            JSONObject row=data(f,null,primary,"gap",reason);put(row,"gap",true);
            put(row,"gap_count",Math.max(0,lost));emit("game_gap",row);lastGap=f.at();
        }
    }
    synchronized void observe(Frame f,Probe probe,JSONObject sample){
        if(closed||f==null||previous!=null&&f.at()<=previous.at())return;
        currentProbe=probe;
        var list=sample==null?null:sample.optJSONArray("flows");
        long drops=sample==null?-1:sample.optLong("gap_count",-1);
        boolean switched=previous==null || f.link()==null || !f.link().same(previous.link()) ||
                !f.physical().equals(previous.physical());
        missing=list==null||list.length()>MAX_FLOWS||drops<0||drops!=lost||
                previous!=null&&f.at()-previous.at()>UsageDiagnostics.MAX_SPAN_MS;
        boolean reset=missing||switched||!f.ready()||"offline".equals(f.physical())||previous==null||!previous.ready();
        if(reset)boundary=f.at();
        lost=drops;
        statuses.clear();focus.clear();
        if(missing)gap(f,list==null?"unsupported":"gap");
        for(Iterator<Flow> it=flows.values().iterator();it.hasNext();){
            Flow flow=it.next();
            if(flow.postSeq>0&&f.at()>=flow.postUntil+2500)window(flow,f,true);
            if(f.at()-flow.observed>90000){window(flow,f,true);it.remove();}
        }
        boolean portHint=false;
        if(list!=null&&list.length()<=MAX_FLOWS){
            for(int i=0;i<list.length();i++){
                var row=list.optJSONObject(i);
                if(row==null||!row.optBoolean("core"))continue;
                if(!"owner".equals(row.optString("confidence"))){
                    if("port".equals(row.optString("confidence"))&&row.optLong("sample_age_ms",Long.MAX_VALUE)<=RECENT)
                        portHint=true;
                    continue;
                }
                String ref=row.optString("flow_ref"),game=row.optString("game");
                if(!ref.matches("[0-9a-f]{16}")||GameCatalog.find(game)==null||row.optLong("generation")<=0
                        ||row.optLong("tx",-1)<0||row.optLong("rx",-1)<0)continue;
                String key=ref+"/"+row.optLong("generation")+"/"+game;
                Flow flow=flows.get(key);
                if(flow==null){
                    if(flows.size()>=MAX_FLOWS){gap(f,"gap");continue;}
                    flows.put(key,flow=new Flow(row,f.at()));
                }
                measure(flow,row,f,reset,switched);
            }
        }
        for(Flow flow:flows.values()){
            if(flow.seq!=0)show(flow,issueState(flow.issue));
        }
        if(!missing&&(lastSnapshot<0||f.at()-lastSnapshot>=30000)){
            Flow flow=focus.get(primary);
            JSONObject summary=data(f,flow,primary,statuses.getOrDefault(primary,describe("unknown")).state(),null);
            // A matching port alone can belong to another app. Never attach its tuple, counts or flow tag.
            if(flow==null&&portHint)put(summary,"confidence","port");
            if(flow!=null){
                long up=0,down=0,sent=0,received=0;
                for(Interval interval:flow.before)if(f.at()-interval.at()<30000){
                    up+=interval.up();down+=interval.down();sent+=interval.sent();received+=interval.received();
                    if((interval.flags()&1)!=0)put(summary,"partial",true);
                    if((interval.flags()&2)!=0)put(summary,"mixed_path",true);
                }
                counts(summary,up,down,sent,received);
            }
            put(summary,"span_ms",lastSnapshot<0?0:Math.min(30000,f.at()-lastSnapshot));
            emit("game_snapshot",summary);lastSnapshot=f.at();
        }
        previous=f;
    }

    private static void counts(JSONObject data,long up,long down,long sent,long received){
        put(data,"tx",up);put(data,"rx",down);put(data,"tx_bytes",sent);put(data,"rx_bytes",received);
    }
    private static String issueState(String issue){
        return switch(issue){
            case "reset_in","reset_out" -> "reset";
            case "tun_write","filter" -> "local";
            default -> "stalled";
        };
    }
    private void measure(Flow flow,JSONObject row,Frame f,boolean reset,boolean switched){
        long now=f.at();
        long up=row.optLong("tx")-flow.up,down=row.optLong("rx")-flow.down;
        long sent=row.optLong("tx_bytes")-flow.sent,received=row.optLong("rx_bytes")-flow.received;
        long rstIn=row.optLong("reset_in")-flow.inReset,rstOut=row.optLong("reset_out")-flow.outReset;
        long write=row.optLong("tun_failures")-flow.writeFail,filter=row.optLong("up_drops")-flow.filtered;
        boolean baseline=flow.observed<0||previous==null||flow.observed!=previous.at();
        boolean decreased=up<0||down<0||sent<0||received<0||rstIn<0||rstOut<0||write<0||filter<0;
        long start=flow.observed;
        flow.up=row.optLong("tx");flow.down=row.optLong("rx");
        flow.sent=row.optLong("tx_bytes");flow.received=row.optLong("rx_bytes");
        flow.inReset=row.optLong("reset_in");flow.outReset=row.optLong("reset_out");
        flow.writeFail=row.optLong("tun_failures");flow.filtered=row.optLong("up_drops");
        flow.fin=row.optLong("fin");flow.observed=now;
        if(flow.fin>0||flow.inReset>0||flow.outReset>0)flow.ended=true;
        if(decreased||baseline||reset){
            flow.resetInterval();
            if(decreased)gap(f,"gap");
            collect(flow,f,new Interval(now,0,0,0,0,1|(switched?2:0)));
            show(flow,"unknown");
            return;
        }
        collect(flow,f,new Interval(now,up,down,sent,received,0));
        if(up>0)flow.lastUp=now;
        if(down>0)flow.lastDown=now;
        if(flow.lastUp>=0&&flow.lastDown>=0&&now-Math.min(flow.lastUp,flow.lastDown)<=3000)
            flow.duplex=Math.min(flow.lastUp,flow.lastDown);
        String issue=rstIn>0?"reset_in":rstOut>0?"reset_out":write>0?"tun_write":filter>0?"filter":null;
        if(down>0||flow.ended||flow.lastTx>=0&&now-flow.lastTx>UsageDiagnostics.MAX_SPAN_MS)flow.restartWait();
        if(!flow.ended&&up>0&&down==0&&flow.duplex>=0&&(now-flow.duplex<=RECENT||flow.waiting>=0)){
            if(flow.waiting<0)flow.waiting=start;
            flow.lastTx=now;flow.waitingPackets+=up;flow.waitingBytes+=sent;flow.attempts++;
        }
        long stall=flow.waiting<0?0:now-flow.waiting;
        if(flow.seq==0&&stall>=WARN&&flow.attempts>=2&&!flow.warned){
            flow.warned=true;
            var warning=data(f,flow,flow.game,"suspected","suspected");
            put(warning,"stall_ms",stall);counts(warning,flow.waitingPackets,0,flow.waitingBytes,0);
            emit("game_warning",warning);
        }
        if(issue==null&&stall>=STALL&&flow.attempts>=3&&up>0)issue="no_downlink";
        if(flow.seq==0&&issue!=null){
            window(flow,f,true);
            var fault=data(f,flow,flow.game,issueState(issue),issue);
            if("no_downlink".equals(issue))counts(fault,flow.waitingPackets,0,flow.waitingBytes,0);
            else counts(fault,up,down,sent,received);
            put(fault,"span_ms",Math.max(stall,now-start));put(fault,"stall_ms",stall);
            put(fault,"tun_failures",write);put(fault,"up_drops",filter);
            put(fault,"resets",rstIn+rstOut);put(fault,"frames",history(flow.before,now));
            flow.seq=emit("game_fault",fault);flow.issue=issue;flow.faultAt=now;
            flow.postSeq=flow.seq;flow.postUntil=now+15000;
        }
        String state=flow.warned?"suspected":!flow.ended&&flow.duplex>=0&&now-flow.duplex<=3000?
                "duplex":flow.ended?"unknown":"idle";
        if(!flow.ended&&issue==null&&up>0&&down>0&&!f.degraded()&&start>=boundary){
            if(failback!=null)failback.game(f,start,flow.game,flow.ref,up,down);
            for(Flow old:flows.values()){
                if(old.seq==0||start<old.faultAt||!flow.sameGame(old))continue;
                boolean fresh=old!=flow;
                // A concurrent game socket is not evidence about an open stalled socket.
                if(fresh && (!old.ended || flow.born<=old.faultAt || flow.generation<=old.generation))continue;
                if(!fresh&&old.issue.startsWith("reset"))continue;
                String recovered=fresh?"reconnected":"recovered";
                var proof=data(f,flow,flow.game,recovered,null);
                if(proof.optBoolean("probe_before_switch"))continue;
                counts(proof,up,down,sent,received);put(proof,"span_ms",now-start);
                put(proof,"fault_seq",old.seq);put(proof,"duration_ms",now-old.faultAt);
                if(fresh){
                    put(proof,"reconnects",1);put(proof,"fin",old.fin);
                    put(proof,"resets",old.inReset+old.outReset);
                }
                if(emit(fresh?"game_reconnected":"game_recovered",proof)>0){
                    old.seq=0;state=recovered;old.restartWait();
                }
            }
        }
        show(flow,state);
    }

    synchronized boolean report(long now){return report(primary,now);}
    synchronized boolean report(String game,long now){
        if(closed||lastReport>=0&&now-lastReport<15000)return false;
        Flow flow=focus.get(game);
        boolean fresh=previous!=null&&!missing&&now>=previous.at()&&now-previous.at()<=STALE;
        JSONObject row=fresh?data(previous,flow,game,"reported","manual"):
                fields("state","reported","issue","manual","game",game,"gap",true,"confidence","unknown");
        if(fresh){
            put(row,"sample_age_ms",now-previous.at());
            if(flow!=null)put(row,"frames",history(flow.before,now));
        }
        if(emit("game_report",row)<=0)return false;
        lastReport=now;return true;
    }
    synchronized void close(long now){
        if(closed)return;
        closed=true;
        if(previous!=null)for(Flow f:flows.values())window(f,previous,true);
        flows.clear();focus.clear();statuses.clear();
    }
}
