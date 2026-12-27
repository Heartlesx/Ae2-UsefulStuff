package com.extrarawstyle.ae2us.dispatch;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraftforge.common.ForgeConfigSpec;
import net.minecraftforge.event.RegisterCommandsEvent;

public final class DispatchStats {
    private static final ForgeConfigSpec.Builder CONFIG = new ForgeConfigSpec.Builder();
    static final ForgeConfigSpec.BooleanValue GENERAL = CONFIG.define("generalDispatchOptimization", true);
    static final ForgeConfigSpec.BooleanValue ENABLED = CONFIG.define("batchDispatch", true);
    static final ForgeConfigSpec.BooleanValue ADAPTIVE = CONFIG.define("adaptiveDispatch", true);
    public static final ForgeConfigSpec SPEC = CONFIG.build();

    private static long attempts;
    private static long accepted;
    private static long rounds;
    private static long rejected;
    private static long exhausted;
    private static long timeouts;

    private DispatchStats() {}

    static void record(long count, boolean success) {
        attempts++;
        if (success) {
            accepted++;
            rounds += count;
        } else {
            rejected++;
        }
    }

    static void exhausted() {
        exhausted++;
    }

    static void timeout() {
        timeouts++;
    }

    private static void reset() {
        attempts = accepted = rounds = rejected = exhausted = timeouts = 0;
    }

    private static String state(ForgeConfigSpec.BooleanValue option) {
        return option.get() ? "开" : "关";
    }

    private static int report(CommandSourceStack source) {
        float mspt = source.getServer().getAverageTickTime();
        String budget = ADAPTIVE.get() ? DispatchScheduler.budgets(source.getServer().getTickCount()) : "关闭";
        double average = accepted == 0 ? 0 : (double) rounds / accepted;
        double saved = rounds == 0 ? 0 : 100.0 * (rounds - attempts) / rounds;
        source.sendSuccess(() -> Component.literal(
                ("AE2US 通用 %s | 合批 %s | 自适应 %s\nMSPT %.1f | 近期网络预算 %s\n"
                + "总成轮数 %d | 尝试 %d | 成功 %d | 拒收 %d\n"
                + "平均 %.2f 倍 | 减少调用 %d (%.2f%%) | 额度触发 %d | 超时 %d")
                .formatted(state(GENERAL), state(ENABLED), state(ADAPTIVE), mspt, budget,
                        rounds, attempts, accepted, rejected, average, rounds - attempts, saved, exhausted, timeouts)), false);
        return 1;
    }

    private static LiteralArgumentBuilder<CommandSourceStack> toggle(String name, ForgeConfigSpec.BooleanValue option) {
        var command = Commands.literal(name);
        for (boolean enabled : new boolean[]{true, false}) {
            command.then(Commands.literal(enabled ? "on" : "off").executes(context -> {
                option.set(enabled);
                SPEC.save();
                return report(context.getSource());
            }));
        }
        return command;
    }

    public static void register(RegisterCommandsEvent event) {
        reset();
        event.getDispatcher().register(Commands.literal("ae2us")
                .then(Commands.literal("dispatch").requires(source -> source.hasPermission(2))
                        .executes(context -> report(context.getSource()))
                        .then(toggle("general", GENERAL))
                        .then(toggle("batch", ENABLED))
                        .then(toggle("adaptive", ADAPTIVE))
                        .then(Commands.literal("reset").executes(context -> {
                            reset();
                            return report(context.getSource());
                        }))));
    }
}
