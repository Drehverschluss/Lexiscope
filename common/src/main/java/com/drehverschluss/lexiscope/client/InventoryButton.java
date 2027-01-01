package com.drehverschluss.lexiscope.client;

import com.drehverschluss.lexiscope.Constants;
import com.drehverschluss.lexiscope.client.screen.CodexScreen;
import com.drehverschluss.lexiscope.platform.ClientServices;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ServerboundContainerClosePacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

/** Opens the codex from the normal inventory. It has the size of the button for the recipe book. */
public final class InventoryButton extends AbstractButton {
    public static final int WIDTH = 20, HEIGHT = 18;
    /** Right of the recipe book button, and beside the armor in the creative inventory. */
    public static final int X = 126, Y = 61, CREATIVE_X = 140, CREATIVE_Y = 19;
    /** The game covers the inventory with the recipe book if the screen is narrower. */
    private static final int ROOM_FOR_BOOK = 379;
    private static final ResourceLocation ICON = ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, "textures/gui/icon.png");
    private static final ResourceLocation FRAME = ResourceLocation.withDefaultNamespace("widget/button"), FRAME_HOVER = ResourceLocation.withDefaultNamespace("widget/button_highlighted");

    private final Screen screen;

    private InventoryButton(Screen screen) {
        super(0, 0, WIDTH, HEIGHT, Component.translatable("lexiscope.button.open"));
        this.screen = screen;
        setTooltip(Tooltip.create(Keys.OPEN.isUnbound() ? getMessage() : Component.translatable("lexiscope.button.open.key", Keys.OPEN.getTranslatedKeyMessage())));
    }

    /** The button for this screen, null if it gets none. */
    @Nullable
    public static InventoryButton of(Screen screen) {
        return screen instanceof InventoryScreen || screen instanceof CreativeModeInventoryScreen ? new InventoryButton(screen) : null;
    }

    /** Before every picture: the window moves with the recipe book, and the config can change. @param left the corner of the inventory window */
    public void update(int left, int top) {
        boolean creative = screen instanceof CreativeModeInventoryScreen;
        visible = ClientServices.CLIENT.inventoryButton() && switch (screen) {
            case CreativeModeInventoryScreen tabs -> tabs.isInventoryOpen();
            // The open book covers everything left of the window, in a narrow one also the window itself.
            case InventoryScreen inventory -> !inventory.getRecipeBookComponent().isVisible() || screen.width >= ROOM_FOR_BOOK && ClientServices.CLIENT.buttonX(false) > -WIDTH / 2;
            default -> false;
        };
        setPosition(inside(left + ClientServices.CLIENT.buttonX(creative), screen.width - WIDTH), inside(top + ClientServices.CLIENT.buttonY(creative), screen.height - HEIGHT));
    }

    private static int inside(int value, int most) {
        return Mth.clamp(value, 0, Math.max(0, most));
    }

    /** Closes the inventory like the game does, also for the server: what is in the crafting grid or at the mouse goes back. */
    @Override
    public void onPress() {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        player.connection.send(new ServerboundContainerClosePacket(player.containerMenu.containerId));
        player.containerMenu = player.inventoryMenu;
        minecraft.setScreen(new CodexScreen());
    }

    @Override
    protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        draw(graphics, getX(), getY(), isHoveredOrFocused());
    }

    public static void draw(GuiGraphics graphics, int x, int y, boolean isHighlighted) {
        graphics.blitSprite(isHighlighted ? FRAME_HOVER : FRAME, x, y, WIDTH, HEIGHT);
        Minecraft.getInstance().getTextureManager().getTexture(ICON).setFilter(true, false);
        graphics.blit(ICON, x + 2, y + 1, 16, 16, 0, 0, 64, 64, 64, 64);
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput output) {
        defaultButtonNarrationText(output);
    }
}
