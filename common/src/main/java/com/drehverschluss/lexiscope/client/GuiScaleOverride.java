package com.drehverschluss.lexiscope.client;

import com.drehverschluss.lexiscope.Constants;
import com.drehverschluss.lexiscope.platform.ClientServices;
import com.mojang.blaze3d.platform.Window;
import net.minecraft.client.Minecraft;

/**
 * Lowers the GUI scale while the screen is open and does not fit the window (GUI scale 4 in a window of 1061 pixels leaves only 266 GUI pixels of height).
 * Exactly the calculation of Gearscope, so that nothing jumps between the two. Only the current scale of the window changes, never the saved option.
 */
public final class GuiScaleOverride {
    private static boolean active;
    private static boolean warnedTooSmall;

    private GuiScaleOverride() {}

    /** Whenever the screen is built, also after the window has changed: the largest scale up to the player's own that fits. */
    public static void apply(Minecraft minecraft, int requiredWidth, int requiredHeight) {
        Window window = minecraft.getWindow();
        int own = ownScale(minecraft), scale = own;
        if (isOn()) while (scale > 1 && !fits(window, scale, requiredWidth, requiredHeight)) scale--;
        if (!fits(window, scale, requiredWidth, requiredHeight) && !warnedTooSmall) {
            warnedTooSmall = true;
            Constants.LOG.warn("Lexiscope: the screen needs {} x {} GUI pixels, the window with {} x {} pixels is too small for that at GUI scale {}. It is cut off.",
                    requiredWidth, requiredHeight, window.getWidth(), window.getHeight(), scale);
        }
        if (window.getGuiScale() != scale) set(minecraft, scale);
        active = scale != own;
    }

    /** With a {@link Partner} its setting counts for both. */
    private static boolean isOn() {
        Boolean given = Partner.autoScale();
        return given == null ? ClientServices.CLIENT.autoScale() : given;
    }

    /** Back to the scale of the game, safe to call at any time. */
    public static void restore(Minecraft minecraft) {
        if (!active) return;
        active = false;
        set(minecraft, ownScale(minecraft));
    }

    /** Every tick, so that a lowered scale never stays behind, however the screen went away. */
    public static void check(Minecraft minecraft, boolean isOpen) {
        if (!isOpen) restore(minecraft);
    }

    /** The scale the game itself uses, like in {@link Minecraft#resizeDisplay}. */
    private static int ownScale(Minecraft minecraft) {
        return minecraft.getWindow().calculateScale(minecraft.options.guiScale().get(), minecraft.isEnforceUnicode());
    }

    private static void set(Minecraft minecraft, int scale) {
        Window window = minecraft.getWindow();
        window.setGuiScale(scale);
        ClientServices.CLIENT.resizeLayers(minecraft, window.getGuiScaledWidth(), window.getGuiScaledHeight());
    }

    private static boolean fits(Window window, int scale, int requiredWidth, int requiredHeight) {
        return guiSize(window.getWidth(), scale) >= requiredWidth && guiSize(window.getHeight(), scale) >= requiredHeight;
    }

    /** Rounded up like in {@link Window#setGuiScale}. */
    private static int guiSize(int pixels, int scale) {
        return (pixels + scale - 1) / scale;
    }
}
