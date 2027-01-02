package com.drehverschluss.gearscope.client;

import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

/** Only the outside of the class with this name in Gearscope, to compile against. */
public final class GearscopeModButtons {
    public interface ModButton {
        boolean visible();

        void renderIcon(GuiGraphics guiGraphics, int x, int y, int size);

        Component tooltip();

        default List<Component> tooltipLines() {
            throw new UnsupportedOperationException();
        }

        void onClick(GearscopeScreen screen);
    }

    public static void register(ModButton button) {
        throw new UnsupportedOperationException();
    }
}
