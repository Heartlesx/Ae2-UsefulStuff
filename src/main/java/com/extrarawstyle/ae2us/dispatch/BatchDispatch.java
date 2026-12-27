package com.extrarawstyle.ae2us.dispatch;

import appeng.api.config.Actionable;
import appeng.api.config.PowerMultiplier;
import appeng.api.crafting.IPatternDetails;
import appeng.api.networking.crafting.ICraftingProvider;
import appeng.api.networking.energy.IEnergyService;
import appeng.api.stacks.AEFluidKey;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.AEKey;
import appeng.api.stacks.KeyCounter;
import appeng.crafting.execution.CraftingCpuHelper;
import appeng.crafting.inv.ICraftingInventory;
import appeng.crafting.pattern.AEProcessingPattern;
import java.util.function.ToLongFunction;

public final class BatchDispatch {
    public interface Progress {
        long ae2us$remaining();
        void ae2us$consume(long extra);
    }

    private BatchDispatch() {}

    public static boolean push(ICraftingProvider provider, PatternBufferCompat.Slot slot, IPatternDetails pattern,
                               KeyCounter[] inputs, ICraftingInventory inventory, KeyCounter outputs, KeyCounter returns,
                               Progress progress, ToLongFunction<AEKey> waiting, IEnergyService energy,
                               BatchLimits.Budget budget, int tick) {
        long remaining = progress.ae2us$remaining();
        if (remaining <= 1 || pattern.getClass() != AEProcessingPattern.class || !returns.isEmpty()
                || !linear(inputs, outputs)) {
            return single(provider, pattern, inputs);
        }
        if (!budget.adaptive() && !budget.take(tick)) return false;

        long rounds = remaining;
        for (var input : inputs) {
            var entry = input.getFirstEntry();
            var key = entry.getKey();
            long available = inventory.extract(key, Long.MAX_VALUE, Actionable.SIMULATE);
            rounds = BatchLimits.inputs(rounds, entry.getLongValue(), available, slot.ae2us$stored(key));
        }
        for (var output : outputs) {
            rounds = BatchLimits.space(rounds, output.getLongValue(), waiting.applyAsLong(output.getKey()));
        }
        if (rounds == 0) return false;
        double unit = CraftingCpuHelper.calculatePatternPower(inputs);
        if (rounds > 1 && unit > 0) {
            double available = energy.extractAEPower(unit * rounds, Actionable.SIMULATE, PowerMultiplier.CONFIG);
            rounds = BatchLimits.energy(rounds, unit, available);
        }

        return submit(provider, slot, pattern, inputs, inventory, outputs, progress, energy, budget, tick, rounds, unit);
    }

    static boolean submit(ICraftingProvider provider, PatternBufferCompat.Slot slot, IPatternDetails pattern,
                          KeyCounter[] inputs, ICraftingInventory inventory, KeyCounter outputs, Progress progress,
                          IEnergyService energy, BatchLimits.Budget budget, int tick, long rounds, double unit) {
        while (rounds > 1) {
            // AE already holds the first round. Only reserve and roll back the additional rounds here.
            var totals = reserve(inventory, inputs, rounds);
            if (totals == null) return single(provider, pattern, inputs);
            boolean accepted;
            slot.ae2us$batch(totals);
            try {
                accepted = provider.pushPattern(pattern, totals);
            } finally {
                // Exceptions leave acceptance unknown. Do not retry an ambiguous push.
                slot.ae2us$batch(null);
            }
            DispatchStats.record(rounds, accepted);
            if (accepted) {
                progress.ae2us$consume(rounds - 1);
                for (var output : outputs) {
                    outputs.set(output.getKey(), output.getLongValue() * rounds);
                }
                energy.extractAEPower(unit * (rounds - 1), Actionable.MODULATE, PowerMultiplier.CONFIG);
                return true;
            }
            refund(inventory, inputs, rounds, inputs.length);
            if (!budget.retry(tick)) return false;
            rounds /= 2;
        }
        return single(provider, pattern, inputs);
    }

    private static boolean single(ICraftingProvider provider, IPatternDetails pattern, KeyCounter[] inputs) {
        boolean accepted = provider.pushPattern(pattern, inputs);
        DispatchStats.record(1, accepted);
        return accepted;
    }

    private static boolean linear(KeyCounter[] inputs, KeyCounter outputs) {
        if (inputs.length == 0 || outputs.isEmpty()) return false;
        for (var input : inputs) {
            if (input.size() != 1) return false;
            var key = input.getFirstKey();
            if (outputs.get(key) > 0) return false;
            if (key instanceof AEItemKey item) {
                String path = item.getId().getPath();
                if (item.toStack().isDamageableItem() || path.contains("programmed_circuit")
                        || path.contains("integrated_circuit") || path.contains("catalyst")) return false;
            } else if (!(key instanceof AEFluidKey)) {
                return false;
            }
        }
        return true;
    }

    private static KeyCounter[] reserve(ICraftingInventory inventory, KeyCounter[] inputs, long rounds) {
        var totals = new KeyCounter[inputs.length];
        for (int i = 0; i < inputs.length; i++) {
            var entry = inputs[i].getFirstEntry();
            var key = entry.getKey();
            long extra = entry.getLongValue() * (rounds - 1);
            long taken = inventory.extract(key, extra, Actionable.MODULATE);
            if (taken != extra) {
                if (taken > 0) inventory.insert(key, taken, Actionable.MODULATE);
                refund(inventory, inputs, rounds, i);
                return null;
            }
            totals[i] = new KeyCounter();
            totals[i].add(key, entry.getLongValue() * rounds);
        }
        return totals;
    }

    private static void refund(ICraftingInventory inventory, KeyCounter[] inputs, long rounds, int count) {
        for (int i = 0; i < count; i++) {
            var entry = inputs[i].getFirstEntry();
            inventory.insert(entry.getKey(), entry.getLongValue() * (rounds - 1), Actionable.MODULATE);
        }
    }
}
