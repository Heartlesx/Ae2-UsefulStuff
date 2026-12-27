package com.extrarawstyle.ae2us.mixin;

import appeng.client.gui.me.crafting.CraftConfirmTableRenderer;
import appeng.menu.me.crafting.CraftingPlanSummaryEntry;
import appeng.util.ReadableNumberConverter;
import com.extrarawstyle.ae2us.client.CraftingRoundDisplay;
import com.extrarawstyle.ae2us.client.StockConsumptionDisplay;
import com.extrarawstyle.ae2us.crafting.RoundEntry;
import com.extrarawstyle.ae2us.crafting.StockConsumption;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = CraftConfirmTableRenderer.class, remap = false)
abstract class CraftConfirmTableRendererMixin {
    @Inject(method = "getEntryDescription(Lappeng/menu/me/crafting/CraftingPlanSummaryEntry;)Ljava/util/List;",
            at = @At("RETURN"))
    private void ae2us$description(CraftingPlanSummaryEntry entry, CallbackInfoReturnable<List<Component>> result) {
        long count = ((RoundEntry) entry).ae2us$getRounds();
        StockConsumption stock = ((RoundEntry) entry).ae2us$getStock();
        var font = Minecraft.getInstance().font;
        if (count > 0) {
            String amount = ReadableNumberConverter.format(count, 4);
            var line = Component.translatable("ae2us.rounds", amount);
            // AE2 draws half-scale text with 46 GUI pixels before the icon.
            if (font.width(line) > 90) {
                line = Component.translatable("ae2us.rounds.short", amount);
            }
            if (font.width(line) > 90) {
                line = Component.literal(amount);
            }
            result.getReturnValue().add(line.withStyle(style -> style.withColor(CraftingRoundDisplay.forRounds(count).cell)));
        }
        if (stock != null) {
            String percent = StockConsumptionDisplay.percent(stock);
            var line = Component.translatable("ae2us.stock.used", percent);
            if (font.width(line) > 90) line = Component.translatable("ae2us.stock.short", percent);
            if (font.width(line) > 90) line = Component.literal(percent);
            result.getReturnValue().add(line.withStyle(style -> style.withColor(StockConsumptionDisplay.color(stock).cell)));
        }
    }

    @Inject(method = "getEntryTooltip(Lappeng/menu/me/crafting/CraftingPlanSummaryEntry;)Ljava/util/List;",
            at = @At("RETURN"))
    private void ae2us$tooltip(CraftingPlanSummaryEntry entry, CallbackInfoReturnable<List<Component>> result) {
        long count = ((RoundEntry) entry).ae2us$getRounds();
        StockConsumption stock = ((RoundEntry) entry).ae2us$getStock();
        if (count > 0) {
            var line = Component.translatable("ae2us.rounds", String.format(Locale.US, "%,d", count));
            result.getReturnValue().add(line.withStyle(style -> style.withColor(CraftingRoundDisplay.forRounds(count).tooltip)));
        }
        if (stock != null) {
            var lines = result.getReturnValue();
            String unit = entry.getWhat() instanceof appeng.api.stacks.AEFluidKey ? " mB" : "";
            lines.add(Component.translatable("ae2us.stock.total", StockConsumptionDisplay.amount(stock.total()) + unit));
            lines.add(Component.translatable("ae2us.stock.left", StockConsumptionDisplay.amount(stock.remaining()) + unit));
            lines.add(Component.translatable("ae2us.stock.used", StockConsumptionDisplay.percent(stock))
                    .withStyle(style -> style.withColor(StockConsumptionDisplay.color(stock).tooltip)));
        }
    }
}