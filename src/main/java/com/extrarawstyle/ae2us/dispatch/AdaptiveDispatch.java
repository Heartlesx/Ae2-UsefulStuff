package com.extrarawstyle.ae2us.dispatch;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

// One instance per CraftingService. Tokens never reference a CPU or its grid.
final class AdaptiveDispatch {
    private final Map<Object, Integer> demand = new LinkedHashMap<>();
    private final Map<Object, Integer> shares = new HashMap<>();
    private int tick = Integer.MIN_VALUE;
    private int limit;
    private int used;
    private int rotation;
    private int recovering;

    static int target(float mspt) {
        if (mspt >= 50) return 4;
        if (mspt >= 45) return 8;
        if (mspt >= 35) return 16;
        if (mspt >= 25) return 32;
        return 64;
    }

    void begin(int now, float mspt) {
        if (now == tick) return;
        int target = target(mspt);
        if (now - tick != 1 || target <= limit) {
            limit = target;
            recovering = 0;
        } else if (++recovering == 5) {
            limit *= 2;
            recovering = 0;
        }

        // Split among last tick's contenders. Rotate the remainder even when CPUs outnumber permits.
        shares.clear();
        int count = demand.size();
        if (now - tick == 1 && count > 1) {
            int index = 0;
            for (Object token : demand.keySet()) {
                int rank = Math.floorMod(index++ - rotation, count);
                shares.put(token, limit / count + (rank < limit % count ? 1 : 0));
            }
            rotation = (rotation + 1) % count;
        }
        demand.clear();
        used = 0;
        tick = now;
    }

    boolean recent(int now) {
        return now - tick >= 0 && now - tick < 20 && !demand.isEmpty();
    }

    int limit() {
        return limit;
    }

    boolean available(Object cpu, int age, boolean small) {
        int local = demand.computeIfAbsent(cpu, ignored -> 0);
        int ramp = small || age >= 20 ? 64 : 4 << (age / 5);
        return used < limit && local < ramp && local < shares.getOrDefault(cpu, limit);
    }

    boolean take(Object cpu, int age, boolean small) {
        if (!available(cpu, age, small)) return false;
        demand.put(cpu, demand.get(cpu) + 1);
        used++;
        return true;
    }
}
