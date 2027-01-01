package com.drehverschluss.lexiscope.client.ui;

import com.drehverschluss.lexiscope.client.style.StyleColor;
import java.util.List;
import net.minecraft.util.Mth;

/** A heading and buttons below each other. If there are too many, the mouse wheel moves them. */
public final class ButtonColumn {
    private static final int MOST = 9;

    /** What is in a button. */
    public interface Content {
        void draw(Canvas.Rect place, StyleColor color);
    }

    public record Button(boolean isChosen, Runnable choose, Content content) {}

    private int first, count;
    private Canvas.Rect area = new Canvas.Rect(0, 0, 0, 0);

    /** @param most how wide the buttons are if the area is not narrower @param tallest no button is taller, more buttons get smaller */
    public void draw(Canvas canvas, Canvas.Rect area, String head, List<Button> buttons, int most, int tallest) {
        this.area = area;
        count = buttons.size();
        int width = Math.min(most, area.width()), middle = area.x() + area.width() / 2, from = area.y() + canvas.size(23);
        canvas.textMiddle(canvas.fit(head, area.width(), canvas.text), middle, from - canvas.text.capitals() - canvas.size(5), canvas.text, StyleColor.PANEL_HEAD);
        int gap = canvas.size(4), shown = Math.min(count, MOST);
        by(0);
        int height = Math.min((area.bottom() - from + gap) / Math.max(1, shown) - gap, tallest);
        for (int i = 0; i < shown; i++) {
            Button one = buttons.get(first + i);
            Canvas.Rect place = new Canvas.Rect(middle - width / 2, from + i * (height + gap), width, height);
            canvas.buttonBox(place, one.isChosen);
            canvas.spot(place, one.choose);
            one.content.draw(place, one.isChosen ? StyleColor.SELECTED_TEXT : StyleColor.BUTTON_TEXT);
        }
    }

    public boolean has(int x, int y) {
        return area.has(x, y);
    }

    public void by(int by) {
        first = Mth.clamp(first + by, 0, Math.max(0, count - MOST));
    }
}
