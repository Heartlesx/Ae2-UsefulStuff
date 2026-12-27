package com.extrarawstyle.ae2us.mixin;

import com.extrarawstyle.ae2us.dispatch.BatchDispatch;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;

@Pseudo
@Mixin(targets = {
    "appeng.crafting.execution.ExecutingCraftingJob$TaskProgress",
    "net.pedroksl.advanced_ae.common.logic.ExecutingCraftingJob$TaskProgress"
}, remap = false)
abstract class TaskProgressMixin implements BatchDispatch.Progress {
    @Shadow(remap = false) long value;

    public long ae2us$remaining() {
        return value;
    }

    public void ae2us$consume(long extra) {
        value -= extra;
    }
}
