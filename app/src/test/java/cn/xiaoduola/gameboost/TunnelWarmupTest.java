package cn.xiaoduola.gameboost;

import org.junit.Test;
import static org.junit.Assert.*;

public final class TunnelWarmupTest {
    @Test public void diagnosticProbeTagMatchesTheNodeAcrossRequestAndReply() {
        byte[] request=new byte[128];
        System.arraycopy(new byte[]{'G','B','Q','2'},0,request,0,4);
        byte[] reply=request.clone();
        reply[2]='R';
        assertEquals("7b8ec8dd836b564f",ConnectionDiagnostics.probeTag(request));
        assertEquals(ConnectionDiagnostics.probeTag(request),ConnectionDiagnostics.probeTag(reply));
        reply[12]=1;
        assertNotEquals(ConnectionDiagnostics.probeTag(request),ConnectionDiagnostics.probeTag(reply));
    }
    private TunnelWarmup stable(long start) {
        TunnelWarmup gate=new TunnelWarmup(start);
        gate.sample(start+100,100); gate.sample(start+1300,110); gate.sample(start+2500,105);
        return gate;
    }
    @Test public void threeRealRepliesAndExitAllowEarlyRelease() {
        TunnelWarmup gate=new TunnelWarmup(100);
        gate.sample(200,100); gate.sample(800,110);
        assertEquals(TunnelWarmup.Result.WAIT,gate.check(800,true,true));
        gate.sample(1400,105);
        assertEquals(TunnelWarmup.Result.READY,gate.check(1400,true,true));
    }
    @Test public void slowExitWaitsUntilExactlyFourSecondsWithFreshStableProbes() {
        TunnelWarmup gate=stable(100);
        for (long at=2000;at<=4000;at+=500) gate.sample(at,100);
        assertEquals(TunnelWarmup.Result.WAIT,gate.check(4099,true,false));
        assertEquals(TunnelWarmup.Result.READY,gate.check(4100,true,false));
    }
    @Test public void timeoutNeverReleasesAnUnhealthyOrStaleTunnel() {
        assertEquals(TunnelWarmup.Result.WAIT,stable(100).check(6101,true,false));
        assertEquals(TunnelWarmup.Result.FAILED,stable(100).check(10100,true,false));
        TunnelWarmup gate=stable(100);
        gate.sample(3500,80); gate.sample(4000,-1);
        assertEquals(TunnelWarmup.Result.WAIT,gate.check(4100,true,true));
        assertEquals(TunnelWarmup.Result.FAILED,gate.check(10100,true,true));
        assertEquals(TunnelWarmup.Result.FAILED,stable(100).check(10100,false,true));
    }
    @Test public void lossOrNetworkChangeRequiresThreeNewConsecutiveReplies() {
        TunnelWarmup gate=stable(100);
        gate.sample(1500,-1); gate.sample(1600,100); gate.sample(2200,100);
        assertEquals(TunnelWarmup.Result.WAIT,gate.check(2200,true,true));
        gate.sample(2800,100);
        assertEquals(TunnelWarmup.Result.READY,gate.check(2800,true,true));
        gate.unstable();
        assertEquals(TunnelWarmup.Result.WAIT,gate.check(2801,true,true));
    }
    @Test public void cancelledGateCannotBeRevivedByLateReplies() {
        TunnelWarmup gate=stable(100); gate.cancel();
        gate.sample(1500,10); gate.sample(1600,10); gate.sample(1700,10);
        assertEquals(TunnelWarmup.Result.FAILED,gate.check(1700,true,true));
    }
    @Test public void slowVpnOrTransientLossCanRecoverAfterFourSecondsBeforeHardDeadline() {
        TunnelWarmup gate=new TunnelWarmup(100);
        gate.sample(500,100); gate.sample(1700,-1);
        assertEquals(TunnelWarmup.Result.WAIT,gate.check(4100,true,true));
        gate.sample(6000,130); gate.sample(7200,140); gate.sample(8400,135);
        assertEquals(TunnelWarmup.Result.READY,gate.check(8400,true,true));
    }
    @Test public void noEvidenceFailsAtExactlyTheTenSecondLimit() {
        TunnelWarmup gate=new TunnelWarmup(100);
        assertEquals(TunnelWarmup.Result.WAIT,gate.check(10099,true,false));
        assertEquals(TunnelWarmup.Result.FAILED,gate.check(10100,true,false));
    }
    @Test public void exitMustBeAnActualIpv4Address() {
        assertTrue(ProbeRunner.isIpv4("203.0.113.24"));
        for (String value:new String[]{"检测中","未检测","256.1.1.1","1.2.3.4.evil","::1",""})
            assertFalse(value,ProbeRunner.isIpv4(value));
    }
    @Test public void deadlineIsExclusiveEvenForLatePollingAndLateSamples() {
        for (long at:new long[]{9999,10000,10001}) {
            TunnelWarmup gate=new TunnelWarmup(0);
            gate.sample(7600,10); gate.sample(8800,10); gate.sample(at,10);
            assertEquals(at<10000?3:2,gate.consecutiveSamples());
            assertEquals(at<10000?TunnelWarmup.Result.READY:TunnelWarmup.Result.FAILED,gate.check(at,true,true));
            assertEquals(TunnelWarmup.Result.FAILED,gate.check(10050,true,true));
        }
    }
    @Test public void oneValidOutOfFiveIsInsufficient() {
        TunnelWarmup gate=new TunnelWarmup(0);
        gate.sample(500,10);
        for (int i=1;i<=4;i++) gate.sample(500+i*2200,-1);
        assertEquals(0,gate.consecutiveSamples());
        assertEquals(TunnelWarmup.Result.FAILED,gate.check(10000,true,false));
    }
}
