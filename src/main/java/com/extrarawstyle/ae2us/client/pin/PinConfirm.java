package com.extrarawstyle.ae2us.client.pin;

import javax.annotation.Nullable;

import appeng.client.gui.style.BackgroundGenerator;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;

/**
 * Clear-all confirmation dialog for the terminal pin grid.
 *
 * <p>Draws only the dialog contents centred on the screen: AE2's standard
 * panel ({@link BackgroundGenerator}, backed by the real
 * {@code assets/ae2/textures/guis/background.png} light-gray tiled panel with
 * pixel borders) plus two native vanilla {@link Button} widgets for cancel
 * and confirm clear. The darkening mask, event swallowing, stacking order and
 * the actual {@link PinStore#clear()} call belong to {@link PinUi}.</p>
 *
 * <p>{@link #draw} and {@link #hit} share the same geometry helpers, so the
 * rectangles the buttons are drawn at are exactly the rectangles that answer
 * hit tests. All coordinates are absolute screen GUI coordinates.</p>
 */
public final class PinConfirm {
    private static final int DIALOG_W = 220;
    private static final int DIALOG_H = 112;
    private static final int BUTTON_W = 64;
    private static final int BUTTON_H = 20;
    private static final int BUTTON_GAP = 6;
    private static final int BUTTON_TOP = DIALOG_H - 28;

    private static final int TITLE_COLOR = 0xFF404040;
    private static final int BODY_COLOR = 0xFF404040;
    private static final int BODY_HINT_COLOR = 0xFF555555;

    private static final Component TITLE = Component.literal("清空全部置顶");
    private static final Component BODY_ALL = Component.literal("将清除所有置顶物品（包括隐藏行中的）。");
    private static final Component BODY_ROWS = Component.literal("置顶行数设置会保留。");
    private static final Component CANCEL_LABEL = Component.literal("取消");
    private static final Component CONFIRM_LABEL = Component.literal("确认清空");

    @Nullable
    private static Button cancelButton;
    @Nullable
    private static Button confirmButton;

    private PinConfirm() {
    }

    /**
     * Draws the confirmation panel and its two native buttons at the centre
     * of the current window. Expects the caller to have already drawn the
     * dim mask and to draw this last so it sits above every other element.
     */
    public static void draw(GuiGraphics g, int mx, int my) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.getWindow() == null) return;
        Font font = mc.font;
        int left = dialogLeft();
        int top = dialogTop();
        BackgroundGenerator.draw(DIALOG_W, DIALOG_H, g, left, top);
        int cx = left + DIALOG_W / 2;
        g.drawString(font, TITLE, cx - font.width(TITLE) / 2, top + 12, TITLE_COLOR, false);
        g.drawString(font, BODY_ALL, cx - font.width(BODY_ALL) / 2, top + 36, BODY_COLOR, false);
        g.drawString(font, BODY_ROWS, cx - font.width(BODY_ROWS) / 2, top + 50, BODY_HINT_COLOR, false);

        int by = buttonY();
        Button cancel = cancelButton();
        cancel.setX(cancelX());
        cancel.setY(by);
        cancel.render(g, mx, my, 0.0F);
        Button confirm = confirmButton();
        confirm.setX(confirmX());
        confirm.setY(by);
        confirm.render(g, mx, my, 0.0F);
    }

    /**
     * Tests a mouse position against the cancel or confirm button rectangle.
     *
     * @param confirm true for "确认清空", false for "取消"
     * @return true when {@code (mx, my)} lies inside that button
     */
    public static boolean hit(boolean confirm, int mx, int my) {
        int x = confirm ? confirmX() : cancelX();
        int y = buttonY();
        return mx >= x && mx < x + BUTTON_W && my >= y && my < y + BUTTON_H;
    }

    private static Button cancelButton() {
        if (cancelButton == null) {
            // Clicks are routed by PinUi through hit(); the widget only draws.
            cancelButton = Button.builder(CANCEL_LABEL, b -> {
            }).bounds(0, 0, BUTTON_W, BUTTON_H).build();
        }
        return cancelButton;
    }

    private static Button confirmButton() {
        if (confirmButton == null) {
            confirmButton = Button.builder(CONFIRM_LABEL, b -> {
            }).bounds(0, 0, BUTTON_W, BUTTON_H).build();
        }
        return confirmButton;
    }

    private static int buttonY() {
        return dialogTop() + BUTTON_TOP;
    }

    private static int cancelX() {
        return dialogLeft() + DIALOG_W / 2 - BUTTON_W - BUTTON_GAP;
    }

    private static int confirmX() {
        return dialogLeft() + DIALOG_W / 2 + BUTTON_GAP;
    }

    private static int dialogLeft() {
        return (windowW() - DIALOG_W) / 2;
    }

    private static int dialogTop() {
        return (windowH() - DIALOG_H) / 2;
    }

    private static int windowW() {
        Minecraft mc = Minecraft.getInstance();
        return mc == null || mc.getWindow() == null ? 0 : mc.getWindow().getGuiScaledWidth();
    }

    private static int windowH() {
        Minecraft mc = Minecraft.getInstance();
        return mc == null || mc.getWindow() == null ? 0 : mc.getWindow().getGuiScaledHeight();
    }
}
