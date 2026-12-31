package com.extrarawstyle.ae2us.client.pin;

import com.mojang.blaze3d.systems.RenderSystem;

import com.extrarawstyle.ae2us.mixin.PinToolbarAccessor;

import appeng.client.gui.Icon;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * Pin toggle button shown in AE2's native left toolbar.
 *
 * <p>The widget only renders the toolbar plate, its hover highlight, the red
 * pin glyph and the current {@link PinUi#rows()} count. Hit testing and
 * tooltips belong to {@link PinUi} through the Forge mouse/tooltip events,
 * using the absolute widget bounds from {@link #getX()}, {@link #getY()},
 * {@link #getWidth()} and {@link #getHeight()}.</p>
 */
public class PinButton extends Button {
    private static final int SIZE = 16;

    private static final int ACTIVE_COLOR = 0xFFFF4040;
    private static final int OFF_COLOR = 0xFF808080;
    private static final int HOVER_OVERLAY = 0x30FFFFFF;

    public PinButton() {
        super(0, 0, SIZE, SIZE, Component.empty(), button -> {
        }, Button.DEFAULT_NARRATION);
    }

    /**
     * Installs the pin button on the given screen once. The first call creates
     * the button, registers it on the screen's left toolbar and remembers it
     * per screen instance; later calls (init rebuilds or PinUi.open) return the
     * same button without adding it again.
     *
     * @param s screen to install on
     * @return the screen's pin button, or null when the screen is unsupported
     */
    public static PinButton install(Screen s) {
        if (!(s instanceof PinToolbarAccessor accessor)) {
            return null;
        }
        if (!(s instanceof Holder holder)) {
            return null;
        }
        PinButton existing = holder.ae2usPinButton();
        if (existing != null) {
            return existing;
        }
        PinButton button = new PinButton();
        holder.ae2usPinButton(button);
        accessor.ae2us$addToLeftToolbar(button);
        return button;
    }

    @Override
    public void renderWidget(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
        RenderSystem.disableDepthTest();
        RenderSystem.enableBlend();
        Icon.TOOLBAR_BUTTON_BACKGROUND.getBlitter().dest(getX(), getY()).blit(guiGraphics);
        if (isHoveredOrFocused()) {
            guiGraphics.fill(getX(), getY(), getX() + getWidth(), getY() + getHeight(), HOVER_OVERLAY);
        }
        int rows = PinUi.rows();
        int color = rows > 0 ? ACTIVE_COLOR : OFF_COLOR;
        int bx = getX();
        int by = getY();
        // Small pin glyph: head, neck, taper and needle.
        guiGraphics.fill(bx + 2, by + 3, bx + 9, by + 5, color);
        guiGraphics.fill(bx + 3, by + 5, bx + 8, by + 7, color);
        guiGraphics.fill(bx + 4, by + 7, bx + 7, by + 9, color);
        guiGraphics.fill(bx + 5, by + 9, bx + 6, by + 13, color);
        Minecraft minecraft = Minecraft.getInstance();
        Font font = minecraft == null ? null : minecraft.font;
        if (font != null) {
            guiGraphics.drawString(font, String.valueOf(rows), bx + 9, by + 8, color, false);
        }
        RenderSystem.enableDepthTest();
    }

    /**
     * Per-screen storage for the installed button, implemented by the screen
     * mixin with an {@code @Unique} field so every screen instance registers
     * its own button at most once.
     */
    public interface Holder {
        PinButton ae2usPinButton();

        void ae2usPinButton(PinButton button);
    }
}
