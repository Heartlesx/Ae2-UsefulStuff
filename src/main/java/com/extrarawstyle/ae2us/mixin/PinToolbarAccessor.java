package com.extrarawstyle.ae2us.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

import appeng.client.gui.AEBaseScreen;
import net.minecraft.client.gui.components.Button;

/**
 * Accesses {@link AEBaseScreen#addToLeftToolbar(Button)} from outside the
 * screen hierarchy so the pin button can join AE2's native left toolbar.
 */
@Mixin(value = AEBaseScreen.class, remap = false)
public interface PinToolbarAccessor {
    @Invoker(value = "addToLeftToolbar", remap = false)
    Button ae2us$addToLeftToolbar(Button button);
}
