package com.drehverschluss.lexiscope.platform.services;

import net.minecraft.client.Minecraft;

/** Loader specific parts of the client, mostly the client config. Changes are valid at once and go straight into the file: the game reads it again
 * shortly after every time it was written, and would take back whatever is not in there yet. */
public interface IClientHelper {
    /** Lower the GUI scale while the screen is open if it does not fit the window. */
    boolean autoScale();

    void setAutoScale(boolean on);

    /** The id of the style the player has chosen. There may be none with this id any more. */
    String style();

    void setStyle(String id);

    /** Is there a button for the styles on the screen. */
    boolean styleButton();

    void setStyleButton(boolean on);

    /** Is there a message when something new is unlocked. */
    boolean unlockMessages();

    void setUnlockMessages(boolean on);

    /** Is there a button in the inventory. */
    boolean inventoryButton();

    void setInventoryButton(boolean on);

    /** The place of the button, from the upper left corner of the inventory window. The creative inventory has another shape, so it has a place of its own. */
    int buttonX(boolean creative);

    int buttonY(boolean creative);

    void setButton(boolean creative, int x, int y);

    /** The size of the GUI has changed: tells the screens that lie below the open one. */
    void resizeLayers(Minecraft minecraft, int width, int height);
}
