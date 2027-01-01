package com.drehverschluss.lexiscope.client.screen;

import com.drehverschluss.lexiscope.client.ScreenTexts;
import com.drehverschluss.lexiscope.client.style.StyleColor;
import com.drehverschluss.lexiscope.client.ui.Canvas;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;

/** The rows of "Chance per kill" that have no place on the page any more. */
final class RowsPanel extends Panel {
    private static final int COLUMNS = 2;

    /** @param click null if there is nothing behind it */
    record Line(ItemStack icon, String name, String value, List<Component> hover, @Nullable Runnable click) {}

    private final List<Line> lines;

    RowsPanel(String key, List<Line> lines) {
        super(key);
        this.lines = lines;
    }

    @Override
    void draw(Canvas canvas, Canvas.Rect head, Canvas.Rect body, Canvas.Rect foot) {
        title(canvas, head, ScreenTexts.text("drops.more_rows"), "", head.right());
        int bar = canvas.size(8), gap = canvas.size(8), height = canvas.size(50), width = (body.width() - bar - canvas.size(10) - (COLUMNS - 1) * gap) / COLUMNS, rows = (body.height() + gap) / (height + gap);
        scroller.fit(rows, Mth.positiveCeilDiv(lines.size(), COLUMNS));
        scroller.draw(canvas, new Canvas.Rect(body.right() - bar, body.y(), bar, rows * (height + gap) - gap), StyleColor.SCROLLBAR_TRACK, StyleColor.SCROLLBAR_THUMB);
        int first = scroller.at() * COLUMNS;
        for (int i = first; i < Math.min(lines.size(), first + rows * COLUMNS); i++) {
            Line line = lines.get(i);
            Canvas.Rect place = new Canvas.Rect(body.x() + (i - first) % COLUMNS * (width + gap), body.y() + (i - first) / COLUMNS * (height + gap), width, height);
            canvas.box(place, line.click != null && canvas.isOver(place) ? StyleColor.GRID_HOVER_FILL : StyleColor.GRID_FILL, StyleColor.GRID_BORDER);
            int dot = canvas.itemDot(), icon = 16 * dot, pad = canvas.size(10), y = place.y() + (height - canvas.text.capitals()) / 2, end = place.right() - pad - canvas.width(line.value, canvas.text);
            if (!line.icon.isEmpty()) canvas.icon(line.icon, new Canvas.Rect(place.x() + pad, place.y(), icon, height), dot);
            canvas.textRight(line.value, place.right() - pad, y, canvas.text, StyleColor.GRID_TEXT);
            canvas.text(canvas.fit(line.name, end - pad - place.x() - 2 * pad - icon, canvas.text), place.x() + 2 * pad + icon, y, canvas.text, StyleColor.GRID_TEXT);
            canvas.tip(place, line.hover);
            if (line.click != null) canvas.spot(place, line.click);
        }
    }
}
