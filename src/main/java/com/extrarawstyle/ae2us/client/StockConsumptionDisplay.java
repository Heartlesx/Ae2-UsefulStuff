package com.extrarawstyle.ae2us.client;

import com.extrarawstyle.ae2us.crafting.StockConsumption;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Locale;

public final class StockConsumptionDisplay {
    private static final String UNITS = "KMGTPE";

    public static CraftingRoundDisplay color(StockConsumption stock) {
        if (stock.used() == stock.total()) return CraftingRoundDisplay.PURPLE;
        long quarter = stock.total() / 4;
        if (stock.remaining() <= quarter) return CraftingRoundDisplay.RED;
        if (stock.used() >= stock.remaining()) return CraftingRoundDisplay.ORANGE;
        if (stock.used() > (stock.total() - 1) / 4) return CraftingRoundDisplay.GOLD;
        return CraftingRoundDisplay.GREEN;
    }

    public static String percent(StockConsumption stock) {
        if (stock.used() == stock.total()) return "100%";
        BigDecimal numerator = BigDecimal.valueOf(stock.used()).movePointRight(2);
        BigDecimal total = BigDecimal.valueOf(stock.total());
        if (numerator.movePointRight(2).compareTo(total) < 0) return "<0.01%";
        int scale = numerator.compareTo(total) < 0 ? 2 : 1;
        BigDecimal value = numerator.divide(total, scale, RoundingMode.HALF_UP);
        if (value.intValue() == 100) return "99.9%";
        return value.stripTrailingZeros().toPlainString() + "%";
    }

    public static String amount(long count) {
        if (count < 10000) return String.format(Locale.ROOT, "%,d", count);
        int unit = 0;
        BigDecimal value = BigDecimal.valueOf(count).movePointLeft(3);
        while (value.compareTo(BigDecimal.valueOf(999.995)) >= 0) {
            value = value.movePointLeft(3);
            unit++;
        }
        return value.setScale(2, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString() + UNITS.charAt(unit);
    }
}
