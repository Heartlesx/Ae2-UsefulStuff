package com.extrarawstyle.ae2us.crafting;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.ToLongFunction;

public final class CraftingRoundSort<T> {
    public enum Mode {
        DEFAULT, DESCENDING, ASCENDING;

        public Mode next() {
            return switch (this) {
                case DEFAULT -> DESCENDING;
                case DESCENDING -> ASCENDING;
                case ASCENDING -> DEFAULT;
            };
        }
    }

    private Mode mode = Mode.DEFAULT;
    private List<T> source;
    private List<T> sorted;

    public Mode mode() {
        return mode;
    }

    public void cycle() {
        mode = mode.next();
        source = null;
        sorted = null;
    }

    public List<T> view(List<T> entries, ToLongFunction<T> rounds, ToLongFunction<T> missing) {
        if (mode == Mode.DEFAULT) {
            return entries;
        }
        if (source != entries) {
            sorted = new ArrayList<>(entries);
            Comparator<T> byCount = Comparator.comparingLong(rounds);
            if (mode == Mode.DESCENDING) {
                byCount = byCount.reversed();
            }
            Comparator<T> missingFirst = Comparator.comparing(entry -> missing.applyAsLong(entry) <= 0);
            Comparator<T> hiddenLast = Comparator.comparing(entry -> rounds.applyAsLong(entry) == 0);
            sorted.sort(missingFirst.thenComparing(hiddenLast).thenComparing(byCount));
            source = entries;
        }
        return sorted;
    }
}