package com.drehverschluss.lexiscope.client.ui;

import com.drehverschluss.lexiscope.client.style.StyleColor;
import net.minecraft.Util;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** The text field of the game, which knows all the keys, drawn with the font of the screen. It thinks it lies in the corner of the screen, the screen draws it where it belongs and passes on the clicks. */
public final class SearchField extends EditBox {
    /** The first letter that is shown. Only more than 0 if the text is too long. */
    private int from;
    private long focused;

    public SearchField(Font font, Component title) {
        super(font, 0, 0, 100, 9, title);
        setBordered(false);
        setMaxLength(50);
    }

    public void draw(Canvas canvas, Canvas.Rect place, String hint) {
        int pad = canvas.size(9), room = place.width() - 2 * pad, x = place.x() + pad, y = place.y() + (place.height() - canvas.text.capitals()) / 2;
        canvas.box(place, StyleColor.SEARCH_FILL, isFocused() ? StyleColor.SELECTED_BORDER : StyleColor.SEARCH_BORDER);
        String text = getValue();
        if (text.isEmpty() && !isFocused()) canvas.text(canvas.fit(hint, room, canvas.text), x, y, canvas.text, StyleColor.SEARCH_HINT);
        int cursor = getCursorPosition();
        from = Math.min(from, cursor);
        while (canvas.width(text.substring(from, cursor), canvas.text) > room) from++;
        while (from > 0 && canvas.width(text.substring(from - 1), canvas.text) <= room) from--; // something was deleted, there is room again
        int to = text.length();
        while (to > cursor && canvas.width(text.substring(from, to), canvas.text) > room) to--;

        String marked = getHighlighted();
        if (!marked.isEmpty()) {
            boolean before = cursor >= marked.length() && text.startsWith(marked, cursor - marked.length());
            int start = Math.max(from, before ? cursor - marked.length() : cursor), end = Math.min(to, before ? cursor : cursor + marked.length());
            if (end > start) canvas.fill(x + canvas.width(text.substring(from, start), canvas.text), place.y() + 2 * canvas.line, canvas.width(text.substring(start, end), canvas.text), place.height() - 4 * canvas.line, StyleColor.SEARCH_MARKED);
        }
        canvas.text(text.substring(from, to), x, y, canvas.text, StyleColor.SEARCH_TEXT);
        if (isFocused() && (Util.getMillis() - focused) / 300 % 2 == 0) {
            canvas.fill(x + canvas.width(text.substring(from, cursor), canvas.text) - (cursor > from ? canvas.line : 0), y - 2 * canvas.line, canvas.line, canvas.text.capitals() + 4 * canvas.line, StyleColor.SEARCH_TEXT);
        }
    }

    /** Puts the cursor where the mouse is. */
    public void click(Canvas canvas, Canvas.Rect place, int mouseX) {
        String text = getValue();
        int at = Math.min(from, text.length()), x = mouseX - place.x() - canvas.size(9);
        while (at < text.length() && canvas.width(text.substring(from, at + 1), canvas.text) - canvas.width(text.substring(at, at + 1), canvas.text) / 2 <= x) at++;
        moveCursorTo(at, Screen.hasShiftDown());
    }

    /** The cursor is visible at first. */
    @Override
    public void setFocused(boolean focused) {
        super.setFocused(focused);
        this.focused = Util.getMillis();
    }

    /** Only {@link #draw(Canvas, Canvas.Rect, String)} draws it. */
    @Override
    public void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {}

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
