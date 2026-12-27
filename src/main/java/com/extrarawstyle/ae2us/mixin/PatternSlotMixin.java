package com.extrarawstyle.ae2us.mixin;

import appeng.api.crafting.IPatternDetails;
import appeng.api.stacks.AEFluidKey;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.AEKey;
import appeng.api.stacks.KeyCounter;
import com.extrarawstyle.ae2us.dispatch.PatternBufferCompat;
import it.unimi.dsi.fastutil.objects.Object2LongOpenCustomHashMap;
import it.unimi.dsi.fastutil.objects.Object2LongOpenHashMap;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.fluids.FluidStack;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Pseudo
@Mixin(targets = {
    "com.gregtechceu.gtceu.integration.ae2.machine.MEPatternBufferPartMachine$InternalSlot",
    "net.neganote.gtutilities.integration.ae2.machine.ExpandedPatternBufferPartMachine$InternalSlot"
}, remap = false)
abstract class PatternSlotMixin implements PatternBufferCompat.Slot {
    @Shadow(remap = false) @Final private Object2LongOpenCustomHashMap<ItemStack> itemInventory;
    @Shadow(remap = false) @Final private Object2LongOpenHashMap<FluidStack> fluidInventory;
    @Unique private KeyCounter[] ae2us$active;

    public long ae2us$stored(AEKey key) {
        if (key instanceof AEItemKey item) return itemInventory.getLong(item.toStack());
        if (key instanceof AEFluidKey fluid) return fluidInventory.getLong(fluid.toStack(1));
        return -1;
    }

    public void ae2us$batch(KeyCounter[] inputs) {
        ae2us$active = inputs;
    }

    @Redirect(method = "pushPattern", at = @At(value = "INVOKE",
            target = "Lappeng/api/crafting/IPatternDetails;pushInputsToExternalInventory([Lappeng/api/stacks/KeyCounter;Lappeng/api/crafting/IPatternDetails$PatternInputSink;)V"))
    private void ae2us$deliver(IPatternDetails pattern, KeyCounter[] inputs, IPatternDetails.PatternInputSink sink) {
        if (inputs != ae2us$active) {
            pattern.pushInputsToExternalInventory(inputs, sink);
            return;
        }
        // Sparse processing patterns would otherwise replay only one round of their encoded slots.
        for (var counter : inputs) {
            for (var entry : counter) sink.pushInput(entry.getKey(), entry.getLongValue());
        }
    }
}
