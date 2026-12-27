package com.extrarawstyle.ae2us.mixin;

import appeng.client.gui.me.crafting.CraftConfirmScreen;
import appeng.client.gui.widgets.Scrollbar;
import appeng.menu.me.crafting.CraftingPlanSummaryEntry;
import com.extrarawstyle.ae2us.client.CraftingRoundSortButton;
import com.extrarawstyle.ae2us.crafting.CraftingRoundSort;
import com.extrarawstyle.ae2us.crafting.RoundEntry;
import java.util.List;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

@Mixin(value = CraftConfirmScreen.class, remap = false)
abstract class CraftConfirmScreenMixin implements CraftingRoundSortButton.Host {
    @Shadow @Final private Scrollbar scrollbar;
    @Unique private final CraftingRoundSort<CraftingPlanSummaryEntry> ae2us$sort = new CraftingRoundSort<>();

    @Override
    public CraftingRoundSort.Mode ae2us$mode(boolean stock) {
        return stock ? ae2us$sort.stockMode() : ae2us$sort.mode();
    }

    @Override
    public void ae2us$cycle(boolean stock) {
        if (stock) ae2us$sort.cycleStock();
        else ae2us$sort.cycle();
        scrollbar.setCurrentScroll(0);
    }

    @ModifyArg(method = "drawFG", index = 3, at = @At(value = "INVOKE",
            target = "Lappeng/client/gui/me/crafting/CraftConfirmTableRenderer;render(Lnet/minecraft/client/gui/GuiGraphics;IILjava/util/List;I)V"))
    private List<CraftingPlanSummaryEntry> ae2us$ordered(List<CraftingPlanSummaryEntry> entries) {
        return ae2us$sort.view(entries, entry -> ((RoundEntry) entry).ae2us$getRounds(),
                CraftingPlanSummaryEntry::getMissingAmount, entry -> ((RoundEntry) entry).ae2us$getStock());
    }
}