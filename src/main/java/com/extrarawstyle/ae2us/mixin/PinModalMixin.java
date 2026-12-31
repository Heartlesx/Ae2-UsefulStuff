package com.extrarawstyle.ae2us.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.extrarawstyle.ae2us.client.pin.PinUi;

import appeng.client.gui.AEBaseScreen;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;

/**
 * Hides AE2's own screen tooltips while the pin clear-all confirmation dialog
 * is open.
 *
 * <p>{@code AEBaseScreen.m_88315_} forwards the mouse position to the vanilla
 * container renderer and then calls its private {@code renderTooltips}. Passing
 * an off-screen position (-10000) to both hides hover highlights and vanilla
 * slot tooltips; cancelling {@code renderTooltips} at HEAD stops AE2's own
 * widget/emptying tooltips as well. The confirmation dialog itself is still
 * drawn by {@code PinUi} through {@code ScreenEvent.Render.Post} with the real
 * mouse coordinates, and clicks / Esc stay handled by {@code PinUi}.</p>
 */
@Mixin(value = AEBaseScreen.class, remap = false)
abstract class PinModalMixin {
    @ModifyVariable(
            method = "m_88315_",
            at = @At("HEAD"),
            argsOnly = true,
            ordinal = 0,
            remap = false)
    private int ae2us$hideModalMouseX(int mouseX) {
        return PinUi.isActiveDialog((Screen) (Object) this) ? -10000 : mouseX;
    }

    @ModifyVariable(
            method = "m_88315_",
            at = @At("HEAD"),
            argsOnly = true,
            ordinal = 1,
            remap = false)
    private int ae2us$hideModalMouseY(int mouseY) {
        return PinUi.isActiveDialog((Screen) (Object) this) ? -10000 : mouseY;
    }

    @Inject(method = "renderTooltips", at = @At("HEAD"), cancellable = true, remap = false)
    private void ae2us$cancelModalTooltips(GuiGraphics guiGraphics, int mouseX, int mouseY, CallbackInfo ci) {
        if (PinUi.isActiveDialog((Screen) (Object) this)) {
            ci.cancel();
        }
    }
}
