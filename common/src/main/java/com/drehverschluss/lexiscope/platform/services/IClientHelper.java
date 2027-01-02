package com.drehverschluss.lexiscope.platform.services;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;

/** Loader specific parts of the client, mostly the client config. */
public interface IClientHelper {
    /** Lower the GUI scale while the screen is open if it does not fit the window. */
    boolean autoScale();

    /** The id of the style the player has chosen. There may be none with this id any more. */
    String style();

    /** Valid at once, and goes straight into the file: the game reads it again shortly after every time it was written, and would take back whatever is not in there yet. */
    void setStyle(String id);

    /** Is there a button for the styles on the screen. */
    boolean styleButton();

    /** Is there a message when something new is unlocked. */
    boolean unlockMessages();

    /** Is there a bookmark at the inventory. */
    boolean bookmark();

    /** How far it is below the upper edge of the inventory window. */
    int bookmarkHeight();

    /** The screen with all settings. @param parent where it leads back to */
    Screen settings(Screen parent);

    /** The size of the GUI has changed: tells the screens that lie below the open one. */
    void resizeLayers(Minecraft minecraft, int width, int height);
}
