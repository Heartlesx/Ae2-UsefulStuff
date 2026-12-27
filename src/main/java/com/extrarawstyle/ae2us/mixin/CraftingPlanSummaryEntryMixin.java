package com.extrarawstyle.ae2us.mixin;

import appeng.menu.me.crafting.CraftingPlanSummaryEntry;
import com.extrarawstyle.ae2us.crafting.RoundEntry;
import com.extrarawstyle.ae2us.crafting.StockConsumption;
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
    @Unique private StockConsumption ae2us$stock;

    @Override
    public StockConsumption ae2us$getStock() {
        return ae2us$stock;
    }

    @Override
    public void ae2us$setStock(StockConsumption stock) {
        ae2us$stock = stock;
    }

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
        StockConsumption.write(buffer, ae2us$stock);
    }

    @Inject(method = "read", at = @At("RETURN"))
    private static void ae2us$read(FriendlyByteBuf buffer, CallbackInfoReturnable<CraftingPlanSummaryEntry> result) {
        var entry = (RoundEntry) result.getReturnValue();
        entry.ae2us$setRounds(buffer.readVarLong());
        entry.ae2us$setStock(StockConsumption.read(buffer));
    }
}