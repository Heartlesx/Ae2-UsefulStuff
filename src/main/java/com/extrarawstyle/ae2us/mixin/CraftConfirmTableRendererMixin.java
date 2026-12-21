package com.extrarawstyle.ae2us.mixin;

import appeng.client.gui.me.crafting.CraftConfirmTableRenderer;
import appeng.menu.me.crafting.CraftingPlanSummaryEntry;
import appeng.util.ReadableNumberConverter;
import com.extrarawstyle.ae2us.client.CraftingRoundDisplay;
import com.extrarawstyle.ae2us.crafting.RoundEntry;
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
        if (count == 0) return;

        String amount = ReadableNumberConverter.format(count, 4);
        var line = Component.translatable("ae2us.rounds", amount);
        // AE2 draws half-scale text with 46 GUI pixels before the icon.
        var font = Minecraft.getInstance().font;
        if (font.width(line) > 90) {
            line = Component.translatable("ae2us.rounds.short", amount);
        }
        if (font.width(line) > 90) {
            line = Component.literal(amount);
        }
        result.getReturnValue().add(line.withStyle(style -> style.withColor(CraftingRoundDisplay.forRounds(count).cell)));
    }

    @Inject(method = "getEntryTooltip(Lappeng/menu/me/crafting/CraftingPlanSummaryEntry;)Ljava/util/List;",
            at = @At("RETURN"))
    private void ae2us$tooltip(CraftingPlanSummaryEntry entry, CallbackInfoReturnable<List<Component>> result) {
        long count = ((RoundEntry) entry).ae2us$getRounds();
        if (count == 0) return;

        var line = Component.translatable("ae2us.rounds", String.format(Locale.US, "%,d", count));
        result.getReturnValue().add(line.withStyle(style -> style.withColor(CraftingRoundDisplay.forRounds(count).tooltip)));
    }
}