package com.drehverschluss.lexiscope;

import com.drehverschluss.lexiscope.client.style.Styles;
import com.drehverschluss.lexiscope.client.ui.InventoryBookmark;
import net.neoforged.neoforge.common.ModConfigSpec;

/** {@code config/lexiscope-client.toml}. */
public final class LexiscopeClientConfig {
    public static final ModConfigSpec SPEC;
    public static final ModConfigSpec.BooleanValue AUTO_SCALE, SHOW_STYLE_BUTTON, UNLOCK_MESSAGES, SHOW_BOOKMARK;
    public static final ModConfigSpec.ConfigValue<String> STYLE;
    public static final ModConfigSpec.IntValue BOOKMARK_HEIGHT;

    static {
        ModConfigSpec.Builder builder = new ModConfigSpec.Builder();
        builder.comment("The Lexiscope screen").push("screen");
        AUTO_SCALE = builder.comment("Temporarily lower the GUI scale while Lexiscope is open if the screen does not fit the window",
                "at the current scale (the saved GUI scale option is never changed). With Gearscope its own autoScale counts for both.").define("autoScale", true);
        STYLE = builder.comment("How the screen looks: lexiscope:original, lexiscope:hudscope, lexiscope:vanilla, lexiscope:ashen, or a style of a resource pack.",
                "If there is no such style, the original one is used and this value stays. Easier to choose in the game, with a small picture of each.",
                "With Gearscope its style counts for both, and this one again without it.").define("style", Styles.ORIGINAL.toString());
        SHOW_STYLE_BUTTON = builder.comment("Show the small button on the screen that opens the choice of styles").define("showStyleButton", true);
        UNLOCK_MESSAGES = builder.comment("A short line above the hotbar when a kill or a scanner has shown something new about a mob or boss.", "Only if the server lets players unlock them.").define("unlockMessages", true);
        builder.pop();
        builder.comment("The bookmark at the left edge of the inventory that opens Lexiscope. With Gearscope there is none, its window has a button instead.").push("bookmark");
        SHOW_BOOKMARK = builder.comment("Show the bookmark").define("show", true);
        BOOKMARK_HEIGHT = builder.comment("How far it is below the upper edge of the inventory, in GUI pixels. If there is already something at this place, for example the bookmark of",
                "another mod, it goes below that.").defineInRange("height", InventoryBookmark.TOP, 0, InventoryBookmark.LOWEST);
        builder.pop();
        SPEC = builder.build();
    }

    private LexiscopeClientConfig() {}
}
