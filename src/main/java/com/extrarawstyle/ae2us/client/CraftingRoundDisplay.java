package com.extrarawstyle.ae2us.client;

public enum CraftingRoundDisplay {
    GREEN(0x168020, 0x55FF55),
    GOLD(0x997000, 0xFFFF55),
    ORANGE(0xC35400, 0xFFAA00),
    RED(0xC02020, 0xFF5555),
    PURPLE(0x8500A6, 0xFF55FF);

    public final int cell;
    public final int tooltip;

    CraftingRoundDisplay(int cell, int tooltip) {
        this.cell = cell;
        this.tooltip = tooltip;
    }

    public static CraftingRoundDisplay forRounds(long count) {
        if (count <= 2048) return GREEN;
        if (count <= 8192) return GOLD;
        if (count <= 32768) return ORANGE;
        if (count <= 131072) return RED;
        return PURPLE;
    }
}