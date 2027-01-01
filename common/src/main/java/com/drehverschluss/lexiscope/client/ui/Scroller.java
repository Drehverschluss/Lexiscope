package com.drehverschluss.lexiscope.client.ui;

import com.drehverschluss.lexiscope.client.style.StyleColor;
import net.minecraft.util.Mth;

/** How far something is scrolled, in lines or in pixels, and the bar beside it. */
public final class Scroller {
    private int at, shown, all;
    private Canvas.Rect bar = new Canvas.Rect(0, 0, 0, 0);

    /** @param shown so much fits @param all so much there is */
    public void fit(int shown, int all) {
        this.shown = shown;
        this.all = all;
        at = Mth.clamp(at, 0, most());
    }

    public int at() {
        return at;
    }

    public int most() {
        return Math.max(0, all - shown);
    }

    public void to(int at) {
        this.at = Mth.clamp(at, 0, most());
    }

    public void by(int by) {
        to(at + by);
    }

    /** Scrolls only as far as needed to see this one. */
    public void show(int one) {
        to(Mth.clamp(at, one - shown + 1, one));
    }

    public void draw(Canvas canvas, Canvas.Rect bar, StyleColor track, StyleColor thumb) {
        this.bar = bar;
        canvas.scrollbar(bar, at, shown, all, track, thumb);
    }

    /** Can the bar be dragged at this pixel. */
    public boolean has(int x, int y) {
        return most() > 0 && bar.has(x, y);
    }

    /** The thumb follows the mouse with its middle. */
    public void dragTo(int y) {
        to(Math.round((y - bar.y()) * all / (float) bar.height() - shown / 2F));
    }
}
