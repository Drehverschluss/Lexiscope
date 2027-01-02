package com.drehverschluss.journeyscope.api;

import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

/** Only the outside of the class with this name in Journeyscope, to compile against. */
public final class JourneyscopeServerApi {
    public static boolean scannersActive() {
        throw new UnsupportedOperationException();
    }

    public static Map<ResourceLocation, ScanTiers> tiers(ServerPlayer player) {
        throw new UnsupportedOperationException();
    }

    public static int dangerTierAt(ServerPlayer player, BlockPos pos) {
        throw new UnsupportedOperationException();
    }

    public static int dangerTier(ServerPlayer player) {
        throw new UnsupportedOperationException();
    }

    public static int undergroundDangerTier() {
        throw new UnsupportedOperationException();
    }

    public static boolean isHidden(ResourceLocation structure) {
        throw new UnsupportedOperationException();
    }

    public static List<StructureFind> finds(ServerPlayer player, ResourceLocation structure) {
        throw new UnsupportedOperationException();
    }

    public static void addListener(ScanListener listener) {
        throw new UnsupportedOperationException();
    }
}
