package com.extrarawstyle.ae2us.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.extrarawstyle.ae2us.client.pin.PinButton;

import appeng.client.gui.AEBaseScreen;
import appeng.client.gui.me.items.PatternEncodingTermScreen;
import net.minecraft.client.gui.screens.Screen;

/**
 * Adds the pin toggle button to the pattern encoding terminal's left toolbar.
 *
 * <p>AE2 lays out the left toolbar inside {@code init()} when
 * {@code WidgetContainer.populateScreen} consumes the buttons queued through
 * {@code addToLeftToolbar}. Injecting just before that call lets the pin button
 * join the same vanilla queue after any mixin that queues a button at the start
 * of {@code m_7856_}, and works whether or not such a mixin is present.</p>
 */
@Mixin(value = AEBaseScreen.class, remap = false)
abstract class PinEncodingToolbarMixin {
    @Inject(
            method = "m_7856_",
            at = @At(
                    value = "INVOKE",
                    target = "Lappeng/client/gui/WidgetContainer;populateScreen(Ljava/util/function/Consumer;Lnet/minecraft/client/renderer/Rect2i;Lappeng/client/gui/AEBaseScreen;)V",
                    shift = At.Shift.BEFORE),
            remap = false)
    private void ae2us$installEncodingPinButton(CallbackInfo ci) {
        if ((Object) this instanceof PatternEncodingTermScreen<?>) {
            PinButton.install((Screen) (Object) this);
        }
    }
}
