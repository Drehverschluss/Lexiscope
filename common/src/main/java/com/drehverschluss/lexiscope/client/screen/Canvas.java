package com.drehverschluss.lexiscope.client.screen;

import com.drehverschluss.lexiscope.client.style.Style;
import com.drehverschluss.lexiscope.client.style.StyleArea;
import com.drehverschluss.lexiscope.client.style.StyleColor;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;

/**
 * Draws one picture of the screen. All places are real pixels of the window, counted from the top left corner of the background, so letters and lines are
 * sharp at every GUI scale: a dot of the font always covers a whole number of pixels.
 */
final class Canvas {
    /** The size of the screen in GUI pixels, the same as Gearscope. */
    static final int WIDTH = 480, HEIGHT = 270;
    private static final String DOTS = "…";

    record Rect(int x, int y, int width, int height) {
        int right() {
            return x + width;
        }

        int bottom() {
            return y + height;
        }

        boolean has(double px, double py) {
            return px >= x && py >= y && px < x + width && py < y + height;
        }
    }

    /** Something that can be clicked. */
    record Spot(Rect place, Runnable action) {}

    final GuiGraphics graphics;
    final Font font;
    final Style style;
    /** Pixels per GUI pixel, and the corner of the background in GUI pixels. */
    final int scale, left, top;
    /** Pixels per dot of the font: for lists and text, for headings, for the name of the boss. */
    final int small, medium, large;
    final int mouseX, mouseY;
    final List<Spot> spots = new ArrayList<>();
    private List<Component> tip = List.of();
    /** Written after all boxes: changing between boxes and letters all the time would cost most of the time of a picture. Nothing may lie on top of a text. */
    private final List<Runnable> texts = new ArrayList<>();

    Canvas(GuiGraphics graphics, Font font, Style style, int scale, int left, int top, double mouseX, double mouseY) {
        this.graphics = graphics;
        this.font = font;
        this.style = style;
        this.scale = scale;
        this.left = left;
        this.top = top;
        small = small(scale);
        medium = Math.max(small + 1, scale); // headings stay larger than the text also at GUI scale 2
        large = Math.max(medium, Math.round(scale * 4 / 3F));
        this.mouseX = pixel(mouseX, left, scale);
        this.mouseY = pixel(mouseY, top, scale);
    }

    /** Two thirds of the normal size at GUI scale 3, three quarters at 4. A single pixel per dot could not be read, so GUI scale 2 stays at the normal size. */
    static int small(int scale) {
        return Math.min(scale, Math.max(2, Mth.ceil(scale * 2 / 3F)));
    }

    /** The middle of the GUI pixel the mouse is in, the same for drawing and for clicks. */
    static int pixel(double mouse, int corner, int scale) {
        return (Mth.floor(mouse) - corner) * scale + scale / 2;
    }

    // ------------------------------------------------------------ places

    /** Converts a length in the background picture to pixels. */
    int size(double length) {
        return (int) Math.round(length * WIDTH * scale / style.width());
    }

    Rect area(StyleArea area) {
        Style.Box box = style.area(area);
        int x = size(box.x()), y = size(box.y());
        return new Rect(x, y, size(box.x() + box.width()) - x, size(box.y() + box.height()) - y);
    }

    boolean isOver(Rect place) {
        return place.has(mouseX, mouseY);
    }

    void spot(Rect place, Runnable action) {
        spots.add(new Spot(place, action));
    }

    /** The hover text if the mouse is there. */
    void tip(Rect place, List<Component> lines) {
        if (isOver(place) && !lines.isEmpty()) tip = lines;
    }

    List<Component> tip() {
        return tip;
    }

    // ------------------------------------------------------------ drawing

    void begin() {
        graphics.pose().pushPose();
        graphics.pose().translate(left, top, 0);
        graphics.pose().scale(1F / scale, 1F / scale, 1);
    }

    void end() {
        write();
        graphics.pose().popPose();
    }

    /** Only draws inside of the place until {@link #unclip}. */
    void clip(Rect place) {
        write();
        graphics.enableScissor(left + Math.floorDiv(place.x, scale), top + Math.floorDiv(place.y, scale), left + Mth.positiveCeilDiv(place.right(), scale), top + Mth.positiveCeilDiv(place.bottom(), scale));
    }

    private void write() {
        texts.forEach(Runnable::run);
        texts.clear();
    }

    void unclip() {
        write();
        graphics.disableScissor();
    }

    void fill(int x, int y, int width, int height, StyleColor color) {
        graphics.fill(x, y, x + width, y + height, style.color(color));
    }

    /** A box whose border is as thick as the dots of the small font. */
    void box(Rect place, StyleColor fill, StyleColor border) {
        fill(place.x, place.y, place.width, small, border);
        fill(place.x, place.bottom() - small, place.width, small, border);
        fill(place.x, place.y + small, small, place.height - 2 * small, border);
        fill(place.right() - small, place.y + small, small, place.height - 2 * small, border);
        fill(place.x + small, place.y + small, place.width - 2 * small, place.height - 2 * small, fill);
    }

    /** A track with a thumb, both only if there is more than fits. */
    void scrollbar(Rect place, int position, int shown, int all, StyleColor track, StyleColor thumb) {
        if (all <= shown) return;
        fill(place.x, place.y, place.width, place.height, track);
        int height = Math.max(4 * small, place.height * shown / all);
        fill(place.x, place.y + (place.height - height) * position / (all - shown), place.width, height, thumb);
    }

    // ------------------------------------------------------------ text

    int width(String text, int dot) {
        return font.width(text) * dot;
    }

    /** The height of capital letters. */
    static int capitals(int dot) {
        return 7 * dot;
    }

    void text(String text, int x, int y, int dot, StyleColor color) {
        draw(() -> graphics.drawString(font, text, 0, 0, style.color(color), false), x, y, dot);
    }

    private void draw(Runnable text, int x, int y, int dot) {
        texts.add(() -> {
            graphics.pose().pushPose();
            graphics.pose().translate(x, y, 0);
            graphics.pose().scale(dot, dot, 1);
            text.run();
            graphics.pose().popPose();
        });
    }

    void textRight(String text, int right, int y, int dot, StyleColor color) {
        text(text, right - width(text, dot) + dot, y, dot, color);
    }

    /** Centered around {@code middle}. The last column of a letter is empty, so it does not count. */
    void textMiddle(String text, int middle, int y, int dot, StyleColor color) {
        text(text, middle - (width(text, dot) - dot) / 2, y, dot, color);
    }

    /** Centered in both directions. */
    void textIn(String text, Rect place, int dot, StyleColor color) {
        textMiddle(text, place.x + place.width / 2, place.y + (place.height - capitals(dot)) / 2, dot, color);
    }

    /** Shortened with dots if it is too wide. */
    String fit(String text, int width, int dot) {
        if (width(text, dot) - dot <= width) return text;
        return font.plainSubstrByWidth(text, Math.max(0, width / dot - font.width(DOTS))).stripTrailing() + DOTS;
    }

    /** The largest of the three sizes, up to {@code dot}, in which the text fits. */
    int largest(String text, int width, int dot) {
        for (int size : new int[] {large, medium, small}) if (size <= dot && width(text, size) - size <= width) return size;
        return small;
    }

    /** From one line of a text to the next. Where the small font is smaller than the normal one there is room for a little air. */
    int line() {
        return small < scale ? Math.max(10 * small, size(24)) : 10 * small;
    }

    /** Writes the text in as many lines as it needs. @return the place below it */
    int paragraph(String text, int x, int y, int width, int dot, StyleColor color) {
        for (FormattedCharSequence line : font.split(FormattedText.of(text), width / dot)) {
            draw(() -> graphics.drawString(font, line, 0, 0, style.color(color), false), x, y, dot);
            y += dot == small ? line() : 10 * dot;
        }
        return y;
    }
}
