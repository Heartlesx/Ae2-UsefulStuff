package com.extrarawstyle.ae2us.client;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.function.Predicate;

public final class PatternSeparation {
    private PatternSeparation() {}

    public static <T> List<T> plan(List<List<T>> inputs, Function<List<T>, T> select,
            Predicate<T> isItem, BiConsumer<List<T>, T> merge) {
        var result = new ArrayList<T>();
        for (var choices : inputs) {
            if (choices.isEmpty()) continue;
            T stack = select.apply(choices);
            if (isItem.test(stack)) result.add(stack);
            else merge.accept(result, stack);
        }
        return result;
    }
}
