package cn.xiaoduola.gameboost;

import android.content.Context;

/** Session-local Android path policy. All times are elapsed-realtime milliseconds. */
final class NetworkRecovery {
    static final int WIFI = 1, CELL = 2, OTHER = 4, BOTH = WIFI | CELL;
    static final long CHECK_MS = 500, STABLE_MS = 2000, RETRY_MS = 15000, MAX_RETRY_MS = 60000, TRIAL_MS = 8000;

    enum Stage {
        NORMAL(0), MANUAL(R.string.network_start_checking), CHECKING(R.string.network_checking), RECOVERING(R.string.network_recovering),
        WAITING(R.string.network_waiting), VERIFY_WIFI(R.string.network_verify_wifi),
        VERIFY_CELL(R.string.network_verify_cell);
        final int text;
        Stage(int text) { this.text = text; }
    }

    record Status(Stage stage, int network) {
        static final Status NORMAL = new Status(Stage.NORMAL, 0);

        boolean abnormal() { return stage != Stage.NORMAL && stage != Stage.MANUAL; }

        String message(Context context) { return stage.text == 0 ? "" : context.getString(stage.text); }

        String mode(Context context) {
            return switch (network) {
                case WIFI -> context.getString(R.string.network_mode_wifi);
                case CELL -> context.getString(R.string.network_mode_cell);
                case BOTH -> context.getString(R.string.network_mode_dual);
                case OTHER -> context.getString(R.string.network_mode_other);
                default -> "";
            };
        }
    }

    private int isolated;
    private long recheckAt, trialUntil, backoff = RETRY_MS;
    private long verifySince = -1, anomalySince = -1, manualUntil;
    private boolean dualWasHealthy;

    int preferred() { return isolated; }
    boolean testingDual() { return trialUntil != 0; }

    void checkNow(long now) { manualUntil = now + 1500; }

    Status update(long now, boolean dualEnabled, int physical, int healthy, int unhealthy, int active) {
        if (!dualEnabled) {
            isolated = 0;
            trialUntil = 0;
            backoff = RETRY_MS;
            dualWasHealthy = false;
        }
        if (physical == 0) {
            isolated = 0;
            trialUntil = 0;
            dualWasHealthy = false;
            anomalySince = now;
            verifySince = -1;
            return new Status(Stage.WAITING, 0);
        }

        boolean activeHealthy = (healthy & active) != 0;
        boolean dualCandidate = dualEnabled && (physical & BOTH) == BOTH;
        int verified = healthy & BOTH;
        int keep = verified == WIFI || verified == CELL ? verified : 0;

        // Re-open the second path periodically, retaining the good one until
        // both have exchanged fresh authenticated traffic for a stable period.
        if (testingDual()) {
            if (!dualCandidate) {
                trialUntil = 0;
                verifySince = -1;
            } else if (verified == BOTH && activeHealthy) {
                if (verifySince < 0) verifySince = now;
                if (now - verifySince >= STABLE_MS) {
                    trialUntil = 0;
                    backoff = RETRY_MS;
                    anomalySince = -1;
                    dualWasHealthy = true;
                    return new Status(Stage.NORMAL, BOTH);
                }
                return new Status(Stage.RECOVERING, active);
            } else {
                verifySince = -1;
                if (now < trialUntil && activeHealthy)
                    return new Status(Stage.RECOVERING, active);
                trialUntil = 0;
                backoff = Math.min(backoff * 2, MAX_RETRY_MS);
                if (keep != 0) isolate(keep, now);
            }
        }

        if (isolated != 0) {
            if ((physical & isolated) == 0 || (healthy & isolated) == 0 && (unhealthy & isolated) != 0) {
                // A failed survivor must never pin the client away from the
                // other network. Let the existing path workers try both again.
                isolated = 0;
                verifySince = -1;
                if (keep != 0 && dualCandidate) isolate(keep, now);
            } else if ((healthy & isolated) != 0 && active == isolated && dualCandidate && now >= recheckAt) {
                isolated = 0;
                trialUntil = now + TRIAL_MS;
                verifySince = -1;
                return new Status(Stage.RECOVERING, active);
            }
        }

        boolean missingDualPath = dualWasHealthy && keep != 0;
        boolean trouble = !activeHealthy || missingDualPath || dualCandidate && keep != 0 && (unhealthy & ~keep & BOTH) != 0;
        if (isolated == 0 && trouble) {
            if (anomalySince < 0) anomalySince = now;
            if (now - anomalySince < CHECK_MS)
                return new Status(Stage.CHECKING, activeHealthy ? active : 0);
            if ((dualCandidate || missingDualPath) && keep != 0) isolate(keep, now);
            else return new Status(Stage.RECOVERING, activeHealthy ? active : 0);
        } else if (!trouble) anomalySince = -1;

        if (isolated != 0) {
            if (active != isolated || !activeHealthy) {
                verifySince = -1;
                return new Status(Stage.RECOVERING, activeHealthy ? active : 0);
            }
            if (verifySince < 0) verifySince = now;
            if (now - verifySince < STABLE_MS)
                return new Status(isolated == WIFI ? Stage.VERIFY_WIFI : Stage.VERIFY_CELL, active);
        }

        int mode = activeHealthy ? (isolated == 0 && verified == BOTH ? BOTH : active) : 0;
        if (dualEnabled && mode == BOTH) dualWasHealthy = true;
        return new Status(now < manualUntil ? Stage.MANUAL : Stage.NORMAL, mode);
    }

    private void isolate(int keep, long now) {
        isolated = keep;
        recheckAt = now + backoff;
        verifySince = -1;
    }
}
