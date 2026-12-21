package com.extrarawstyle.ae2us;

import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.NetworkRegistry;

@Mod("ae2us")
public final class Ae2us {
    public Ae2us() {
        // Plan entries carry an extra VarLong. Require the same wire format on both ends.
        NetworkRegistry.newSimpleChannel(ResourceLocation.fromNamespaceAndPath("ae2us", "rounds"),
                () -> "1", "1"::equals, "1"::equals);
    }
}