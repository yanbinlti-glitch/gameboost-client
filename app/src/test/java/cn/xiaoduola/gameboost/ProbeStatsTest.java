package cn.xiaoduola.gameboost;

import org.junit.Test;
import static org.junit.Assert.*;

public final class ProbeStatsTest {
    @Test public void medianJitterAndLossUseCompletedSamples() {
        ProbeStats stats=new ProbeStats();
        stats.add(1,0,100); stats.add(2,5000,120); stats.add(3,10000,-1); stats.add(4,15000,200);
        ProbeStats.Result value=stats.result(16000);
        assertEquals("120",value.latency); assertEquals("20",value.jitter); assertEquals("25.0",value.loss);
    }
    @Test public void noRepliesAreFullProbeLossWithoutInventedLatency() {
        ProbeStats stats=new ProbeStats(); stats.add(1,0,-1); stats.add(2,5000,-1);
        ProbeStats.Result value=stats.result(6000);
        assertEquals("—",value.latency); assertEquals("—",value.jitter);
        assertEquals("100.0",value.loss); assertEquals("探测无响应",value.state);
    }
    @Test public void expiredSamplesLeaveNoStaleSuccess() {
        ProbeStats stats=new ProbeStats(); stats.add(1,0,5);
        ProbeStats.Result value=stats.result(300000);
        assertEquals("—",value.latency); assertEquals("—",value.loss);
    }
    @Test public void skippedSchedulingIsNotNetworkLossOrJitterPair() {
        ProbeStats stats=new ProbeStats(); stats.add(1,0,10); stats.add(3,10000,100);
        assertEquals("—",stats.result(11000).jitter);
        assertEquals("0.0",stats.result(11000).loss);
    }
    @Test public void oneTimeoutOutOfSixtyRoundsToOnePointSeven() {
        ProbeStats stats=new ProbeStats();
        for (int i=0;i<60;i++) stats.add(i,i*5000,i==10?-1:168);
        assertEquals("1.7",stats.result(299000).loss);
        assertEquals("最近5分钟",stats.result(299000).state);
    }
    @Test public void nodeReplyMustMatchWholeRequestAndCannotReplayV1() {
        byte[] request=new byte[128];new java.security.SecureRandom().nextBytes(request);
        request[0]='G';request[1]='B';request[2]='Q';request[3]='2';
        byte[] reply=request.clone();reply[2]='R';
        assertTrue(ProbeRunner.validNodeReply(request,reply,128));
        reply[70]^=1;assertFalse(ProbeRunner.validNodeReply(request,reply,128));
        assertFalse(ProbeRunner.validNodeReply(request,request,128));
        assertFalse(ProbeRunner.validNodeReply(request,reply,127));
        assertFalse(ProbeRunner.validNodeReply(request,new byte[0],128));
        reply=request.clone();reply[2]='R';reply[3]='1';
        assertFalse(ProbeRunner.validNodeReply(request,reply,128));
    }
}
