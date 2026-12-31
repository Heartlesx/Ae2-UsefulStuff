package com.extrarawstyle.ae2us.client.pin;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;

/**
 * Draws the per-cell pin decoration for the terminal grid.
 *
 * <p>Every cell is an 18x18 vanilla slot whose outer 1-pixel rim carries the
 * slot highlight/shadow; only the inner 16x16 item area is painted, so the
 * vanilla rim stays untouched. Each visible pin cell gets a 25% red background
 * over its 16x16 area and a physical 1-pixel red stroke inside that area.
 * Cells are decorated individually: there is no whole-row frame and no divider
 * between cells.</p>
 *
 * <p>The stroke is drawn by scaling the pose by the inverse GUI scale and
 * expressing every coordinate in physical pixels (GUI coordinate multiplied by
 * the GUI scale), so it stays exactly one physical pixel at any GUI scale.</p>
 */
public final class PinCells {
    /** Side length of the inner item area between a slot's outer rims. */
    private static final int INNER = 16;
    /** Vanilla slot pitch including the 1-pixel rim on both sides. */
    private static final int SLOT = 18;
    /** 25% red background. */
    private static final int BG = 0x40FF3030;
    /** Opaque red inner stroke. */
    private static final int BORDER = 0xFFD08888;

    private PinCells() {
    }

    /**
     * Decorates the visible pin cells.
     *
     * @param g     graphics of the terminal screen
     * @param gridX absolute GUI x of the first 18x18 cell's top-left corner
     * @param gridY absolute GUI y of the first 18x18 cell's top-left corner
     * @param vis   number of visible pin rows
     * @param c     number of grid columns
     */
    public static void draw(GuiGraphics g, int gridX, int gridY, int vis, int c) {
        if (g == null || vis <= 0 || c <= 0) return;
        int scale = guiScale();
        g.pose().pushPose();
        g.pose().scale(1.0F / scale, 1.0F / scale, 1.0F);
        for (int row = 0; row < vis; row++) {
            int cellY = gridY + row * SLOT;
            int innerTop = (cellY + 1) * scale;
            int innerBottom = (cellY + 1 + INNER) * scale;
            for (int col = 0; col < c; col++) {
                int cellX = gridX + col * SLOT;
                int innerLeft = (cellX + 1) * scale;
                int innerRight = (cellX + 1 + INNER) * scale;
                g.fill(innerLeft, innerTop, innerRight, innerBottom, BG);
                g.fill(innerLeft, innerTop, innerLeft + 1, innerBottom, BORDER);
                g.fill(innerRight - 1, innerTop, innerRight, innerBottom, BORDER);
                g.fill(innerLeft, innerTop, innerRight, innerTop + 1, BORDER);
                g.fill(innerLeft, innerBottom - 1, innerRight, innerBottom, BORDER);
            }
        }
        g.pose().popPose();
    }

    private static int guiScale() {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.getWindow() == null) return 1;
        double scale = mc.getWindow().getGuiScale();
        int rounded = (int) Math.round(scale);
        return rounded < 1 ? 1 : rounded;
    }
}
