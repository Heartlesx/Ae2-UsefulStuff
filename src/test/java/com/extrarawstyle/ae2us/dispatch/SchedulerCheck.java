package com.extrarawstyle.ae2us.dispatch;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

public final class SchedulerCheck {
    private static void check(boolean ok, String label) {
        if (!ok) throw new AssertionError(label);
    }

    public static void run() {
        var network = new AdaptiveDispatch();
        var cpu = new Object();
        for (int tick = 0; tick <= 20; tick++) {
            network.begin(tick, 20);
            int limit = 4 << (tick / 5);
            for (int i = 0; i < limit; i++) {
                check(network.take(cpu, tick, false), "ramp");
            }
            check(!network.take(cpu, tick, false), "ramp cap");
        }
        network.begin(21, 50);
        check(network.limit() == 4, "immediate reduction");
        for (int tick = 22; tick <= 26; tick++) network.begin(tick, 19);
        check(network.limit() == 8, "gradual recovery");
        check(AdaptiveDispatch.target(25) == 32 && AdaptiveDispatch.target(35) == 16
                && AdaptiveDispatch.target(45) == 8, "thresholds");
        var other = new AdaptiveDispatch();
        other.begin(21, 20);
        for (int i = 0; i < 64; i++) check(other.take(cpu, 0, true), "small / separate network");

        int[] totals = new int[10];
        Object[] peers = new Object[10];
        for (int i = 0; i < peers.length; i++) peers[i] = new Object();
        for (int tick = 27; tick < 38; tick++) {
            network.begin(tick, 70);
            int count = 0;
            for (int i = 0; i < peers.length; i++) {
                while (network.take(peers[i], 30, false)) {
                    count++;
                    if (tick > 27) totals[i]++;
                }
            }
            check(count == 4, "network cap");
        }
        for (int total : totals) check(total == 4, "fair rotation");

        var cursor = new DispatchScheduler.Cursor<Integer>();
        Set<Integer> tasks = new LinkedHashSet<>(List.of(1, 2, 3));
        var pass = cursor.resume(tasks);
        check(pass.next() == 1, "start");
        pass = cursor.resume(tasks);
        check(pass.next() == 2, "resume");
        pass.remove();
        check(!tasks.contains(2) && pass.next() == 3, "remove");
        check(cursor.resume(tasks).next() == 1, "wrap");
        check(cursor.resume(Set.of(9)).next() == 9, "replacement job");
        var scan = new DispatchScheduler.Scan();
        scan.begin(1, 0);
        for (int i = 0; i < 64; i++) check(scan.visit(100), "scan");
        scan.begin(1, 200);
        check(!scan.visit(300), "no same-tick reset");
        scan.begin(2, 0);
        check(scan.visit(0) && !scan.visit(2_000_000), "deadline");
        scan.begin(3, 0);
        check(scan.visit(0) && scan.allowProvider(3_000_000) && !scan.allowProvider(3_000_001), "slow first lookup");
        scan.begin(4, 0);
        for (int i = 0; i < 128; i++) {
            check(scan.visit(1), "ordinary throughput");
            scan.success();
        }
    }
}
