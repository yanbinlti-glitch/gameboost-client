package cn.xiaoduola.gameboost;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Locale;

/** Five-minute window of completed probes; RTT is monotonic and measured locally. */
final class ProbeStats {
    static final long INTERVAL_MS = 5000, WINDOW_MS = 300000;
    static final class Sample {
        final long sequence, sent; final double rtt;
        Sample(long sequence, long sent, double rtt) { this.sequence=sequence; this.sent=sent; this.rtt=rtt; }
    }
    static final class Result {
        final String latency, jitter, loss, state;
        Result(String latency, String jitter, String loss, String state) {
            this.latency=latency; this.jitter=jitter; this.loss=loss; this.state=state;
        }
    }
    private final ArrayDeque<Sample> samples = new ArrayDeque<>();
    void add(long sequence, long sent, double rtt) { samples.add(new Sample(sequence,sent,rtt)); trim(sent); }
    private void trim(long now) { while (!samples.isEmpty() && now-samples.peek().sent >= WINDOW_MS) samples.remove(); }
    Result result(long now) {
        trim(now);
        if (samples.isEmpty()) return new Result("—","—","—","采样中");
        ArrayList<Double> values = new ArrayList<>();
        double variation=0; int pairs=0, lost=0; Sample previous=null;
        for (Sample sample:samples) {
            if (sample.rtt < 0) lost++; else {
                values.add(sample.rtt);
                if (previous != null && previous.rtt >= 0 && sample.sequence == previous.sequence+1) {
                    variation += Math.abs(sample.rtt-previous.rtt); pairs++;
                }
            }
            previous=sample;
        }
        Collections.sort(values);
        int n=values.size();
        double median=n==0 ? 0 : (values.get((n-1)/2)+values.get(n/2))/2;
        return new Result(n==0?"—":integer(median),pairs==0?"—":integer(variation/pairs),
                String.format(Locale.ROOT,"%.1f",100.0*lost/samples.size()),
                n==0?"探测无响应":samples.size()<10?"采样中":"最近5分钟");
    }
    private String integer(double value) { return String.format(Locale.ROOT,"%.0f",value); }
}
