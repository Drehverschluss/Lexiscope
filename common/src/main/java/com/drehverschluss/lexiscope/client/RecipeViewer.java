package com.drehverschluss.lexiscope.client;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.Optional;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

/** A mod that shows recipes, as JEI does. Without one nothing happens when somebody clicks an item. */
public interface RecipeViewer {
    /** The installed one, if there is any. */
    static Optional<RecipeViewer> get() {
        return Optional.ofNullable(Current.viewer);
    }

    /** @param viewer null if it is gone, for example after leaving a world */
    static void set(RecipeViewer viewer) {
        Current.viewer = viewer;
    }

    /** Opens its window on top. Closing it has to lead back to the screen that was open. */
    void show(ItemStack item, boolean uses);

    /** Is this the key or mouse button the player has chosen there. */
    boolean isFor(InputConstants.Key key, boolean uses);

    /** The name of the key. */
    Component key(boolean uses);

    /** Interfaces can't keep something for themselves. */
    final class Current {
        private static RecipeViewer viewer;

        private Current() {}
    }
}
