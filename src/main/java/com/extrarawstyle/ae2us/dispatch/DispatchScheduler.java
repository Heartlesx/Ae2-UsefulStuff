package com.extrarawstyle.ae2us.dispatch;

import appeng.api.crafting.IPatternDetails;
import appeng.api.networking.crafting.ICraftingProvider;
import appeng.api.networking.energy.IEnergyService;
import appeng.api.stacks.AEKey;
import appeng.api.stacks.KeyCounter;
import appeng.crafting.execution.CraftingCpuHelper;
import appeng.crafting.inv.ICraftingInventory;
import java.util.IntSummaryStatistics;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.function.ToLongFunction;
import net.minecraft.world.level.Level;

public final class DispatchScheduler {
    private static final Map<Object, AdaptiveDispatch> NETWORKS = new WeakHashMap<>();
    private final Object token = new Object();
    private final Cursor<Object> cursor = new Cursor<>();
    private final Scan scan = new Scan();
    private final BatchLimits.Budget budget = new BatchLimits.Budget();
    private int started;
    private int tick;
    private boolean small;
    private boolean general;
    private boolean adaptive;
    private boolean missing;
    private boolean deferred;
    private IPatternDetails pattern;
    private KeyCounter[] holder;
    private Level level;
    private ICraftingInventory inventory;
    private KeyCounter outputs;
    private KeyCounter returns;

    static final class Cursor<T> {
        private Set<T> job;
        private Iterator<T> next;

        Iterator<T> resume(Set<T> tasks) {
            if (tasks != job || next == null || !next.hasNext()) next = tasks.iterator();
            job = tasks;
            return next;
        }
    }

    static final class Scan {
        private int tick = Integer.MIN_VALUE;
        private long start;
        private int misses;
        private boolean visited;
        private boolean timedOut;
        private boolean pending;
        private boolean checkedProvider;

        void begin(int now, long nanos) {
            if (tick == now) return;
            tick = now;
            start = nanos;
            misses = 0;
            visited = false;
            timedOut = false;
            checkedProvider = false;
        }

        boolean expired(long nanos) {
            if (visited && !timedOut && nanos - start >= 2_000_000L) {
                timedOut = true;
                DispatchStats.timeout();
            }
            return timedOut;
        }

        boolean visit(long nanos) {
            if (misses >= 64 || expired(nanos)) return false;
            visited = true;
            pending = true;
            misses++;
            return true;
        }

        boolean allowProvider(long nanos) {
            // Even a slow first lookup must be able to make progress.
            if (checkedProvider && expired(nanos)) return false;
            checkedProvider = true;
            return true;
        }

        void success() {
            if (pending) misses--;
            pending = false;
        }
    }

    public Iterator<?> begin(Set<Object> tasks, Object network, Level world) {
        var server = world.getServer();
        return begin(tasks, network, server.getTickCount(), server.getAverageTickTime(),
                DispatchStats.GENERAL.get(), DispatchStats.ADAPTIVE.get());
    }

    Iterator<?> begin(Set<Object> tasks, Object network, int now, float mspt, boolean general, boolean adaptive) {
        this.tick = now;
        this.general = general;
        this.adaptive = adaptive;
        if (cursor.job != tasks) {
            started = tick;
            small = tasks.size() <= 4;
        }
        if (adaptive) {
            var controller = NETWORKS.computeIfAbsent(network, ignored -> new AdaptiveDispatch());
            controller.begin(tick, mspt);
            budget.bind(controller, token, tick - started, small);
        } else {
            budget.bind(null, token, 0, false);
        }
        if (!general) cursor.next = null;
        scan.begin(tick, System.nanoTime());
        budget.deadline(general ? scan : null);
        return cursor.resume(tasks);
    }

    public boolean visit() {
        return !general || scan.visit(System.nanoTime());
    }

    public KeyCounter[] extract(IPatternDetails details, ICraftingInventory source, Level world,
                                KeyCounter expected, KeyCounter containers) {
        inventory = source;
        level = world;
        pattern = details;
        outputs = expected;
        returns = containers;
        missing = false;
        deferred = general || adaptive;
        if (!deferred) return CraftingCpuHelper.extractPatternInputs(details, source, world, expected, containers);
        // AE keeps this array until acceptance. Its reinjection helper skips unfilled slots.
        holder = new KeyCounter[details.getInputs().length];
        return holder;
    }

    public boolean moreProviders() {
        return !missing && (!general || scan.allowProvider(System.nanoTime()));
    }

    public boolean busy(ICraftingProvider provider) {
        if (adaptive && provider instanceof PatternBufferCompat && !budget.available(tick)) return true;
        if (provider.isBusy()) return true;
        if (deferred) {
            deferred = false;
            var first = CraftingCpuHelper.extractPatternInputs(pattern, inventory, level, outputs, returns);
            if (first == null) {
                missing = true;
                return true;
            }
            System.arraycopy(first, 0, holder, 0, first.length);
        }
        return false;
    }

    public boolean push(ICraftingProvider provider, IPatternDetails details, KeyCounter[] inputs,
                        BatchDispatch.Progress progress, ToLongFunction<AEKey> waiting, IEnergyService energy) {
        boolean accepted;
        if (provider instanceof PatternBufferCompat buffer) {
            if (adaptive && !budget.take(tick)) return false;
            var slot = DispatchStats.ENABLED.get() ? buffer.ae2us$slot(details) : null;
            if (slot != null) {
                accepted = BatchDispatch.push(provider, slot, details, inputs, inventory, outputs, returns,
                        progress, waiting, energy, budget, tick);
            } else {
                accepted = provider.pushPattern(details, inputs);
                DispatchStats.record(1, accepted);
            }
        } else {
            accepted = provider.pushPattern(details, inputs);
        }
        if (accepted) scan.success();
        return accepted;
    }

    static String budgets(int tick) {
        var limits = new IntSummaryStatistics();
        for (var network : NETWORKS.values()) {
            if (network.recent(tick)) limits.accept(network.limit());
        }
        if (limits.getCount() == 0) return "空闲";
        String range = limits.getMin() == limits.getMax() ? "" : "–" + limits.getMax();
        return limits.getMin() + range + " 批/tick";
    }

    public void clear() {
        cursor.job = null;
        cursor.next = null;
        level = null;
        pattern = null;
        holder = null;
        outputs = returns = null;
        inventory = null;
    }
}
