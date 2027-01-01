package com.drehverschluss.lexiscope.client.ui;

import com.drehverschluss.lexiscope.client.style.StyleColor;
import net.minecraft.util.Mth;

/** Entries in several columns with a bar beside them. Only draws the ones that can be seen, so it does not matter how many there are. */
public final class RowList {
    public static final int ROWS = 5;

    public interface Row {
        void draw(int index, Canvas.Rect place);
    }

    public final Scroller scroller = new Scroller();
    private int columns = 3, count;

    public void fit(int columns, int count) {
        this.columns = columns;
        this.count = count;
        scroller.fit(ROWS, Mth.positiveCeilDiv(count, columns));
    }

    public int columns() {
        return columns;
    }

    /** Scrolls until this one can be seen. */
    public void show(int index) {
        if (index >= 0) scroller.show(index / columns);
    }

    public void draw(Canvas canvas, Canvas.Rect area, Row row) {
        int bar = canvas.size(8), gapX = canvas.size(8), gapY = canvas.size(4);
        int width = (area.width() - bar - canvas.size(10) - gapX * (columns - 1)) / columns, height = (area.height() + gapY) / ROWS - gapY;
        // ends above the metal corner
        scroller.draw(canvas, new Canvas.Rect(area.right() - bar, area.y(), bar, ROWS * (height + gapY) - gapY - canvas.size(22)), StyleColor.SCROLLBAR_TRACK, StyleColor.SCROLLBAR_THUMB);
        for (int i = scroller.at() * columns; i < Math.min(count, (scroller.at() + ROWS) * columns); i++) {
            row.draw(i, new Canvas.Rect(area.x() + i % columns * (width + gapX), area.y() + (i / columns - scroller.at()) * (height + gapY), width, height));
        }
    }
}
