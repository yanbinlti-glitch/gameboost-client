package cn.xiaoduola.gameboost;

import org.junit.Test;

import static cn.xiaoduola.gameboost.NetworkRecovery.*;
import static org.junit.Assert.*;

public final class NetworkRecoveryTest {
    @Test public void dualFailureKeepsTheVerifiedWifiAndRestoresBothAfterStableReplies() {
        NetworkRecovery recovery = new NetworkRecovery();
        assertEquals(new Status(Stage.NORMAL, BOTH), recovery.update(1000, true, BOTH, BOTH, 0, CELL));
        assertEquals(new Status(Stage.CHECKING, 0), recovery.update(2000, true, BOTH, WIFI, CELL, CELL));
        assertEquals(new Status(Stage.RECOVERING, 0), recovery.update(2500, true, BOTH, WIFI, CELL, CELL));
        assertEquals(WIFI, recovery.preferred());
        assertEquals(new Status(Stage.VERIFY_WIFI, WIFI), recovery.update(2700, true, BOTH, WIFI, CELL, WIFI));
        assertEquals(new Status(Stage.NORMAL, WIFI), recovery.update(4700, true, BOTH, WIFI, CELL, WIFI));
        assertEquals(new Status(Stage.RECOVERING, WIFI), recovery.update(17500, true, BOTH, WIFI, CELL, WIFI));
        assertEquals(0,recovery.preferred());
        assertTrue(recovery.testingDual());
        assertEquals(new Status(Stage.RECOVERING, CELL), recovery.update(18000, true, BOTH, BOTH, 0, CELL));
        assertEquals(new Status(Stage.NORMAL, BOTH), recovery.update(20000, true, BOTH, BOTH, 0, CELL));
        assertFalse(recovery.testingDual());
    }

    @Test public void failedDualTrialBacksOffAndLossOfTheSurvivorAllowsTheOtherNetwork() {
        NetworkRecovery recovery = new NetworkRecovery();
        recovery.update(1000,true,BOTH,CELL,WIFI,CELL);
        recovery.update(1500,true,BOTH,CELL,WIFI,CELL);
        assertEquals(CELL,recovery.preferred());
        recovery.update(16500,true,BOTH,CELL,WIFI,CELL);
        assertTrue(recovery.testingDual());
        recovery.update(24500,true,BOTH,CELL,WIFI,CELL);
        assertEquals(CELL,recovery.preferred());
        assertFalse(recovery.testingDual());
        recovery.update(25000,true,BOTH,WIFI,CELL,CELL);
        assertEquals(WIFI,recovery.preferred());
        assertEquals(0,recovery.update(25100,true,0,0,0,WIFI).network());
        assertEquals(0,recovery.preferred());
        assertEquals(Stage.WAITING,recovery.update(25200,true,0,0,0,0).stage());
    }

    @Test public void physicalLossOfEitherLaneIsReportedEvenIfTheActiveLaneStillWorks() {
        NetworkRecovery recovery = new NetworkRecovery();
        assertEquals(new Status(Stage.NORMAL,BOTH),recovery.update(1000,true,BOTH,BOTH,0,WIFI));
        assertEquals(new Status(Stage.CHECKING,WIFI),recovery.update(2000,true,WIFI,WIFI,0,WIFI));
        assertEquals(new Status(Stage.VERIFY_WIFI,WIFI),recovery.update(2500,true,WIFI,WIFI,0,WIFI));
        assertEquals(new Status(Stage.NORMAL,WIFI),recovery.update(4500,true,WIFI,WIFI,0,WIFI));
        assertEquals(WIFI,recovery.preferred());
    }

    @Test public void manualCheckDoesNotChangeTheConfirmedModeOrOverrideSingleModePreference() {
        NetworkRecovery recovery = new NetworkRecovery();
        recovery.checkNow(1000);
        var checking = recovery.update(1000,false,BOTH,WIFI,0,WIFI);
        assertEquals(Stage.MANUAL,checking.stage());
        assertEquals(WIFI,checking.network());
        assertFalse(checking.abnormal());
        assertEquals(new Status(Stage.NORMAL,WIFI),recovery.update(2500,false,BOTH,WIFI,CELL,WIFI));
        assertEquals(0,recovery.preferred());
    }
}
