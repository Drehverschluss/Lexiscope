package com.drehverschluss.lexiscope.client.ui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/**
 * Draws items with the code for slots of a real window. Mods that color the background of rare items or put something on top of them hook in there, so they also do it
 * here. This window is never opened, and there is no slot anybody could click.
 */
public final class SlotPainter extends AbstractContainerScreen<SlotPainter.Nothing> {
    private final Container container = new SimpleContainer(1);
    private final Slot slot = new Slot(container, 0, 0, 0);

    public SlotPainter(Minecraft minecraft, Player player) {
        super(new Nothing(), player.getInventory(), Component.empty());
        this.minecraft = minecraft;
        font = minecraft.font;
    }

    /** At the corner of the pose. */
    void draw(GuiGraphics graphics, ItemStack item) {
        container.setItem(0, item);
        renderSlot(graphics, slot);
    }

    @Override
    protected void renderBg(GuiGraphics graphics, float partialTick, int mouseX, int mouseY) {}

    /** A menu without slots. */
    static final class Nothing extends AbstractContainerMenu {
        private Nothing() {
            super(null, -1);
        }

        @Override
        public ItemStack quickMoveStack(Player player, int index) {
            return ItemStack.EMPTY;
        }

        @Override
        public boolean stillValid(Player player) {
            return false;
        }
    }
}
