package com.extrarawstyle.ae2us;

import com.extrarawstyle.ae2us.dispatch.BatchLimits;

final class BatchDispatchCheck {
    static void run() {
        com.extrarawstyle.ae2us.dispatch.DispatchSimulation.run();
        com.extrarawstyle.ae2us.dispatch.SchedulerCheck.run();
        // The CPU has already reserved one round before calling the provider.
        long rounds = BatchLimits.inputs(1_000_000, 64, 64 * 299_999L, 0);
        check(rounds == 300_000);
        check(BatchLimits.inputs(rounds, 1000, 99_999_999, 0) == 100_000);
        check(BatchLimits.inputs(rounds, 64, 63, 0) == 1);
        check(BatchLimits.inputs(1_000_000_000, 1, Long.MAX_VALUE, 0) == 1_000_000_000);
        check(BatchLimits.inputs(Long.MAX_VALUE, 1, Long.MAX_VALUE, 0) == Long.MAX_VALUE);
        check(BatchLimits.inputs(rounds, 5, 100, Long.MAX_VALUE - 9) == 1);
        check(BatchLimits.space(rounds, 4, Long.MAX_VALUE - 3) == 0);
        check(BatchLimits.space(rounds, 4, Long.MAX_VALUE - 12) == 3);
        check(BatchLimits.energy(rounds, 4, 11.99) == 2);
        check(BatchLimits.energy(rounds, 0.5, 0.5) == 1);
        check(BatchLimits.energy(rounds, 0, 0) == rounds);
        var budget = new BatchLimits.Budget();
        for (int i = 0; i < 64; i++) check(budget.take(20));
        check(!budget.take(20));
        check(budget.take(21));
    }

    private static void check(boolean condition) {
        if (!condition) throw new AssertionError("Batch dispatch check failed");
    }
}
