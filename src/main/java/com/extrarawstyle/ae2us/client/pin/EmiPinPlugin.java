package com.extrarawstyle.ae2us.client.pin;

import java.util.List;

import appeng.client.gui.me.common.MEStorageScreen;
import dev.emi.emi.api.EmiDragDropHandler;
import dev.emi.emi.api.EmiEntrypoint;
import dev.emi.emi.api.EmiPlugin;
import dev.emi.emi.api.EmiRegistry;
import dev.emi.emi.api.stack.EmiIngredient;
import dev.emi.emi.api.stack.EmiStack;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.world.item.ItemStack;

/**
 * Optional EMI integration: dragging one exact item from EMI onto an empty pin
 * slot of an AE2 storage terminal calls {@link PinUi#drop(Screen, int, int, ItemStack)}.
 *
 * <p>The handler is registered as a generic drop handler because EMI only
 * dispatches class-keyed handlers to the exact runtime screen class. Generic
 * handlers are tried for every screen, so {@code instanceof MEStorageScreen}
 * covers MEStorageScreen itself (normal and wireless terminals) and its
 * subclasses (crafting, pattern encoding and AE2WTlib wireless variants).</p>
 *
 * <p>EMI is an optional dependency: this class is only loaded by EMI's
 * {@code @EmiEntrypoint} scan, so the mod still loads when EMI is absent.
 * Build wiring uses a {@code compileOnly} EMI dependency ({@code -PemiJar=<path>}
 * for the Sky of Grind jar, otherwise the portable
 * {@code dev.emi:emi-forge:1.1.19+1.20.1} artifact); no EMI dependency is
 * declared in {@code mods.toml}.</p>
 */
@EmiEntrypoint
public final class EmiPinPlugin implements EmiPlugin {
    @Override
    public void register(EmiRegistry registry) {
        registry.addGenericDragDropHandler(new PinDragDropHandler());
    }

    private static final class PinDragDropHandler implements EmiDragDropHandler<Screen> {
        @Override
        public boolean dropStack(Screen screen, EmiIngredient ingredient, int mouseX, int mouseY) {
            if (!(screen instanceof MEStorageScreen<?>)) return false;
            ItemStack item = singleExactItem(ingredient);
            if (item.isEmpty()) return false;
            return PinUi.drop(screen, mouseX, mouseY, item);
        }

        /**
         * Accepts only ingredients that resolve to exactly one item stack with
         * concrete item and NBT. Tag/multi-stack ingredients, empty stacks and
         * non-item stacks (fluids, generic EMI stacks) return empty.
         */
        private static ItemStack singleExactItem(EmiIngredient ingredient) {
            if (ingredient == null || ingredient.isEmpty()) return ItemStack.EMPTY;
            List<EmiStack> stacks = ingredient.getEmiStacks();
            if (stacks.size() != 1) return ItemStack.EMPTY;
            EmiStack stack = stacks.get(0);
            if (stack == null || stack.isEmpty()) return ItemStack.EMPTY;
            ItemStack item = stack.getItemStack();
            return item == null ? ItemStack.EMPTY : item;
        }
    }
}
