package cn.xiaoduola.gameboost;

import java.util.ArrayList;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import static cn.xiaoduola.gameboost.ConnectionDiagnostics.fields;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35)
public class GameTrafficDiagnosticsTest {
    final List<String> events=new ArrayList<>();
    final List<JSONObject> rows=new ArrayList<>();
    final GameTrafficDiagnostics g=new GameTrafficDiagnostics((name,data)->{
        events.add(name);rows.add(data);return rows.size();
    },"coc",null);
    int path=1,generation=1;
    long tx=0,rx=0,now=0,gaps=0;
    String confidence="owner";
    String ref="c".repeat(16);
    JSONObject flow(){
        return fields("flow_ref",ref,"protocol","tcp","generation",generation,"confidence",confidence,"core",true,
                "game","coc","tx",tx,"rx",rx,"tun_up",tx,"tx_bytes",tx*17,"rx_bytes",rx*13,
                "sample_age_ms",0,"tx_age_ms",0,"rx_age_ms",0,"secret","not for export");
    }
    void frame(JSONObject... flows){
        now+=1000;
        var link=new UsageDiagnostics.Link(0,path,4,path==1?"direct":"relay","n","cellular","failback");
        g.observe(new UsageDiagnostics.Frame(now,true,"cellular",link,0,99,0,0,0,0,false),
                new UsageDiagnostics.Probe(now-900,now-100,"valid",22,"d".repeat(16)),fields("flows",new JSONArray(List.of(flows)),"gap_count",gaps));
    }
    void step(int up,int down){tx+=up;rx+=down;frame(flow());}
    void healthy(){step(0,0);step(1,1);step(1,1);}
    void stall(){for(int i=0;i<8;i++)step(1,0);}
    JSONObject first(String name){assertTrue(events.toString(),events.contains(name));return rows.get(events.indexOf(name));}
    @Test public void tunnelProbesCannotHideAnOwnerConfirmedGameOutageAndSwitchAloneIsNotRecovery(){
        healthy();stall();
        assertTrue(events.indexOf("game_warning")<events.indexOf("game_fault"));
        var fault=first("game_fault");
        assertEquals("no_downlink",fault.optString("issue"));
        assertTrue(fault.optLong("stall_ms")>=6000);
        assertEquals(0,fault.optLong("rx"));assertEquals("valid",fault.optString("probe_result"));
        assertEquals("direct",fault.optString("path"));assertTrue(fault.optJSONArray("frames").length()>4);
        assertTrue(g.status(now).alert());assertFalse(g.status(now).label().contains("稳定"));
        path=2;step(10,10);step(0,1);
        assertFalse(events.contains("game_recovered"));
        step(1,1);var recovered=first("game_recovered");
        assertEquals("relay",recovered.optString("path"));
        assertEquals(1+events.indexOf("game_fault"),recovered.optInt("fault_seq"));
        assertFalse(g.status(now).alert());
        for(int i=0;i<18;i++)step(1,1);
        assertTrue(first("game_window").optJSONArray("frames").length()<=15);
        stall();
        assertEquals(2,java.util.Collections.frequency(events,"game_fault"));
        assertFalse(rows.toString().contains("secret"));
    }
    @Test public void idleMissingOwnerAndBackgroundTrafficAreNeverConfirmationOrAStall(){
        healthy();
        for(int i=0;i<75;i++)step(0,0);
        assertFalse(events.contains("game_fault"));
        assertEquals("idle",g.status(now).state());
        confidence="port";stall();
        assertFalse(events.contains("game_fault"));assertNotEquals("duplex",g.status(now).state());
        confidence="owner";
        for(int i=0;i<14;i++){
            tx++;rx++;
            frame(fields("core",false,"game","coc","confidence","owner",
                "flow_ref","e".repeat(16),"protocol","udp","tx",tx,"rx",rx,"generation",6));
        }
        assertNotEquals("duplex",g.status(now).state());assertFalse(events.contains("game_fault"));
        assertNotEquals("duplex",g.status(now+5000).state());
    }
    @Test public void missingSamplesDoNotBridgeStallOrRecoveryIntervals(){
        healthy();
        for(int i=0;i<12;i++){if(i%4==0)gaps++;step(1,0);}
        assertFalse(events.contains("game_fault"));assertTrue(events.contains("game_gap"));
        step(1,1);step(1,1);stall();
        now+=5500;step(1,1);
        assertFalse(events.contains("game_recovered"));
        assertTrue(g.report(now));assertFalse(g.report(now+150));
        assertTrue(first("game_report").optBoolean("gap"));
        g.close(now);
        assertFalse(g.report(now+30000));
        step(1,1);assertFalse(events.contains("game_recovered"));
    }
    @Test public void resetRequiresNewConnectionAndAnotherGameCannotRecoverIt()throws Exception{
        healthy();frame(flow().put("reset_in",1));
        assertEquals("reset_in",first("game_fault").optString("issue"));
        tx++;rx++;frame(flow().put("reset_in",1));
        assertFalse(events.contains("game_recovered"));
        ref="b".repeat(16);tx=rx=0;frame(flow().put("game","cr"));
        tx++;rx++;frame(flow().put("game","cr"));
        assertFalse(events.contains("game_reconnected"));
        ref="d".repeat(16);generation=5;step(0,0);step(1,1);
        assertEquals(ref,first("game_reconnected").optString("flow_ref"));
    }
    @Test public void explicitTunFailureAndLocalFilteringHaveDifferentReasons()throws Exception{
        healthy();frame(flow().put("tun_failures",1));
        assertEquals("tun_write",first("game_fault").optString("issue"));
        tx++;rx++;frame(flow().put("tun_failures",1));
        frame(flow().put("tun_failures",1).put("up_drops",1));
        assertEquals("filter",rows.get(events.lastIndexOf("game_fault")).optString("issue"));
    }

    @Test public void newerParallelGameConnectionCannotCloseStalledOpenFlow()throws Exception{
        healthy();stall();
        var old=flow();
        ref="d".repeat(16);generation=4;tx=rx=0;
        frame(flow(),old);
        tx++;rx++;frame(flow(),old);
        tx++;rx++;frame(old,flow());
        assertFalse(events.contains("game_reconnected"));
        assertTrue(g.status(now).alert());
    }
    @Test public void olderGenerationAndLaterRetryCannotRecoverReset()throws Exception{
        generation=4;healthy();frame(flow().put("reset_in",1));
        ref="d".repeat(16);generation=2;step(0,0);step(1,1);
        assertFalse(events.contains("game_reconnected"));
        ref="b".repeat(16);generation=5;step(0,0);step(1,1);
        assertEquals("reconnected",g.status(now).state());
    }
    @Test public void unavailableOwnershipKeepsOnlyAPortHintAndCannotConfirmHealth()throws Exception{
        confidence="port";
        for(int i=0;i<32;i++){tx++;rx++;frame(flow().put("game","").put("local_ip","private"));}
        var summary=rows.get(events.lastIndexOf("game_snapshot"));
        assertEquals("port",summary.optString("confidence"));
        assertFalse(summary.has("flow_ref"));
        assertFalse(summary.has("tx"));assertFalse(rows.toString().contains("private"));
        assertFalse(events.contains("game_fault"));assertFalse(g.status(now).alert());
        assertTrue(g.status(now).label().contains("未确认"));
    }
    @Test public void cumulativeCounterAfterAnOwnershipGapDoesNotInventRecovery()throws Exception{
        healthy();stall();frame();
        step(55,55);
        assertFalse(events.contains("game_recovered"));assertTrue(g.status(now).alert());
        step(1,1);assertTrue(events.contains("game_recovered"));
    }
}
