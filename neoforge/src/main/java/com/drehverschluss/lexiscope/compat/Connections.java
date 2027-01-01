package com.drehverschluss.lexiscope.compat;

import com.drehverschluss.lexiscope.Constants;
import com.drehverschluss.lexiscope.platform.Services;
import com.drehverschluss.lexiscope.strength.BossHealthRule;
import com.drehverschluss.lexiscope.strength.StrengthSources;
import net.neoforged.fml.ModList;

/**
 * The only place that knows other mods. Every connection is a class of its own behind one of the interfaces of Lexiscope and is only touched if its mod is installed. A
 * version that does not fit only costs this one connection and one line in the log.
 *
 * <p>A new connection: a class in this package, and a line in {@link #connect()}.
 */
public final class Connections {
    private Connections() {}

    public static void connect() {
        // In the order the values are explained in. The sum is the same in every order.
        connect("dynamic_difficulty", () -> StrengthSources.add(new DynamicDifficultySource()));
        connect("dungeon_difficulty", () -> StrengthSources.add(new DungeonDifficultySource()));
        connect("apotheosis", () -> StrengthSources.add(new ApotheosisSource()));
        StrengthSources.add(new BossHealthRule());
    }

    /** @param connect must only name classes of this package. Everything of the other mod is touched in the constructor, so that it fails here and not in the game */
    private static void connect(String mod, Runnable connect) {
        if (!Services.PLATFORM.isModLoaded(mod)) return;
        try {
            connect.run();
            Constants.LOG.info("Lexiscope: connected with {} {}", mod, version(mod));
        } catch (RuntimeException | LinkageError e) {
            Constants.LOG.error("Lexiscope: no connection with {} {}, maybe this version is too new or too old: {}", mod, version(mod), e.toString());
            Constants.LOG.debug("Lexiscope: details", e);
        }
    }

    static String version(String mod) {
        return ModList.get().getModContainerById(mod).map(container -> container.getModInfo().getVersion().toString()).orElse("?");
    }
}
