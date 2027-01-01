package com.drehverschluss.lexiscope;

import net.neoforged.neoforge.common.ModConfigSpec;

/** {@code lexiscope-server.toml}. What an entry shows is decided by the server, so that the same is true for everybody. */
public final class LexiscopeServerConfig {
    /** How a player gets to see an entry. */
    public enum Unlocking { OPEN, KILLS }

    public static final ModConfigSpec SPEC;
    public static final ModConfigSpec.EnumValue<Unlocking> MOBS;

    static {
        ModConfigSpec.Builder builder = new ModConfigSpec.Builder();
        builder.comment("What players have to do before Lexiscope shows everything about an entry. This only changes what is shown, never what mobs really drop.",
                "Every player unlocks entries alone. In creative mode everything is open.").push("unlocking");
        MOBS = builder.comment("Normal mobs. OPEN: everything is there right away. KILLS: strength and drops appear after some kills. Bosses are not affected.",
                "How many kills: data/<namespace>/lexiscope/steps/<name>.json in a data pack.",
                "Operators can also change this with /lexiscope unlocking <open|kills>.").defineEnum("mobs", Unlocking.OPEN);
        builder.pop();
        SPEC = builder.build();
    }

    private LexiscopeServerConfig() {}
}
