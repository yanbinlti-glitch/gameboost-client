package cn.xiaoduola.gameboost;

/** Monotonic-clock state for the offline connection demonstration. */
final class DemoConnection {
    enum State { IDLE, CONNECTING, CONNECTED, STOPPING }

    static final long CONNECT_DELAY_MS = 2500L;
    private State state = State.IDLE;
    private long readyAtMillis;

    State getState() { return state; }
    boolean isConnecting() { return state == State.CONNECTING; }
    boolean isConnected() { return state == State.CONNECTED; }

    boolean start(long nowMillis) {
        if (state != State.IDLE) return false;
        state = State.CONNECTING;
        readyAtMillis = nowMillis + CONNECT_DELAY_MS;
        return true;
    }

    boolean completeIfReady(long nowMillis) {
        if (!isConnecting() || nowMillis < readyAtMillis) return false;
        state = State.CONNECTED;
        readyAtMillis = 0;
        return true;
    }

    long remainingMillis(long nowMillis) {
        return isConnecting() ? Math.max(0, readyAtMillis - nowMillis) : 0;
    }

    void reset() {
        state = State.IDLE;
        readyAtMillis = 0;
    }

    void restore(String savedState, long remainingMillis, long nowMillis) {
        try { state = State.valueOf(savedState); }
        catch (IllegalArgumentException | NullPointerException exception) { state = State.IDLE; }
        readyAtMillis = isConnecting()
                ? nowMillis + Math.max(0, Math.min(CONNECT_DELAY_MS, remainingMillis)) : 0;
        completeIfReady(nowMillis);
    }
}
