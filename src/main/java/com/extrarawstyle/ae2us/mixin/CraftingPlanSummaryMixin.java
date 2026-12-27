package com.extrarawstyle.ae2us.mixin;

import appeng.api.networking.IGrid;
import appeng.api.networking.crafting.ICraftingPlan;
import appeng.api.networking.security.IActionSource;
import appeng.api.stacks.AEKey;
import appeng.menu.me.crafting.CraftingPlanSummary;
import com.extrarawstyle.ae2us.crafting.CraftingRoundCounter;
import com.extrarawstyle.ae2us.crafting.RoundEntry;
import com.extrarawstyle.ae2us.crafting.StockConsumption;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

// AE2CT 1.1.1 uses a cancellable TAIL injector on fromJob at the default priority.
@Mixin(value = CraftingPlanSummary.class, priority = 900, remap = false)
abstract class CraftingPlanSummaryMixin {
    @Inject(method = "fromJob", at = @At("RETURN"))
    private static void ae2us$count(IGrid grid, IActionSource source, ICraftingPlan plan,
                                    CallbackInfoReturnable<CraftingPlanSummary> result) {
        var counter = new CraftingRoundCounter<AEKey>();
        for (var pattern : plan.patternTimes().entrySet()) {
            counter.beginPattern();
            for (var output : pattern.getKey().getOutputs()) {
                counter.addOutput(output.what(), pattern.getValue());
            }
        }
        var inventory = grid.getStorageService().getCachedInventory();
        var used = plan.usedItems();
        for (var entry : result.getReturnValue().getEntries()) {
            var row = (RoundEntry) entry;
            var key = entry.getWhat();
            row.ae2us$setStock(StockConsumption.from(used.get(key), entry.getStoredAmount(), inventory.get(key)));
            row.ae2us$setRounds(counter.rounds(entry.getWhat(), entry.getMissingAmount()));
        }
    }
}