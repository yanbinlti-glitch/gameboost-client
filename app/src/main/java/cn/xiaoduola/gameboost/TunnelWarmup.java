package cn.xiaoduola.gameboost;

/** First-connect gate. Deadlines and sample ages use elapsedRealtime. */
final class TunnelWarmup {
    // The deployed node allows one echo per source IP per second. Leave a
    // margin after each completed RTT instead of flooding that rate limiter.
    static final long LIMIT_MS=4000, HARD_LIMIT_MS=10000, INTERVAL_MS=1050, FRESH_MS=3500;
    enum Result { WAIT, READY, FAILED }
    final long startedAt;
    private int consecutive;
    private long lastSuccess;
    private boolean cancelled;
    TunnelWarmup(long now) { startedAt=now; }
    // Exclusive deadline for both sample admission and the final readiness decision.
    boolean expired(long now) { return now-startedAt>=HARD_LIMIT_MS; }
    void sample(long now,double rtt) {
        if (cancelled || expired(now)) return;
        if (rtt<0) consecutive=0;
        else {
            if (consecutive>0 && now-lastSuccess>FRESH_MS) consecutive=0;
            consecutive++; lastSuccess=now;
        }
    }
    void unstable() { consecutive=0; }
    void cancel() { cancelled=true; consecutive=0; }
    // Read-only observation of the actual gate. Do not maintain a second success streak.
    int consecutiveSamples() { return consecutive; }
    boolean sampleFresh(long now) { return consecutive>0 && now-lastSuccess<=FRESH_MS; }
    Result check(long now,boolean healthy,boolean exitReady) {
        if (cancelled || expired(now)) return Result.FAILED;
        if (!healthy) unstable();
        boolean stable=healthy && consecutive>=3 && now-lastSuccess<=FRESH_MS;
        if (stable && (exitReady || now-startedAt>=LIMIT_MS)) return Result.READY;
        return Result.WAIT;
    }
}
