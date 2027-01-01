package com.drehverschluss.lexiscope.client.ui;

import java.util.List;
import java.util.function.IntConsumer;

/** Buttons side by side, one of them is chosen. As many as somebody wants. */
public final class Segments {
    private Segments() {}

    private static int pad(Canvas canvas) {
        return 2 * canvas.size(12);
    }

    public static int width(Canvas canvas, List<String> names) {
        return names.stream().mapToInt(name -> canvas.width(name, canvas.text) + pad(canvas) + canvas.size(5)).sum() - canvas.size(5);
    }

    public static void draw(Canvas canvas, int x, int y, int height, List<String> names, int chosen, IntConsumer choose) {
        for (int i = 0; i < names.size(); i++) {
            int one = i;
            Canvas.Rect place = new Canvas.Rect(x, y, canvas.width(names.get(i), canvas.text) + pad(canvas), height);
            canvas.button(place, names.get(i), i == chosen);
            if (i != chosen) canvas.spot(place, () -> choose.accept(one));
            x += place.width() + canvas.size(5);
        }
    }
}
