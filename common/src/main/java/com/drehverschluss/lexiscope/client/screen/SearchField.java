package com.drehverschluss.lexiscope.client.screen;

import com.drehverschluss.lexiscope.client.style.StyleColor;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;

/** The text field of the game in the font size of the list. It thinks it lies in the corner of the screen, the screen draws it where it belongs and passes on the clicks. */
final class SearchField extends EditBox {
    SearchField(Font font, Component title) {
        super(font, 0, 0, 100, 9, title);
        setBordered(false);
        setMaxLength(50);
    }

    void draw(Canvas canvas, Canvas.Rect place, String hint) {
        int dot = canvas.small, x = place.x() + 4 * dot, y = place.y() + (place.height() - Canvas.capitals(dot)) / 2;
        setWidth((place.width() - 8 * dot) / dot);
        setTextColor(canvas.style.color(StyleColor.SEARCH_TEXT));
        canvas.box(place, StyleColor.SEARCH_FILL, isFocused() ? StyleColor.SELECTED_BORDER : StyleColor.SEARCH_BORDER);
        if (getValue().isEmpty() && !isFocused()) canvas.text(canvas.fit(hint, place.width() - 8 * dot, dot), x, y, dot, StyleColor.SEARCH_HINT);
        canvas.graphics.pose().pushPose();
        canvas.graphics.pose().translate(x, y, 0);
        canvas.graphics.pose().scale(dot, dot, 1);
        renderWidget(canvas.graphics, 0, 0, 0);
        canvas.graphics.pose().popPose();
    }

    /** Puts the cursor where the mouse is. */
    void click(Canvas.Rect place, int mouseX, int dot) {
        onClick((mouseX - place.x()) / (double) dot - 4, 0);
    }

    /** Its place on the screen is not the real one. */
    @Override
    public boolean isMouseOver(double mouseX, double mouseY) {
        return false;
    }

    @Override
    protected boolean clicked(double mouseX, double mouseY) {
        return false;
    }
}
