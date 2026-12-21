package com.extrarawstyle.ae2us.crafting;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

public final class CraftingRoundCounter<K> {
    private final Map<K, Long> totals = new HashMap<>();
    private final Set<K> seen = new HashSet<>();

    public void beginPattern() {
        seen.clear();
    }

    public void addOutput(K key, long executions) {
        if (seen.add(key)) {
            totals.merge(key, executions, Math::addExact);
        }
    }

    public long rounds(K key, long missing) {
        return missing > 0 ? 0 : totals.getOrDefault(key, 0L);
    }
}