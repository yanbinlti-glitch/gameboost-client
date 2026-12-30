package cn.xiaoduola.gameboost;

import java.util.ArrayList;
import java.util.List;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35)
public class FailbackDiagnosticsTest {
    final List<String> events=new ArrayList<>();
    final List<JSONObject> rows=new ArrayList<>();
    final FailbackDiagnostics fb=new FailbackDiagnostics((code,data)->{
        events.add(code);rows.add(data);return events.size();
    });
    UsageDiagnostics.Frame frame(long now,int slot,int generation,String path) {
        var link=new UsageDiagnostics.Link(slot,generation,1,path,"n","cellular","failback");
        return new UsageDiagnostics.Frame(now,true,"cellular",link,0,0,0,0,0,0,false);
    }
    @Test public void candidateSuccessIsNotActiveAndProbeIsNotGaming(){
        fb.connected(0);
        fb.waiting(0,1,100,12000,true,true,true,true);
        assertEquals(List.of("failback_scheduled"),events);
        var r=fb.start(0,1,12000,27000,2);
        var c=fb.prepare(r,"n","cellular");
        var other=fb.prepare(r,"other","cellular");
        fb.stage(other,"candidate_prepare_failed","resolve",-1);
        fb.stage(c,"candidate_started",null,-1);
        fb.stage(c,"candidate_challenge_ok",null,34);
        fb.stage(c,"candidate_challenge_ok",null,34);
        fb.stage(c,"candidate_selected",null,34);
        fb.stage(c,"failback_commit_started",null,-1);
        fb.committed(c,2,12200);
        assertEquals(1,java.util.Collections.frequency(events,"candidate_challenge_ok"));
        assertEquals("failback_committed",events.get(events.size()-1));
        fb.observe(frame(13000,1,2,"relay"),null);
        assertFalse(events.contains("failback_active"));
        fb.observe(frame(14000,0,2,"relay"),new UsageDiagnostics.Probe(11900,13900,"valid",12,""));
        assertTrue(events.contains("failback_active"));assertFalse(events.contains("failback_tunnel_verified"));
        fb.observe(frame(15000,0,2,"relay"),new UsageDiagnostics.Probe(14100,14300,"valid",12,""));
        assertTrue(events.contains("failback_tunnel_verified"));assertFalse(events.contains("failback_game_verified"));
        fb.game(frame(15100,0,2,"relay"),13999,"coc","f".repeat(16),1,2);
        assertFalse(events.contains("failback_game_verified"));
        fb.game(frame(16000,0,2,"relay"),15000,"coc","f".repeat(16),1,2);
        assertEquals("failback_game_verified",events.get(events.size()-1));
        assertEquals(3,rows.get(rows.size()-1).optInt("candidate_seq"));
        assertEquals(2,rows.get(rows.size()-1).optInt("failback_round_seq"));
        fb.observe(frame(17000,0,3,"direct"),null);
        assertEquals("failback_exit",events.get(events.size()-1));
    }
    @Test public void threeMissesAlertOnceAndCancellationNeverCountsAsFailure(){
        fb.connected(0);
        fb.end(fb.start(1,1,12200,27200,2),"network_changed",14000);
        for(int i=0;i<4;i++){
            long start=13000+60000L*i;
            var r=fb.start(0,1,start,start+15000,1);
            var c=fb.prepare(r,"n","wifi");
            fb.stage(c,"candidate_started",null,-1);
            fb.end(r,"timeout",start+5000);
            fb.stage(c,"candidate_challenge_ok",null,10);
        }
        assertEquals(1,java.util.Collections.frequency(events,"failback_alert"));
        assertEquals(4,java.util.Collections.frequency(events,"candidate_no_result"));
        assertEquals(4,java.util.Collections.frequency(events,"failback_backoff"));
        assertFalse(events.contains("candidate_challenge_ok"));
        assertEquals(3,rows.get(events.indexOf("failback_alert")).optInt("misses"));
    }
    @Test public void noConfiguredRelayDoesNotRaiseFailureAndNativeReasonsNeverLeak(){
        fb.connected(0);
        for(long now:new long[]{100,12000,65000,78000})
            fb.waiting(0,1,now,0,false,false,true,true);
        assertFalse(events.contains("failback_alert"));
        fb.signal("PathDegraded",1,"candidate commit failed",81000);
        fb.signal("LinkAbnormal",1,"original return-path validation not confirmed",82000);
        fb.signal("LinkAbnormal",0,"sensitive",83000);
        assertTrue(events.contains("failback_restore_unconfirmed"));
        assertFalse(rows.toString().contains("sensitive"));
        assertFalse(rows.get(events.indexOf("failback_restore_unconfirmed")).has("candidate_seq"));
    }
    @Test public void missedDeadlineIsNotReportedWhenCandidatesAreCoolingDown(){
        fb.connected(0);
        fb.waiting(0,1,100,12000,true,true,true,true);
        fb.waiting(0,1,12001,27001,true,true,true,true);
        fb.observe(frame(20000,0,1,"direct"),null);
        assertFalse(events.contains("failback_alert"));
        assertEquals("cooldown",rows.get(rows.size()-1).optString("issue"));
        fb.observe(frame(33000,0,1,"direct"),null);
        assertEquals("overdue",rows.get(rows.size()-1).optString("issue"));
    }
    @Test public void failuresInDiagnosticWriterCannotEscape(){
        var broken=new FailbackDiagnostics((code,data)->{throw new IllegalStateException();});
        broken.connected(1);
        broken.waiting(0,1,45,12001,true,true,true,true);
        broken.signal("LinkAbnormal",0,"original return-path validation not confirmed",5800);
        broken.stage(broken.prepare(broken.start(0,1,12200,27200,1),"a","cellular"),"candidate_started",null,-1);
    }

    @Test public void generationBoundaryWithoutWaitingRejectsLateCallbacks(){
        fb.connected(0);
        for(int i=0;i<2;i++){
            var r=fb.start(0,1,1000+i*15000,16000+i*15000,1);
            fb.stage(fb.prepare(r,"n","wifi"),"candidate_started",null,-1);
            fb.end(r,"timeout",5600+i*15000);
        }
        var old=fb.start(0,1,31000,46000,1);
        var stale=fb.prepare(old,"n","wifi");
        var fresh=fb.start(0,2,32000,47000,1);
        fb.committed(stale,3,32001);
        assertFalse(events.contains("failback_committed"));
        fb.stage(fb.prepare(fresh,"n","wifi"),"candidate_started",null,-1);
        fb.end(fresh,"timeout",36600);
        assertEquals(1,rows.get(rows.size()-1).optInt("misses"));
        assertNull(fb.start(0,1,50000,65000,1));
        assertFalse(events.contains("failback_alert"));
    }
    @Test public void failedCommitCannotBeRevivedAndWaitingResets(){
        var r=fb.start(0,1,1,15001,1);
        var c=fb.prepare(r,"n","wifi");
        fb.stage(c,"candidate_challenge_ok",null,50);
        fb.stage(c,"failback_commit_failed","commit",-1);
        fb.committed(c,2,200);
        fb.end(r,"timeout",4501);
        assertFalse(events.contains("failback_committed"));
        assertEquals(1,rows.get(events.indexOf("failback_backoff")).optInt("misses"));
        fb.connected(5000);
        fb.waiting(0,2,6000,8000,true,true,true,true);
        assertNull(fb.start(0,1,9000,24000,1));
        fb.start(0,2,9000,24000,1);
        assertEquals(0,rows.get(rows.size()-1).optInt("misses"));
    }
    @Test public void revokedOnlyIsNotAFailure(){
        var r=fb.start(0,1,1,15001,1);
        fb.stage(fb.prepare(r,"n","wifi"),"candidate_no_result","revoked",-1);
        fb.end(r,"timeout",4600);
        assertFalse(events.contains("failback_backoff"));
    }
}
