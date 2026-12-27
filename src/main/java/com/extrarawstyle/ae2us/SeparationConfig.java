package com.extrarawstyle.ae2us;

import java.util.ArrayList;
import java.util.List;
import net.minecraftforge.common.ForgeConfigSpec;

public final class SeparationConfig {
    private static final ForgeConfigSpec.Builder BUILDER = new ForgeConfigSpec.Builder();
    private static final ForgeConfigSpec.ConfigValue<List<? extends String>> ENABLED =
            BUILDER.defineListAllowEmpty("separationPlayers", List.<String>of(), value -> value instanceof String);
    public static final ForgeConfigSpec SPEC = BUILDER.build();

    private SeparationConfig() {}

    public static boolean enabled(String player) {
        return ENABLED.get().contains(player);
    }

    public static void toggle(String player) {
        var players = new ArrayList<String>(ENABLED.get());
        if (!players.remove(player)) players.add(player);
        ENABLED.set(players);
        SPEC.save();
    }
}
