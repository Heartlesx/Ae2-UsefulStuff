package com.extrarawstyle.ae2us.mixin;

import appeng.api.crafting.IPatternDetails;
import com.extrarawstyle.ae2us.dispatch.PatternBufferCompat;
import com.google.common.collect.BiMap;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;

@Pseudo
@Mixin(targets = {
    "com.gregtechceu.gtceu.integration.ae2.machine.MEPatternBufferPartMachine",
    "net.neganote.gtutilities.integration.ae2.machine.ExpandedPatternBufferPartMachine"
}, remap = false)
abstract class PatternBufferMixin implements PatternBufferCompat {
    @Shadow(remap = false) @Final private BiMap<IPatternDetails, ?> detailsSlotMap;

    public Slot ae2us$slot(IPatternDetails pattern) {
        return detailsSlotMap.get(pattern) instanceof Slot slot ? slot : null;
    }
}
