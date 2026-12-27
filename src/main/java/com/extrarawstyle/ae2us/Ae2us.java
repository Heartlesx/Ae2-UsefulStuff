package com.extrarawstyle.ae2us;

import com.extrarawstyle.ae2us.dispatch.DispatchStats;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.config.ModConfig;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.NetworkRegistry;

@Mod("ae2us")
public final class Ae2us {
    public Ae2us() {
        ModLoadingContext.get().registerConfig(ModConfig.Type.CLIENT, SeparationConfig.SPEC);
        ModLoadingContext.get().registerConfig(ModConfig.Type.COMMON, DispatchStats.SPEC);
        MinecraftForge.EVENT_BUS.addListener(DispatchStats::register);
        // Plan entries carry round and stock VarLongs. Require the same wire format on both ends.
        NetworkRegistry.newSimpleChannel(ResourceLocation.fromNamespaceAndPath("ae2us", "rounds"),
                () -> "2", "2"::equals, "2"::equals);
    }
}
