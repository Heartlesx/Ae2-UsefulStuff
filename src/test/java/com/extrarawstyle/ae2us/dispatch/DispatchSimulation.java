package com.extrarawstyle.ae2us.dispatch;

import appeng.api.config.Actionable;
import appeng.api.crafting.IPatternDetails;
import appeng.api.networking.crafting.ICraftingProvider;
import appeng.api.networking.energy.IEnergyService;
import appeng.api.stacks.AEKey;
import appeng.api.stacks.AEKeyType;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.GenericStack;
import appeng.api.stacks.KeyCounter;
import appeng.crafting.execution.CraftingCpuHelper;
import java.util.Set;
import appeng.crafting.inv.ListCraftingInventory;
import java.lang.reflect.Proxy;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

// Exercise the actual AE2 counters and inventory without bootstrapping the game registry.
public final class DispatchSimulation implements ICraftingProvider, PatternBufferCompat.Slot, BatchDispatch.Progress {
    private final AEKey item = new TestKey();
    private final AEKey fluid = new TestKey();
    private final AEKey result = new TestKey();
    private final ListCraftingInventory stock = new ListCraftingInventory(key -> {});
    private final KeyCounter[] first = {new KeyCounter(), new KeyCounter()};
    private final KeyCounter outputs = new KeyCounter();
    private KeyCounter[] active;
    private int attempts;
    private long accepted;
    private long remaining;
    private double charged;
    private long capacity;

    public static void run() {
        var config = com.electronwill.nightconfig.core.CommentedConfig.inMemory();
        config.set("batchDispatch", false);
        DispatchStats.SPEC.correct(config);
        DispatchStats.SPEC.setConfig(config);
        if (!DispatchStats.GENERAL.get() || DispatchStats.ENABLED.get() || !DispatchStats.ADAPTIVE.get()) {
            throw new AssertionError("dev1 configuration migration");
        }
        DispatchStats.ENABLED.set(true);
        new DispatchSimulation().mixedProviders();
        new DispatchSimulation().check(1_000_000_000L, 1_000_000_000L, 1_000_000_000L, 1, false);
        new DispatchSimulation().check(100, 30, 30, 1, false);
        new DispatchSimulation().check(100, 100, 25, 3, false);
        new DispatchSimulation().check(100, 100, 1, 7, false);
        new DispatchSimulation().check(100, 100, 0, 7, false);
        new DispatchSimulation().check(100, 100, 1, 1, true);
    }

    private void mixedProviders() {
        var scheduler = new DispatchScheduler();
        var grid = new Object();
        Set<Object> tasks = Set.of(1, 2, 3, 4, 5);
        var buffer = (ICraftingProvider) Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[]{ICraftingProvider.class, PatternBufferCompat.class}, (proxy, method, args) -> switch (method.getName()) {
                    case "isBusy" -> false;
                    case "pushPattern" -> true;
                    case "ae2us$slot" -> null;
                    default -> throw new AssertionError(method.getName());
                });
        var input = new IPatternDetails.IInput() {
            public GenericStack[] getPossibleInputs() { return new GenericStack[]{new GenericStack(item, 1)}; }
            public long getMultiplier() { return 1; }
            public boolean isValid(AEKey key, Level level) { return key == item; }
            public AEKey getRemainingKey(AEKey key) { return null; }
        };
        var pattern = new IPatternDetails() {
            public AEItemKey getDefinition() { throw new UnsupportedOperationException(); }
            public IInput[] getInputs() { return new IInput[]{input}; }
            public GenericStack[] getOutputs() { return new GenericStack[]{new GenericStack(result, 4)}; }
        };
        stock.list.add(item, 6);
        scheduler.begin(tasks, grid, 1, 20, false, true);
        for (int i = 0; i < 4; i++) {
            var inputs = scheduler.extract(pattern, stock, null, new KeyCounter(), new KeyCounter());
            if (scheduler.busy(buffer) || !scheduler.push(buffer, pattern, inputs, this, key -> 0, null)) {
                throw new AssertionError("initial permits");
            }
        }
        var held = scheduler.extract(pattern, stock, null, outputs, new KeyCounter());
        if (!scheduler.busy(buffer) || stock.list.get(item) != 2) throw new AssertionError("premature extraction");
        if (scheduler.busy(this) || scheduler.busy(this) || held[0].get(item) != 1
                || stock.list.get(item) != 1 || outputs.get(result) != 4) throw new AssertionError("mixed providers");
        CraftingCpuHelper.reinjectPatternInputs(stock, held);
        if (stock.list.get(item) != 2) throw new AssertionError("refund");
        scheduler.begin(tasks, grid, 2, 20, false, false);
        var original = scheduler.extract(pattern, stock, null, new KeyCounter(), new KeyCounter());
        if (original[0].get(item) != 1 || scheduler.busy(buffer)) throw new AssertionError("disabled");
        stock.list.clear();
        scheduler.begin(tasks, grid, 3, 20, true, false);
        var missing = scheduler.extract(pattern, stock, null, new KeyCounter(), new KeyCounter());
        if (!scheduler.busy(this) || scheduler.moreProviders()) throw new AssertionError("missing ingredients");
        CraftingCpuHelper.reinjectPatternInputs(stock, missing);
    }

    private void check(long planned, long available, long expected, int calls, boolean shortExtraction) {
        remaining = planned;
        capacity = expected;
        first[0].add(item, 64);
        first[1].add(fluid, 1000);
        outputs.add(result, 4);
        stock.list.add(item, (planned - 1) * 64);
        long liquid = shortExtraction ? 123 : (available - 1) * 1000;
        stock.list.add(fluid, liquid);
        var energy = (IEnergyService) Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[]{IEnergyService.class}, (proxy, method, args) -> {
                    if (args[1] == Actionable.MODULATE) charged += (double) args[0];
                    return args[0];
                });
        var budget = new BatchLimits.Budget();
        budget.take(1);
        boolean ok = BatchDispatch.submit(this, this, null, first, stock, outputs, this,
                energy, budget, 1, available, 65);
        // Complete the original CPU's single-round bookkeeping.
        if (ok) {
            remaining--;
            charged += 65;
        }
        long extra = Math.max(0, expected - 1);
        if (ok != (expected > 0) || active != null || attempts != calls || accepted != expected
                || remaining != planned - expected || charged != expected * 65
                || outputs.get(result) != Math.max(1, expected) * 4
                || stock.list.get(item) != (planned - 1 - extra) * 64
                || stock.list.get(fluid) != liquid - extra * 1000) {
            throw new AssertionError("Dispatch accounting failed for " + planned + " -> " + expected);
        }
    }

    public boolean pushPattern(IPatternDetails pattern, KeyCounter[] inputs) {
        attempts++;
        long count = inputs[0].get(item) / 64;
        if (inputs[1].get(fluid) != count * 1000 || (count > 1 && inputs != active)) {
            throw new AssertionError("Incomplete mixed inputs");
        }
        if (count > capacity) return false;
        accepted += count;
        return true;
    }

    public List<IPatternDetails> getAvailablePatterns() { return List.of(); }
    public boolean isBusy() { return false; }
    public long ae2us$stored(AEKey key) { return 0; }
    public void ae2us$batch(KeyCounter[] inputs) { active = inputs; }
    public long ae2us$remaining() { return remaining; }
    public void ae2us$consume(long extra) { remaining -= extra; }

    private static final class TestKey extends AEKey {
        public Object getPrimaryKey() { return this; }
        public AEKey dropSecondary() { return this; }
        public AEKeyType getType() { throw new UnsupportedOperationException(); }
        public CompoundTag toTag() { throw new UnsupportedOperationException(); }
        public ResourceLocation getId() { throw new UnsupportedOperationException(); }
        public void writeToPacket(FriendlyByteBuf buf) { throw new UnsupportedOperationException(); }
        protected Component computeDisplayName() { throw new UnsupportedOperationException(); }
        public void addDrops(long amount, List<ItemStack> drops, Level level, BlockPos pos) {
            throw new UnsupportedOperationException();
        }
    }
}
