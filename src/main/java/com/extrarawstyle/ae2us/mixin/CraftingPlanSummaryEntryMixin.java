package com.extrarawstyle.ae2us.mixin;

import appeng.menu.me.crafting.CraftingPlanSummaryEntry;
import com.extrarawstyle.ae2us.crafting.RoundEntry;
import net.minecraft.network.FriendlyByteBuf;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = CraftingPlanSummaryEntry.class, remap = false)
abstract class CraftingPlanSummaryEntryMixin implements RoundEntry {
    @Unique private long ae2us$rounds;

    @Override
    public long ae2us$getRounds() {
        return ae2us$rounds;
    }

    @Override
    public void ae2us$setRounds(long rounds) {
        ae2us$rounds = rounds;
    }

    @Inject(method = "write", at = @At("RETURN"))
    private void ae2us$write(FriendlyByteBuf buffer, CallbackInfo ci) {
        buffer.writeVarLong(ae2us$rounds);
    }

    @Inject(method = "read", at = @At("RETURN"))
    private static void ae2us$read(FriendlyByteBuf buffer, CallbackInfoReturnable<CraftingPlanSummaryEntry> result) {
        ((RoundEntry) result.getReturnValue()).ae2us$setRounds(buffer.readVarLong());
    }
}