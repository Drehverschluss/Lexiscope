package com.drehverschluss.lexiscope.client.ui;

import com.drehverschluss.lexiscope.client.style.StyleColor;
import java.util.List;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;

/** Many items side by side, like in an inventory, with as many rows as needed. Only draws the ones that can be seen. */
public final class ItemGrid {
    public final Scroller scroller = new Scroller();

    /**
     * @param cell width and height of a cell
     * @param dot pixels for each of the 16 dots of an item
     * @return the number of the item below the mouse, or -1
     */
    public int draw(Canvas canvas, Canvas.Rect place, int cell, int dot, List<ItemStack> items) {
        int bar = canvas.size(8), line = canvas.line, room = place.width() - bar - canvas.size(10) - line;
        int columns = Math.max(1, room / cell), rows = Math.max(1, (place.height() - line) / cell), hovered = -1;
        scroller.fit(rows, Mth.positiveCeilDiv(items.size(), columns));
        scroller.draw(canvas, new Canvas.Rect(place.right() - bar, place.y(), bar, rows * cell + line), StyleColor.SCROLLBAR_TRACK, StyleColor.SCROLLBAR_THUMB);
        int first = scroller.at() * columns;
        for (int i = first; i < Math.min(items.size(), first + rows * columns); i++) {
            int x = place.x() + (i - first) % columns * cell, y = place.y() + (i - first) / columns * cell;
            // Neighbors share their border.
            Canvas.Rect box = new Canvas.Rect(x, y, cell + line, cell + line), inside = new Canvas.Rect(x, y, cell, cell);
            boolean isOver = canvas.isOver(inside);
            canvas.box(box, isOver ? StyleColor.GRID_HOVER_FILL : StyleColor.GRID_FILL, StyleColor.GRID_BORDER);
            canvas.item(items.get(i), box, dot);
            canvas.tip(inside, items.get(i));
            canvas.pick(inside, items.get(i));
            if (isOver) hovered = i;
        }
        return hovered;
    }
}
