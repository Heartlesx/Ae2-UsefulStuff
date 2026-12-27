package com.extrarawstyle.ae2us.mixin;

import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.AEKey;
import appeng.api.stacks.GenericStack;
import appeng.integration.modules.jeirei.EncodingHelper;
import appeng.menu.me.common.GridInventoryEntry;
import appeng.menu.me.items.PatternEncodingTermMenu;
import appeng.menu.slot.FakeSlot;
import appeng.parts.encoding.EncodingMode;
import com.extrarawstyle.ae2us.SeparationConfig;
import com.extrarawstyle.ae2us.client.PatternSeparation;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = EncodingHelper.class, remap = false)
abstract class EncodingHelperMixin {
    @Shadow @Final private static Comparator<GridInventoryEntry> ENTRY_COMPARATOR;

    @Shadow private static GenericStack findBestIngredient(Map<AEKey, Integer> priorities,
            List<GenericStack> choices) {
        throw new AssertionError();
    }

    @Shadow private static void addOrMerge(List<GenericStack> stacks, GenericStack stack) {
        throw new AssertionError();
    }

    @Shadow private static void encodeBestMatchingStacksIntoSlots(List<List<GenericStack>> choices,
            Map<AEKey, Integer> priorities, FakeSlot[] slots) {
        throw new AssertionError();
    }

    @Inject(method = "encodeProcessingRecipe", at = @At("HEAD"), cancellable = true)
    private static void ae2us$separate(PatternEncodingTermMenu menu, List<List<GenericStack>> inputs,
            List<GenericStack> outputs, CallbackInfo ci) {
        var player = Minecraft.getInstance().player;
        if (player == null || !SeparationConfig.enabled(player.getStringUUID())) return;
        ci.cancel();

        var priorities = EncodingHelper.getIngredientPriorities(menu, ENTRY_COMPARATOR);
        var stacks = PatternSeparation.plan(inputs, choices -> findBestIngredient(priorities, choices),
                stack -> stack.what() instanceof AEItemKey, EncodingHelperMixin::addOrMerge);
        var slots = menu.getProcessingInputSlots();
        // Check the complete plan before sending any mode or slot changes to the server.
        if (stacks.size() > slots.length) {
            player.displayClientMessage(Component.translatable("ae2us.separation.full", stacks.size(), slots.length), false);
            return;
        }

        menu.setMode(EncodingMode.PROCESSING);
        for (int i = 0; i < slots.length; i++) {
            slots[i].setFilterTo(i < stacks.size() ? GenericStack.wrapInItemStack(stacks.get(i)) : ItemStack.EMPTY);
        }
        encodeBestMatchingStacksIntoSlots(outputs.stream().map(List::of).toList(),
                priorities, menu.getProcessingOutputSlots());
    }
}
