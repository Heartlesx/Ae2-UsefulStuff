package com.extrarawstyle.ae2us.crafting;

import net.minecraft.network.FriendlyByteBuf;

public record StockConsumption(long used, long total) implements Comparable<StockConsumption> {
    public static StockConsumption from(long used, long available, long total) {
        // AE2 includes external emissions in available. Only usedItems draws from storage.
        if (used <= 0 || used > available || used > total) return null;
        return new StockConsumption(used, total);
    }

    public long remaining() {
        return total - used;
    }

    @Override
    public int compareTo(StockConsumption other) {
        // Compare both halves of the 128-bit cross products without rounding.
        int high = Long.compare(Math.multiplyHigh(used, other.total), Math.multiplyHigh(other.used, total));
        return high != 0 ? high : Long.compareUnsigned(used * other.total, other.used * total);
    }

    public static void write(FriendlyByteBuf buffer, StockConsumption stock) {
        buffer.writeVarLong(stock == null ? 0 : stock.used);
        if (stock != null) buffer.writeVarLong(stock.total);
    }

    public static StockConsumption read(FriendlyByteBuf buffer) {
        long used = buffer.readVarLong();
        return used == 0 ? null : new StockConsumption(used, buffer.readVarLong());
    }
}
