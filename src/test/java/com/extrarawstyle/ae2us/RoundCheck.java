package com.extrarawstyle.ae2us;

import appeng.util.ReadableNumberConverter;
import com.extrarawstyle.ae2us.client.CraftingRoundDisplay;
import com.extrarawstyle.ae2us.crafting.CraftingRoundCounter;
import com.extrarawstyle.ae2us.crafting.CraftingRoundSort;
import io.netty.buffer.Unpooled;
import java.io.IOException;
import java.util.List;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.util.Annotations;
import net.minecraft.network.FriendlyByteBuf;

public final class RoundCheck {
    private record Row(String key, long count, long missing) {}

    private static void checkSummaryOrder() throws IOException {
        var node = new ClassNode();
        var reader = new ClassReader("com.extrarawstyle.ae2us.mixin.CraftingPlanSummaryMixin");
        reader.accept(node, ClassReader.SKIP_CODE);
        var mixin = Annotations.getInvisible(node, Mixin.class);
        int priority = Annotations.getValue(mixin, "priority", Mixin.class);
        // AE2CT 1.1.1 cancels fromJob at its only return, using Mixin's default priority.
        require(priority < 1000, "round counting must precede AE2CT (priority " + priority + ")");
    }

    public static void main(String[] args) throws IOException {
        checkSummaryOrder();
        var counter = new CraftingRoundCounter<String>();
        counter.beginPattern();
        counter.addOutput("iron", 50_000);
        require(counter.rounds("iron", 0) == 50_000, "1M iron at 20 per pattern");
        counter.beginPattern();
        counter.addOutput("iron", 10);
        counter.addOutput("iron", 10);
        counter.addOutput("molten", 10);
        require(counter.rounds("iron", 0) == 50_010, "duplicate outputs and multiple patterns");
        require(counter.rounds("molten", 0) == 10, "fluid co-product");
        require(counter.rounds("iron", 1) == 0 && counter.rounds("stock", 0) == 0, "hidden rows");

        var colors = CraftingRoundDisplay.values();
        long[] limits = {2048, 8192, 32768, 131072};
        for (int i = 0; i < limits.length; i++) {
            require(CraftingRoundDisplay.forRounds(limits[i]) == colors[i], "inclusive limit");
            require(CraftingRoundDisplay.forRounds(limits[i] + 1) == colors[i + 1], "next level");
        }

        var sort = new CraftingRoundSort<Row>();
        var stock = new Row("stock", 0, 0);
        var ingot = new Row("ingot", 0, 8618);
        var dust = new Row("dust", 0, 566);
        var crystal = new Row("crystal", 0, 112);
        var gem = new Row("gem", 0, 1);
        var big = new Row("big", Long.MAX_VALUE, 0);
        var a = new Row("a", 7, 0);
        var b = new Row("b", 7, 0);
        var original = List.of(ingot, dust, crystal, gem, stock, a, big, b);
        require(sort.view(original, Row::count, Row::missing) == original, "default");
        sort.cycle();
        var descending = sort.view(original, Row::count, Row::missing);
        require(descending.equals(
                List.of(ingot, dust, crystal, gem, big, a, b, stock)), "missing first descending");
        require(sort.view(original, Row::count, Row::missing) == descending, "cached");
        var complete = List.of(stock, b, big);
        require(sort.view(complete, Row::count, Row::missing).equals(List.of(big, b, stock)), "complete descending");
        sort.cycle();
        require(sort.view(original, Row::count, Row::missing).equals(
                List.of(ingot, dust, crystal, gem, a, b, big, stock)), "missing first ascending");
        require(sort.view(complete, Row::count, Row::missing).equals(List.of(b, big, stock)), "complete ascending");
        sort.cycle();
        require(sort.view(original, Row::count, Row::missing) == original, "restore");

        var buffer = new FriendlyByteBuf(Unpooled.buffer());
        long[] counts = {0, 1, 2048, 50_000, 4_294_967_296L, Long.MAX_VALUE};
        try {
            for (long count : counts) {
                buffer.writeVarLong(count);
                System.out.println(count + " -> " + ReadableNumberConverter.format(count, 4));
            }
            for (long count : counts) {
                require(buffer.readVarLong() == count, "VarLong");
            }
            require(!buffer.isReadable(), "buffer alignment");
        } finally {
            buffer.release();
        }
        System.out.println("Round checks passed");
    }

    private static void require(boolean valid, String label) {
        if (!valid) throw new AssertionError(label);
    }
}