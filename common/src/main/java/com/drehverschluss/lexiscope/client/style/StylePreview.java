package com.drehverschluss.lexiscope.client.style;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;

/** A small picture of a style for the settings: its background with the boxes that have its colors. */
public final class StylePreview {
    private StylePreview() {}

    /** As large as it fits, in the middle of this area. */
    public static void draw(GuiGraphics graphics, Style style, int x, int y, int width, int height) {
        float scale = Math.min(width / (float) style.width(), height / (float) style.height());
        graphics.pose().pushPose();
        graphics.pose().translate(x + (width - style.width() * scale) / 2, y + (height - style.height() * scale) / 2, 0);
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
}
