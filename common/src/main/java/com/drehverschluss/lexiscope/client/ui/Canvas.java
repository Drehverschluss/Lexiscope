package com.drehverschluss.lexiscope.client.ui;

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
import net.minecraft.client.renderer.RenderType;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;

/**
 * Draws one picture of the screen. All places are real pixels of the window, counted from the top left corner of the background, so letters and lines are
 * sharp at every GUI scale.
 */
public final class Canvas {
    /** The size of the screen in GUI pixels, the same as Gearscope. */
    public static final int WIDTH = 480, HEIGHT = 270;
    private static final String DOTS = "…";
    /** The game puts the line the letters stand on so many units below the place of a text, whatever font it is. */
    private static final int BASELINE = 7;
    /** In place of a width: the width of the whole text, and the text as one line. */
    private static final int WHOLE = -1, LINE = -2;
    /** Letters of fewer pixels than this are not used for anything but the smallest GUI scale. */
    private static final int LEAST = 10;

    public record Rect(int x, int y, int width, int height) {
        public int right() {
            return x + width;
        }

        public int bottom() {
            return y + height;
        }

        public boolean has(double px, double py) {
            return px >= x && py >= y && px < x + width && py < y + height;
        }
    }

    /** Something that can be clicked. */
    public record Spot(Rect place, Runnable action) {}

    public final GuiGraphics graphics;
    public final Font font;
    public final Style style;
    /** Pixels per GUI pixel, and the corner of the background in GUI pixels. */
    public final int scale, left, top;
    /** For everything, for headings, names and large numbers, and for what stands below something else. */
    public final Style.Letters text, heading, small;
    /** How thick lines and borders are. */
    public final int line;
    public final int mouseX, mouseY;
    public final List<Spot> spots = new ArrayList<>();
    private List<Component> tip = List.of();
    private ItemStack tipItem = ItemStack.EMPTY;
    private ItemStack picked = ItemStack.EMPTY;
    private final SlotPainter slots;
    /** Written after all boxes, and font by font: changing between them all the time would cost most of the time of a picture. Nothing may lie on top of a text. */
    private final List<Runnable> texts = new ArrayList<>(), headings = new ArrayList<>(), smalls = new ArrayList<>();

    private record Measured(String text, Style.Letters letters, int width) {}

    /** Measuring and breaking lines takes longer than drawing them, and a picture looks nearly like the one before. */
    private static final Map<Measured, Object> KNOWN = new HashMap<>();
    private static final int MOST_KNOWN = 1000;

    /** Fonts or the language can be others now. */
    public static void forgetTexts() {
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

    public Canvas(GuiGraphics graphics, Font font, Style style, int scale, int left, int top, double mouseX, double mouseY, SlotPainter slots) {
        this.slots = slots;
        this.graphics = graphics;
        this.font = font;
        this.style = style;
        this.scale = scale;
        this.left = left;
        this.top = top;
        text = style.fonts(scale).text();
        heading = style.fonts(scale).heading();
        // One step smaller, if that is still easy to read.
        Style.Letters smaller = style.fonts(Math.max(1, scale - 1)).text();
        small = smaller.capitals() >= LEAST ? smaller : text;
        line = Math.max(1, Math.round(scale * 2 / 3F));
        this.mouseX = pixel(mouseX, left, scale);
        this.mouseY = pixel(mouseY, top, scale);
    }

    /** The middle of the GUI pixel the mouse is in, the same for drawing and for clicks. */
    public static int pixel(double mouse, int corner, int scale) {
        return (Mth.floor(mouse) - corner) * scale + scale / 2;
    }

    // ------------------------------------------------------------ places

    /** Converts a length in the background picture to pixels. */
    public int size(double length) {
        return (int) Math.round(length * WIDTH * scale / style.width());
    }

    public Rect area(StyleArea area) {
        Style.Box box = style.area(area);
        int x = size(box.x()), y = size(box.y());
        return new Rect(x, y, size(box.x() + box.width()) - x, size(box.y() + box.height()) - y);
    }

    public boolean isOver(Rect place) {
        return place.has(mouseX, mouseY);
    }

    public void spot(Rect place, Runnable action) {
        spots.add(new Spot(place, action));
    }

    /** The hover text if the mouse is there. */
    public void tip(Rect place, List<Component> lines) {
        if (isOver(place) && !lines.isEmpty()) tip = lines;
    }

    public List<Component> tip() {
        return tip;
    }

    /** The real hover text of an item if the mouse is there. */
    public void tip(Rect place, ItemStack item) {
        if (isOver(place) && !item.isEmpty()) tipItem = item;
    }

    public ItemStack tipItem() {
        return tipItem;
    }

    /** The item itself if the mouse is there: a click means this item and not the line it is in. */
    public void pick(Rect place, ItemStack item) {
        if (isOver(place) && !item.isEmpty()) picked = item;
    }

    public ItemStack picked() {
        return picked;
    }

    // ------------------------------------------------------------ drawing

    public void begin() {
        graphics.pose().pushPose();
        graphics.pose().translate(left, top, 0);
        graphics.pose().scale(1F / scale, 1F / scale, 1);
    }

    public void end() {
        write();
        graphics.pose().popPose();
    }

    /** Only draws inside of the place until {@link #unclip}. */
    public void clip(Rect place) {
        write();
        graphics.enableScissor(left + Math.floorDiv(place.x, scale), top + Math.floorDiv(place.y, scale), left + Mth.positiveCeilDiv(place.right(), scale), top + Mth.positiveCeilDiv(place.bottom(), scale));
    }

    private void write() {
        for (List<Runnable> one : List.of(texts, headings, smalls)) {
            one.forEach(Runnable::run);
            one.clear();
        }
    }

    public void unclip() {
        write();
        graphics.disableScissor();
    }

    public void fill(int x, int y, int width, int height, StyleColor color) {
        graphics.fill(x, y, x + width, y + height, style.color(color));
    }

    public void box(Rect place, StyleColor fill, StyleColor border) {
        fill(place.x, place.y, place.width, line, border);
        fill(place.x, place.bottom() - line, place.width, line, border);
        fill(place.x, place.y + line, line, place.height - 2 * line, border);
        fill(place.right() - line, place.y + line, line, place.height - 2 * line, border);
        fill(place.x + line, place.y + line, place.width - 2 * line, place.height - 2 * line, fill);
    }

    /** Pixels for each of the 16 dots of an item in a line of text, always whole ones. */
    public int itemDot() {
        return Math.max(1, Math.round(size(32) / 16F));
    }

    /** A button with a text in it. The screen does the clicks. */
    public void button(Rect place, String text, boolean isSelected) {
        buttonBox(place, isSelected);
        textIn(text, place, isSelected ? StyleColor.SELECTED_TEXT : StyleColor.BUTTON_TEXT);
    }

    public void buttonBox(Rect place, boolean isSelected) {
        box(place, isSelected ? StyleColor.SELECTED_FILL : isOver(place) ? StyleColor.BUTTON_HOVER_FILL : StyleColor.BUTTON_FILL, isSelected ? StyleColor.SELECTED_BORDER : StyleColor.BUTTON_BORDER);
    }

    /**
     * An item like a picture, in the middle of the place. Not with {@code renderFakeItem}: mods like RarityCore color the background of everything that is drawn with
     * it, and this is no slot.
     *
     * @param size pixels for each of its 16 dots
     */
    public void icon(ItemStack item, Rect place, float size) {
        draw(item, place, size, () -> graphics.renderItem(item, 0, 0));
    }

    /** Lets the item that was just drawn there look pale. Only the item: like for recipes nobody has the items for, the game draws it where something is in front. */
    public void veil(Rect place, StyleColor color) {
        graphics.fill(RenderType.guiGhostRecipeOverlay(), place.x, place.y, place.right(), place.bottom(), style.color(color));
    }

    /** An item like in a slot of the inventory, so that other mods can add what they always add there. Only for what looks like a slot. */
    public void item(ItemStack item, Rect place, int size) {
        draw(item, place, size, () -> slots.draw(graphics, item));
    }

    private void draw(ItemStack item, Rect place, float size, Runnable picture) {
        if (item.isEmpty()) return;
        graphics.pose().pushPose();
        graphics.pose().translate(place.x + (place.width - 16 * size) / 2, place.y + (place.height - 16 * size) / 2, 0);
        graphics.pose().scale(size, size, 1);
        picture.run();
        graphics.pose().popPose();
    }

    /** A track with a thumb, both only if there is more than fits. */
    public void scrollbar(Rect place, int position, int shown, int all, StyleColor track, StyleColor thumb) {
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
    public int width(String text, Style.Letters letters) {
        return known(text, letters, WHOLE, () -> Math.round(font.getSplitter().stringWidth(in(letters, text)) * letters.pixels()));
    }

    /** @param y the upper edge of the capital letters */
    public void text(String text, int x, int y, Style.Letters letters, StyleColor color) {
        draw(known(text, letters, LINE, () -> Language.getInstance().getVisualOrder(in(letters, text))), x, y, letters, color);
    }

    private void draw(FormattedCharSequence text, int x, int y, Style.Letters letters, StyleColor color) {
        (letters == heading ? headings : letters == this.text ? texts : smalls).add(() -> {
            graphics.pose().pushPose();
            graphics.pose().translate(x, y + letters.capitals() - BASELINE * letters.pixels(), 0);
            graphics.pose().scale(letters.pixels(), letters.pixels(), 1);
            graphics.drawString(font, text, 0, 0, style.color(color), false);
            graphics.pose().popPose();
        });
    }

    public void textRight(String text, int right, int y, Style.Letters letters, StyleColor color) {
        text(text, right - width(text, letters) + line, y, letters, color);
    }

    /** Centered around {@code middle}. The last column of a letter is empty, so it does not count. */
    public void textMiddle(String text, int middle, int y, Style.Letters letters, StyleColor color) {
        text(text, middle - (width(text, letters) - line) / 2, y, letters, color);
    }

    /** Centered in both directions. */
    public void textIn(String text, Rect place, StyleColor color) {
        textIn(text, place, this.text, color);
    }

    public void textIn(String text, Rect place, Style.Letters letters, StyleColor color) {
        textMiddle(text, place.x + place.width / 2, place.y + (place.height - letters.capitals()) / 2, letters, color);
    }

    /** Centered around the middle of a narrow place: in small letters if it is too wide, and if that is not enough in several lines. */
    public void noteIn(String text, int x, int y, int width, StyleColor color) {
        Style.Letters letters = fits(text, width, this.text) ? this.text : small;
        if (fits(text, width, letters)) {
            textMiddle(text, x + width / 2, y, letters, color);
            return;
        }
        for (String line : known(text, letters, width, () -> font.getSplitter().splitLines(in(letters, text), width / letters.pixels(), net.minecraft.network.chat.Style.EMPTY).stream().map(FormattedText::getString).toList())) {
            textMiddle(line, x + width / 2, y, letters, color);
            y += Math.round(letters.capitals() * 1.5F);
        }
    }

    public boolean fits(String text, int width, Style.Letters letters) {
        return width(text, letters) - line <= width;
    }

    /** Shortened with dots if it is too wide. */
    public String fit(String text, int width, Style.Letters letters) {
        if (fits(text, width, letters)) return text;
        int room = Math.max(0, (width + line - width(DOTS, letters)) / letters.pixels());
        return font.getSplitter().plainHeadByWidth(text, room, net.minecraft.network.chat.Style.EMPTY.withFont(letters.font())).stripTrailing() + DOTS; // few names are too long
    }

    /** The size of headings if the text fits in it, otherwise the one of text. */
    public Style.Letters largest(String text, int width) {
        return fits(text, width, heading) ? heading : this.text;
    }

    /** From one line of a text to the next. */
    public int lineHeight(Style.Letters letters) {
        return Math.max(letters == text ? size(24) : 0, Math.round(letters.capitals() * 1.4F));
    }

    /** At most so many lines, in the middle of the height of a place. */
    public void linesIn(String text, Rect place, int most, StyleColor color) {
        List<FormattedCharSequence> lines = known(text, this.text, place.width, () -> font.split(in(this.text, text), place.width / this.text.pixels()));
        if (lines.size() > most) {
            text(fit(text, place.width, this.text), place.x, place.y + (place.height - this.text.capitals()) / 2, this.text, color);
            return;
        }
        int step = Math.round(this.text.capitals() * 1.4F), y = place.y + (place.height - this.text.capitals() - step * (lines.size() - 1)) / 2;
        for (FormattedCharSequence one : lines) {
            draw(one, place.x, y, this.text, color);
            y += step;
        }
    }

    /** The gap between a name and the small line below it. Where that one is not really smaller, both need more room to stay apart. */
    private int lineGap() {
        return small == text ? size(6) : size(5);
    }

    /** From the upper edge of a name to the lower edge of the small line below it. */
    public int twoLines() {
        return text.capitals() + lineGap() + small.capitals();
    }

    /** The least height of an entry with two lines and a border below it. */
    public int twoLineHeight() {
        return twoLines() + line + (small == text ? 2 * size(6) : size(4));
    }

    /** Writes the text in as many lines as it needs. @return the place below it */
    public int paragraph(String text, int x, int y, int width, Style.Letters letters, StyleColor color) {
        for (FormattedCharSequence one : known(text, letters, width, () -> font.split(in(letters, text), width / letters.pixels()))) {
            draw(one, x, y, letters, color);
            y += lineHeight(letters);
        }
        return y;
    }
}
