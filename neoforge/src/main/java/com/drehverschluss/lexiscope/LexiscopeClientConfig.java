package com.drehverschluss.lexiscope;

import com.drehverschluss.lexiscope.client.InventoryButton;
import com.drehverschluss.lexiscope.client.screen.OptionsScreen;
import com.drehverschluss.lexiscope.client.style.Styles;
import net.neoforged.neoforge.common.ModConfigSpec;

/** {@code config/lexiscope-client.toml}. */
public final class LexiscopeClientConfig {
    public static final ModConfigSpec SPEC;
    public static final ModConfigSpec.BooleanValue AUTO_SCALE, SHOW_STYLE_BUTTON, UNLOCK_MESSAGES, SHOW_BUTTON;
    public static final ModConfigSpec.ConfigValue<String> STYLE;
    public static final ModConfigSpec.IntValue BUTTON_X, BUTTON_Y, CREATIVE_X, CREATIVE_Y;

    static {
        ModConfigSpec.Builder builder = new ModConfigSpec.Builder();
        builder.comment("The Lexiscope screen").push("screen");
        AUTO_SCALE = builder.comment("Temporarily lower the GUI scale while Lexiscope is open if the screen does not fit the window",
                "at the current scale (the saved GUI scale option is never changed)").define("autoScale", true);
        STYLE = builder.comment("How the screen looks: lexiscope:original, lexiscope:hudscope, lexiscope:vanilla, lexiscope:ashen, or a style of a resource pack.",
                "If there is no such style, the original one is used and this value stays. Easier to choose in the game, with a small picture of each.").define("style", Styles.ORIGINAL.toString());
        SHOW_STYLE_BUTTON = builder.comment("Show the small button on the screen that opens the choice of styles").define("showStyleButton", true);
        UNLOCK_MESSAGES = builder.comment("A short line above the hotbar when a kill or a scanner has shown something new about a mob or boss.", "Only if the server lets players unlock them.").define("unlockMessages", true);
        builder.pop();
        builder.comment("The button that opens Lexiscope from the normal inventory. All of this can also be changed in the game: Mods, Lexiscope, Config.",
                "x and y are counted in GUI pixels from the upper left corner of the inventory window, so the button moves along when the recipe book opens.",
                "Negative numbers are allowed, they put it beside the window. It never leaves the screen.").push("inventoryButton");
        SHOW_BUTTON = builder.comment("Show the button").define("show", true);
        BUTTON_X = builder.defineInRange("x", InventoryButton.X, -OptionsScreen.FARTHEST, OptionsScreen.FARTHEST);
        BUTTON_Y = builder.defineInRange("y", InventoryButton.Y, -OptionsScreen.FARTHEST, OptionsScreen.FARTHEST);
        CREATIVE_X = builder.comment("The creative inventory has another shape. The button is only on its inventory tab.").defineInRange("creativeX", InventoryButton.CREATIVE_X, -OptionsScreen.FARTHEST, OptionsScreen.FARTHEST);
        CREATIVE_Y = builder.defineInRange("creativeY", InventoryButton.CREATIVE_Y, -OptionsScreen.FARTHEST, OptionsScreen.FARTHEST);
        builder.pop();
        SPEC = builder.build();
    }

    private LexiscopeClientConfig() {}
}
