package com.extrarawstyle.ae2us;

import com.extrarawstyle.ae2us.client.PatternSeparation;
import java.util.Collections;
import java.util.List;

final class PatternSeparationCheck {
    private record Stack(String key, int amount) {}

    static void run() {
        for (int amount : new int[] {32, 64, 320}) {
            var wire = new Stack("wire", amount);
            check(plan(Collections.nCopies(5, List.of(wire))).equals(Collections.nCopies(5, wire)));
            check(plan(List.of(List.of(wire))).equals(List.of(wire)));
        }
        var first = new Stack("wire", 16);
        var second = new Stack("wire", 32);
        var third = new Stack("wire", 48);
        var tagged = new Stack("wire:tag", 16);
        var fluid = new Stack("water", 1000);
        var mixed = plan(List.of(List.of(first), List.of(fluid), List.of(), List.of(tagged, second),
                List.of(tagged), List.of(fluid), List.of(third)));
        check(mixed.equals(List.of(first, new Stack("water", 2000), second, tagged, third)));
        // The caller must see the full size to reject an over-capacity import before editing slots.
        check(plan(Collections.nCopies(100, List.of(first))).size() == 100);
        System.out.println("Processing input separation checks passed");
    }

    private static List<Stack> plan(List<List<Stack>> inputs) {
        return PatternSeparation.plan(inputs, choices -> choices.get(choices.size() - 1),
                stack -> !stack.key.equals("water"), (result, fluid) -> {
                    check(fluid.key.equals("water"));
                    int index = result.indexOf(fluid);
                    if (index < 0) result.add(fluid);
                    else result.set(index, new Stack(fluid.key, result.get(index).amount + fluid.amount));
                });
    }

    private static void check(boolean condition) {
        if (!condition) throw new AssertionError("Processing input separation failed");
    }
}
