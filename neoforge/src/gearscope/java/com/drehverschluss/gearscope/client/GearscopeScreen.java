package com.drehverschluss.gearscope.client;

import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.inventory.AbstractContainerMenu;

/** Only the outside of the class with this name in Gearscope, to compile against. */
public abstract class GearscopeScreen extends AbstractContainerScreen<AbstractContainerMenu> {
    private GearscopeScreen() {
        super(null, null, null);
    }

    public void openChildScreen(Screen child) {
        throw new UnsupportedOperationException();
    }
}
