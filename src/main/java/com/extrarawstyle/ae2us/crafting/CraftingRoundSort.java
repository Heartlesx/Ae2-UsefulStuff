package com.extrarawstyle.ae2us.crafting;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Function;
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
    private Mode stockMode = Mode.DEFAULT;
    private List<T> source;
    private List<T> sorted;

    public Mode mode() {
        return mode;
    }

    public void cycle() {
        mode = mode.next();
        stockMode = Mode.DEFAULT;
        source = null;
        sorted = null;
    }

    public Mode stockMode() {
        return stockMode;
    }

    public void cycleStock() {
        stockMode = stockMode.next();
        mode = Mode.DEFAULT;
        source = null;
        sorted = null;
    }

    public List<T> view(List<T> entries, ToLongFunction<T> rounds, ToLongFunction<T> missing,
                        Function<T, StockConsumption> stock) {
        if (mode == Mode.DEFAULT && stockMode == Mode.DEFAULT) return entries;
        if (source != entries) {
            Comparator<T> order;
            if (stockMode != Mode.DEFAULT) {
                Comparator<StockConsumption> ratio = stockMode == Mode.DESCENDING
                        ? Comparator.reverseOrder() : Comparator.naturalOrder();
                order = Comparator.comparing(stock, Comparator.nullsLast(ratio));
            } else {
                Comparator<T> byCount = Comparator.comparingLong(rounds);
                if (mode == Mode.DESCENDING) byCount = byCount.reversed();
                Comparator<T> hiddenLast = Comparator.comparing(entry -> rounds.applyAsLong(entry) == 0);
                order = hiddenLast.thenComparing(byCount);
            }
            Comparator<T> byValue = order;
            sorted = new ArrayList<>(entries);
            sorted.sort((left, right) -> {
                boolean leftMissing = missing.applyAsLong(left) > 0;
                boolean rightMissing = missing.applyAsLong(right) > 0;
                if (leftMissing || rightMissing) return Boolean.compare(rightMissing, leftMissing);
                return byValue.compare(left, right);
            });
            source = entries;
        }
        return sorted;
    }
}
