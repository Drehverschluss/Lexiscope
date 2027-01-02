package com.drehverschluss.lexiscope.api;

import com.drehverschluss.lexiscope.Constants;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BooleanSupplier;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * Small buttons of other mods on the Lexiscope screen, one below the other beside the picture of the boss. Without any there is nothing to see. Only on the client, and made like
 * {@code GearscopeModButtons} of Gearscope.
 */
public final class LexiscopeModButtons {
    private static final List<ModButton> BUTTONS = new CopyOnWriteArrayList<>();

    private LexiscopeModButtons() {}

    public interface ModButton {
        /** Is the button there right now. Asked for every picture. */
        boolean visible();

        /** Draws the icon into this square. Lexiscope draws the box around it, in the colors of the style. */
        void renderIcon(GuiGraphics graphics, int x, int y, int size);

        Component tooltip();

        /** All lines of the hover text. */
        default List<Component> tooltipLines() {
            return List.of(tooltip());
        }

        /**
         * A left click. Lexiscope plays the sound.
         *
         * @param screen the open Lexiscope screen. {@code minecraft.setScreen(screen)} leads back to it, with everything as it was
         */
        void onClick(Screen screen);
    }

    /** Once, while the mod is loading. */
    public static void register(ModButton button) {
        BUTTONS.add(button);
    }

    /** The ones that are there right now, in the order they were registered in. */
    public static List<ModButton> visible() {
        return BUTTONS.isEmpty() ? List.of() : BUTTONS.stream().filter(button -> safely(button, button::visible)).toList();
    }

    /** For Lexiscope itself. A button that throws an error is gone until the next start, and nothing else. */
    public static boolean safely(ModButton button, BooleanSupplier action) {
        try {
            return action.getAsBoolean();
        } catch (RuntimeException | LinkageError e) {
            BUTTONS.remove(button);
            Constants.LOG.error("Lexiscope: a button of another mod ({}) throws an error and is gone until the next start", button.getClass().getName(), e);
            return false;
        }
    }
}
