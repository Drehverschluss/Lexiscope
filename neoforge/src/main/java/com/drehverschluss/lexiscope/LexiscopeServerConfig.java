package com.drehverschluss.lexiscope;

import net.neoforged.neoforge.common.ModConfigSpec;

/** {@code lexiscope-server.toml}. What an entry shows is decided by the server, so that the same is true for everybody. */
public final class LexiscopeServerConfig {
    /** How a player gets to see a normal mob. */
    public enum Unlocking { OPEN, KILLS }

    /** How a player gets to see a boss. */
    public enum BossUnlocking { OPEN, SCANNER }

    public static final ModConfigSpec SPEC;
    public static final ModConfigSpec.EnumValue<Unlocking> MOBS;
    public static final ModConfigSpec.EnumValue<BossUnlocking> BOSSES;

    static {
        ModConfigSpec.Builder builder = new ModConfigSpec.Builder();
        builder.comment("What players have to do before Lexiscope shows everything about an entry. This only changes what is shown, never what mobs really drop.",
                "Every player unlocks entries alone. In creative mode everything is open.").push("unlocking");
        MOBS = builder.comment("Normal mobs. OPEN: everything is there right away. KILLS: strength and drops appear after some kills. If Journeyscope is installed",
                "and its scanners are turned on, a mob in range of a danger scanner counts like the first kill.",
                "How many kills: data/<namespace>/lexiscope/steps/<name>.json in a data pack.",
                "Operators can also change this with /lexiscope unlocking mobs <open|kills>.").defineEnum("mobs", Unlocking.OPEN);
        BOSSES = builder.comment("Bosses. OPEN: everything is there right away. SCANNER: a boss is \"????????\" until the player has scanned its structure with a structure",
                "scanner of Journeyscope. Danger scanners then show its strength, how to fight it, its drops and their chances. A victory shows everything.",
                "Needs Journeyscope 0.3.0 or newer with its scanners turned on, otherwise this is the same as OPEN.",
                "Which tier shows what: \"bosses\" in data/<namespace>/lexiscope/steps/<name>.json in a data pack.",
                "Operators can also change this with /lexiscope unlocking bosses <open|scanner>.").defineEnum("bosses", BossUnlocking.OPEN);
        builder.pop();
        SPEC = builder.build();
    }

    private LexiscopeServerConfig() {}
}
