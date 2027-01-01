package com.drehverschluss.lexiscope.client.screen;

import com.drehverschluss.lexiscope.client.style.Style;
import com.drehverschluss.lexiscope.client.style.StyleArea;
import com.drehverschluss.lexiscope.client.style.StyleColor;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;

/**
 * Draws one picture of the screen. All places are real pixels of the window, counted from the top left corner of the background, so letters and lines are
 * sharp at every GUI scale.
 */
final class Canvas {
    /** The size of the screen in GUI pixels, the same as Gearscope. */
    static final int WIDTH = 480, HEIGHT = 270;
    private static final String DOTS = "…";
    /** The game puts the line the letters stand on so many units below the place of a text, whatever font it is. */
    private static final int BASELINE = 7;
    /** In place of a width: the width of the whole text, and the text as one line. */
    private static final int WHOLE = -1, LINE = -2;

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
    /** For everything, and for headings, names and large numbers. */
    final Style.Letters text, heading;
    /** How thick lines and borders are. */
    final int line;
    final int mouseX, mouseY;
    final List<Spot> spots = new ArrayList<>();
    private List<Component> tip = List.of();
    /** Written after all boxes, and font by font: changing between them all the time would cost most of the time of a picture. Nothing may lie on top of a text. */
    private final List<Runnable> texts = new ArrayList<>(), headings = new ArrayList<>();

    private record Measured(String text, Style.Letters letters, int width) {}

    /** Measuring and breaking lines takes longer than drawing them, and a picture looks nearly like the one before. */
    private static final Map<Measured, Object> KNOWN = new HashMap<>();
    private static final int MOST_KNOWN = 1000;

    /** Fonts or the language can be others now. */
    static void forgetTexts() {
        KNOWN.clear();
    }

    @SuppressWarnings("unchecked")
    private static <T> T known(String text, Style.Letters letters, int width, Supplier<T> otherwise) {
        Measured key = new Measured(text, letters, width);
        Object known = KNOWN.get(key);
        if (known == null) {
            if (KNOWN.size() >= MOST_KNOWN) KNOWN.clear();
            KNOWN.put(key, known = otherwise.get());
        }
        return (T) known;
    }

    Canvas(GuiGraphics graphics, Font font, Style style, int scale, int left, int top, double mouseX, double mouseY) {
        this.graphics = graphics;
        this.font = font;
        this.style = style;
        this.scale = scale;
        this.left = left;
        this.top = top;
        text = style.fonts(scale).text();
        heading = style.fonts(scale).heading();
        line = Math.max(1, Math.round(scale * 2 / 3F));
        this.mouseX = pixel(mouseX, left, scale);
        this.mouseY = pixel(mouseY, top, scale);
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
        for (List<Runnable> one : List.of(texts, headings)) {
            one.forEach(Runnable::run);
            one.clear();
        }
    }

    void unclip() {
        write();
        graphics.disableScissor();
    }

    void fill(int x, int y, int width, int height, StyleColor color) {
        graphics.fill(x, y, x + width, y + height, style.color(color));
    }

    void box(Rect place, StyleColor fill, StyleColor border) {
        fill(place.x, place.y, place.width, line, border);
        fill(place.x, place.bottom() - line, place.width, line, border);
        fill(place.x, place.y + line, line, place.height - 2 * line, border);
        fill(place.right() - line, place.y + line, line, place.height - 2 * line, border);
        fill(place.x + line, place.y + line, place.width - 2 * line, place.height - 2 * line, fill);
    }

    /** A track with a thumb, both only if there is more than fits. */
    void scrollbar(Rect place, int position, int shown, int all, StyleColor track, StyleColor thumb) {
        if (all <= shown) return;
        fill(place.x, place.y, place.width, place.height, track);
        int height = Math.max(size(12), place.height * shown / all);
        fill(place.x, place.y + (place.height - height) * position / (all - shown), place.width, height, thumb);
    }

    // ------------------------------------------------------------ text

    private static FormattedText in(Style.Letters letters, String text) {
        return FormattedText.of(text, net.minecraft.network.chat.Style.EMPTY.withFont(letters.font()));
    }

    /** Without the empty column behind the last letter it would be one dot less. Fractions of a unit are whole pixels here, so they count. */
    int width(String text, Style.Letters letters) {
        return known(text, letters, WHOLE, () -> Math.round(font.getSplitter().stringWidth(in(letters, text)) * letters.pixels()));
    }

    /** @param y the upper edge of the capital letters */
    void text(String text, int x, int y, Style.Letters letters, StyleColor color) {
        draw(known(text, letters, LINE, () -> Language.getInstance().getVisualOrder(in(letters, text))), x, y, letters, color);
    }

    private void draw(FormattedCharSequence text, int x, int y, Style.Letters letters, StyleColor color) {
        (letters == heading ? headings : texts).add(() -> {
            graphics.pose().pushPose();
            graphics.pose().translate(x, y + letters.capitals() - BASELINE * letters.pixels(), 0);
            graphics.pose().scale(letters.pixels(), letters.pixels(), 1);
            graphics.drawString(font, text, 0, 0, style.color(color), false);
            graphics.pose().popPose();
        });
    }

    void textRight(String text, int right, int y, Style.Letters letters, StyleColor color) {
        text(text, right - width(text, letters) + line, y, letters, color);
    }

    /** Centered around {@code middle}. The last column of a letter is empty, so it does not count. */
    void textMiddle(String text, int middle, int y, Style.Letters letters, StyleColor color) {
        text(text, middle - (width(text, letters) - line) / 2, y, letters, color);
    }

    /** Centered in both directions. */
    void textIn(String text, Rect place, StyleColor color) {
        textMiddle(text, place.x + place.width / 2, place.y + (place.height - this.text.capitals()) / 2, this.text, color);
    }

    boolean fits(String text, int width, Style.Letters letters) {
        return width(text, letters) - line <= width;
    }

    /** Shortened with dots if it is too wide. */
    String fit(String text, int width, Style.Letters letters) {
        if (fits(text, width, letters)) return text;
        int room = Math.max(0, (width + line - width(DOTS, letters)) / letters.pixels());
        return font.getSplitter().plainHeadByWidth(text, room, net.minecraft.network.chat.Style.EMPTY.withFont(letters.font())).stripTrailing() + DOTS; // few names are too long
    }

    /** The size of headings if the text fits in it, otherwise the one of text. */
    Style.Letters largest(String text, int width) {
        return fits(text, width, heading) ? heading : this.text;
    }

    /** From one line of a text to the next. */
    int lineHeight(Style.Letters letters) {
        return Math.max(letters == text ? size(24) : 0, Math.round(letters.capitals() * 1.4F));
    }

    /** Writes the text in as many lines as it needs. @return the place below it */
    int paragraph(String text, int x, int y, int width, Style.Letters letters, StyleColor color) {
        for (FormattedCharSequence one : known(text, letters, width, () -> font.split(in(letters, text), width / letters.pixels()))) {
            draw(one, x, y, letters, color);
            y += lineHeight(letters);
        }
        return y;
    }
}
