package com.drehverschluss.lexiscope.client.screen;

import com.drehverschluss.lexiscope.client.InventoryButton;
import com.drehverschluss.lexiscope.platform.ClientServices;
import com.drehverschluss.lexiscope.platform.services.IClientHelper;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

/** The settings in the mod list: where the button in the inventory is, with a picture of the inventory beside it. */
public final class OptionsScreen extends Screen {
    /** Far outside of every window, the button stays on the screen anyway. */
    public static final int FARTHEST = 2000;
    private static final int COLUMN = 150, ROW = 24, MARGIN = 24;

    /** The inventory of the game and the one of the creative mode. */
    private record Window(ResourceLocation image, int width, int height) {}

    private static final Window SURVIVAL = new Window(picture("inventory"), 176, 166), CREATIVE = new Window(picture("creative_inventory/tab_inventory"), 195, 136);

    private final Screen parent;
    private final IClientHelper config = ClientServices.CLIENT;
    private boolean creative;
    private EditBox x, y;

    public OptionsScreen(Screen parent) {
        super(Component.translatable("lexiscope.options.title"));
        this.parent = parent;
    }

    private static ResourceLocation picture(String name) {
        return ResourceLocation.withDefaultNamespace("textures/gui/container/" + name + ".png");
    }

    @Override
    protected void init() {
        int left = left(), top = 32;
        addRenderableWidget(CycleButton.onOffBuilder(config.inventoryButton()).create(left, top, COLUMN, 20, Component.translatable("lexiscope.options.button"), (button, on) -> config.setInventoryButton(on)));
        addRenderableWidget(CycleButton.<Boolean>builder(one -> Component.translatable(one ? "lexiscope.options.creative" : "lexiscope.options.survival")).withValues(false, true).withInitialValue(creative)
                .create(left, top + ROW, COLUMN, 20, Component.translatable("lexiscope.options.inventory"), (button, value) -> {
                    creative = value;
                    showNumbers();
                }));
        x = number("X", left, top + 2 * ROW, () -> config.buttonX(creative), value -> config.setButton(creative, value, config.buttonY(creative)));
        y = number("Y", left, top + 3 * ROW, () -> config.buttonY(creative), value -> config.setButton(creative, config.buttonX(creative), value));
        addRenderableWidget(Button.builder(Component.translatable("lexiscope.options.reset"), button -> {
            config.setButton(creative, creative ? InventoryButton.CREATIVE_X : InventoryButton.X, creative ? InventoryButton.CREATIVE_Y : InventoryButton.Y);
            showNumbers();
        }).bounds(left, top + 4 * ROW, COLUMN, 20).build());
        addRenderableWidget(CycleButton.onOffBuilder(config.autoScale()).withTooltip(on -> Tooltip.create(Component.translatable("lexiscope.options.auto_scale.hover")))
                .create(left, top + 5 * ROW, COLUMN, 20, Component.translatable("lexiscope.options.auto_scale"), (button, on) -> config.setAutoScale(on)));
        addRenderableWidget(CycleButton.onOffBuilder(config.unlockMessages()).withTooltip(on -> Tooltip.create(Component.translatable("lexiscope.options.unlock_messages.hover")))
                .create(left, top + 6 * ROW, COLUMN, 20, Component.translatable("lexiscope.options.unlock_messages"), (button, on) -> config.setUnlockMessages(on)));
        addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, button -> onClose()).bounds(width / 2 - 75, height - 26, 150, 20).build());
        showNumbers();
    }

    /** Minus, a field to type in, plus. Shift makes steps of ten. */
    private EditBox number(String name, int left, int top, IntSupplier value, IntConsumer change) {
        EditBox field = new EditBox(font, left + 42, top + 1, COLUMN - 66, 18, Component.literal(name));
        field.setMaxLength(5);
        field.setFilter(text -> text.matches("-?\\d*"));
        field.setResponder(text -> {
            if (text.matches("-?\\d+")) change.accept(Mth.clamp(Integer.parseInt(text), -FARTHEST, FARTHEST));
        });
        for (int direction : new int[] {-1, 1}) {
            addRenderableWidget(Button.builder(Component.literal(direction < 0 ? "-" : "+"), button -> {
                change.accept(Mth.clamp(value.getAsInt() + direction * (hasShiftDown() ? 10 : 1), -FARTHEST, FARTHEST));
                showNumbers();
            }).bounds(direction < 0 ? left + 18 : left + COLUMN - 20, top, 20, 20).tooltip(Tooltip.create(Component.translatable("lexiscope.options.step"))).build());
        }
        return addRenderableWidget(field);
    }

    private void showNumbers() {
        x.setValue(String.valueOf(config.buttonX(creative)));
        y.setValue(String.valueOf(config.buttonY(creative)));
    }

    /** Settings and picture together in the middle. */
    private int left() {
        return Math.max(8, (width - COLUMN - 2 * MARGIN - CREATIVE.width) / 2);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        graphics.drawCenteredString(font, title, width / 2, 12, 0xFFFFFFFF);
        graphics.drawString(font, "X", left() + 4, 32 + 2 * ROW + 6, 0xFFFFFFFF);
        graphics.drawString(font, "Y", left() + 4, 32 + 3 * ROW + 6, 0xFFFFFFFF);

        Window window = creative ? CREATIVE : SURVIVAL;
        int from = left() + COLUMN + 8, room = width - from - 8, tall = height - 32 - 34;
        // Room around the window, because the button may lie beside it
        float scale = Math.min(1, Math.min(room / (window.width + 2F * MARGIN), tall / (window.height + 2F * MARGIN)));
        graphics.enableScissor(from, 32, from + room, 32 + tall);
        graphics.pose().pushPose();
        graphics.pose().translate(from + Math.min(room, (CREATIVE.width + 2 * MARGIN) * scale) / 2F, 32 + tall / 2F, 0);
        graphics.pose().scale(scale, scale, 1);
        graphics.pose().translate(-window.width / 2, -window.height / 2, 0);
        graphics.blit(window.image, 0, 0, 0, 0, window.width, window.height);
        if (config.inventoryButton()) InventoryButton.draw(graphics, config.buttonX(creative), config.buttonY(creative), false);
        graphics.pose().popPose();
        graphics.disableScissor();
    }

    @Override
    public void onClose() {
        minecraft.setScreen(parent);
    }
}
