package com.drehverschluss.lexiscope.client.screen;

import com.drehverschluss.lexiscope.client.style.Style;
import com.drehverschluss.lexiscope.client.style.StyleArea;
import com.drehverschluss.lexiscope.client.style.StyleColor;
import com.drehverschluss.lexiscope.client.style.Styles;
import com.drehverschluss.lexiscope.platform.ClientServices;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.ObjectSelectionList;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

/** The first page of the settings, like in Gearscope: all styles with a small picture. A click is valid at once. Also opens from the small button on the codex. */
public final class StyleScreen extends Screen {
    private static final int TOP = 34, FOOT = 56, CARD = 60, WIDEST = 340, PICTURE = 96, GAP = 4;

    @Nullable
    private final Screen parent;

    public StyleScreen(@Nullable Screen parent) {
        super(Component.translatable("lexiscope.options.title"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        addRenderableWidget(new Cards());
        Component button = Component.translatable("lexiscope.options.style_button"), more = Component.translatable("lexiscope.options.more");
        int moreWidth = font.width(more) + 20, wide = Math.min(font.width(button) + 44, width - 16 - GAP - moreWidth), left = (width - wide - GAP - moreWidth) / 2, y = height - FOOT + 6;
        addRenderableWidget(CycleButton.onOffBuilder(ClientServices.CLIENT.styleButton()).create(left, y, wide, 20, button, (one, on) -> ClientServices.CLIENT.setStyleButton(on)));
        addRenderableWidget(Button.builder(more, one -> minecraft.setScreen(new OptionsScreen(this))).bounds(left + wide + GAP, y, moreWidth, 20).build());
        addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, one -> onClose()).bounds(width / 2 - 100, height - 28, 200, 20).build());
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        graphics.drawCenteredString(font, title, width / 2, 9, 0xFFFFFFFF);
        graphics.drawCenteredString(font, Component.translatable("lexiscope.options.style").withStyle(ChatFormatting.GRAY), width / 2, 20, 0xFFFFFFFF);
    }

    /** Opened from the codex it goes back to the same one, with everything as it was. */
    @Override
    public void onClose() {
        minecraft.setScreen(parent);
    }

    /** Behind the codex the game goes on. */
    @Override
    public boolean isPauseScreen() {
        return parent == null || parent.isPauseScreen();
    }

    /** The background with the boxes that have the colors of the style: filter, list, tabs. */
    private static void picture(GuiGraphics graphics, Style style, int x, int y) {
        graphics.pose().pushPose();
        graphics.pose().translate(x, y, 0);
        float scale = PICTURE / (float) style.width();
        graphics.pose().scale(scale, scale, 1);
        Minecraft.getInstance().getTextureManager().getTexture(style.background()).setFilter(true, false);
        graphics.blit(style.background(), 0, 0, 0, 0, style.width(), style.height(), style.width(), style.height());
        boxes(graphics, style, style.area(StyleArea.FILTER), 1, 7, StyleColor.BUTTON_FILL, StyleColor.SELECTED_FILL);
        boxes(graphics, style, style.area(StyleArea.LIST), 3, 5, StyleColor.BUTTON_FILL, StyleColor.SELECTED_FILL);
        Style.Box page = style.area(StyleArea.PAGE);
        boxes(graphics, style, new Style.Box(page.x(), page.y() + page.height() / 8, page.width(), page.height() / 14), 3, 1, StyleColor.TAB_FILL, StyleColor.TAB_SELECTED_FILL);
        graphics.pose().popPose();
    }

    private static void boxes(GuiGraphics graphics, Style style, Style.Box area, int columns, int rows, StyleColor normal, StyleColor first) {
        int width = area.width() / columns, height = area.height() / rows, gap = style.width() / 120;
        for (int i = 0; i < columns * rows; i++) {
            int x = area.x() + i % columns * width, y = area.y() + i / columns * height;
            graphics.fill(x, y, x + width - gap, y + height - gap, style.color(i == 0 ? first : normal));
        }
    }

    private final class Cards extends ObjectSelectionList<Cards.Card> {
        Cards() {
            super(StyleScreen.this.minecraft, StyleScreen.this.width, StyleScreen.this.height - TOP - FOOT, TOP, CARD);
            Style active = Styles.active();
            for (Style style : Styles.all()) {
                Card card = new Card(style);
                addEntry(card);
                if (style == active) setSelected(card);
            }
            if (getSelected() != null) centerScrollOn(getSelected());
        }

        @Override
        public int getRowWidth() {
            return Math.min(WIDEST, width - 24);
        }

        /** The game only marks the selected one this clearly while it has the focus. */
        @Override
        protected void renderSelection(GuiGraphics graphics, int top, int width, int height, int outer, int inner) {
            super.renderSelection(graphics, top, width, height, 0xFFFFFFFF, inner);
        }

        /** Also with the arrow keys. */
        @Override
        public void setSelected(Card card) {
            super.setSelected(card);
            if (card != null && card.style != Styles.active()) Styles.choose(card.style);
        }

        private final class Card extends ObjectSelectionList.Entry<Card> {
            private final Style style;

            Card(Style style) {
                this.style = style;
            }

            @Override
            public void render(GuiGraphics graphics, int index, int top, int left, int width, int height, int mouseX, int mouseY, boolean isOver, float partialTick) {
                int tall = PICTURE * 9 / 16, y = top + (height - tall) / 2, x = left + PICTURE + 10;
                graphics.fill(left, y - 1, left + PICTURE + 2, y + tall + 1, 0xFF000000);
                picture(graphics, style, left + 1, y);
                graphics.drawString(font, style.name(), x, top + 5, 0xFFFFFFFF);
                List<FormattedCharSequence> lines = font.split(style.description(), width - (x - left) - 4);
                for (int i = 0; i < Math.min(3, lines.size()); i++) graphics.drawString(font, lines.get(i), x, top + 18 + i * 10, 0xFFA0A0A0);
            }

            @Override
            public Component getNarration() {
                return Component.translatable("narrator.select", style.name());
            }
        }
    }
}
