package com.drehverschluss.lexiscope.scan;

import com.drehverschluss.lexiscope.Constants;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

/** The installed {@link ScannerMod}, if there is one. Without one, and after an error of it, every answer is empty. */
public final class Scanners {
    @Nullable
    private static ScannerMod mod;

    private Scanners() {}

    /** @param scanners null for none */
    public static void set(@Nullable ScannerMod scanners) {
        mod = scanners;
    }

    /** Is there a mod that knows discovered structures. */
    public static boolean isThere() {
        return mod != null;
    }

    private static <T> T ask(Function<ScannerMod, T> question, T otherwise) {
        if (mod == null) return otherwise;
        try {
            return question.apply(mod);
        } catch (RuntimeException | LinkageError e) {
            Constants.LOG.error("Lexiscope: no more scanners and no map, their mod throws an error: {}", e.toString());
            Constants.LOG.debug("Lexiscope: details", e);
            mod = null;
            return otherwise;
        }
    }

    public static boolean areActive() {
        return ask(ScannerMod::isActive, false);
    }

    public static Map<ResourceLocation, ScannerMod.Tiers> tiers(ServerPlayer player) {
        return ask(one -> one.tiers(player), Map.of());
    }

    public static int dangerTierAt(ServerPlayer player, BlockPos pos) {
        return ask(one -> one.dangerTierAt(player, pos), 0);
    }

    public static List<ScannerMod.Find> finds(ServerPlayer player, ResourceLocation structure) {
        return ask(one -> one.finds(player, structure), List.of());
    }
}
