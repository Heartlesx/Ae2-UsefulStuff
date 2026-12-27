package com.extrarawstyle.ae2us.dispatch;

public final class BatchLimits {
    private BatchLimits() {}

    public static long space(long rounds, long unit, long stored) {
        if (unit <= 0 || stored < 0) return 0;
        return Math.min(rounds, (Long.MAX_VALUE - stored) / unit);
    }

    public static long inputs(long rounds, long unit, long available, long stored) {
        long capacity = space(rounds, unit, stored);
        if (capacity <= 1) return capacity;
        return 1 + Math.min(capacity - 1, available / unit);
    }

    public static long energy(long rounds, double unit, double available) {
        if (unit == 0 || available >= rounds * unit) return rounds;
        long count = Math.min(rounds, (long) (available / unit));
        if (count * unit > available) count--;
        return Math.max(1, count);
    }

    public static final class Budget {
        private int tick;
        private int used;
        private AdaptiveDispatch network;
        private Object cpu;
        private int age;
        private boolean small;
        private DispatchScheduler.Scan scan;
        private int deniedTick = Integer.MIN_VALUE;

        void bind(AdaptiveDispatch network, Object cpu, int age, boolean small) {
            this.network = network;
            this.cpu = cpu;
            this.age = age;
            this.small = small;
        }

        void deadline(DispatchScheduler.Scan scan) {
            this.scan = scan;
        }

        boolean adaptive() {
            return network != null;
        }

        boolean available(int now) {
            if (network.available(cpu, age, small)) return true;
            if (deniedTick != now) {
                deniedTick = now;
                DispatchStats.exhausted();
            }
            return false;
        }

        boolean retry(int now) {
            return (scan == null || !scan.expired(System.nanoTime())) && take(now);
        }

        public boolean take(int now) {
            if (adaptive()) return available(now) && network.take(cpu, age, small);
            if (now != tick) {
                tick = now;
                used = 0;
            }
            if (used >= 64) return false;
            used++;
            return true;
        }
    }
}
