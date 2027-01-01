package com.drehverschluss.lexiscope.client.screen;

import com.drehverschluss.lexiscope.client.ScreenTexts;
import com.drehverschluss.lexiscope.client.style.StyleColor;
import com.drehverschluss.lexiscope.client.ui.Canvas;
import com.drehverschluss.lexiscope.client.ui.ItemGrid;
import com.drehverschluss.lexiscope.network.DropItems.Entry;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.DoubleFunction;
import java.util.function.Supplier;
import net.minecraft.world.item.ItemStack;

/** All items of a row side by side. The chance of the one below the mouse stands in the last line, its hover text stays the one of the game. */
final class ItemsPanel extends Panel {
    /** @param filters names of buttons */
    record Content(List<Entry> items, List<String> filters) {}

    private final String title, note;
    private final Supplier<Optional<Content>> content;
    private final DoubleFunction<String> text;
    private final String unknown;
    private final ItemGrid grid = new ItemGrid();
    /** -1 for everything. */
    private int filter = -1;
    private List<Entry> from = List.of();
    private List<Entry> shown = List.of();
    private List<ItemStack> items = List.of();

    /** @param text writes a chance @param unknown in place of one @param content empty until the server has answered */
    ItemsPanel(String key, String title, String note, DoubleFunction<String> text, String unknown, Supplier<Optional<Content>> content) {
        super(key);
        this.title = title;
        this.note = note;
        this.text = text;
        this.unknown = unknown;
        this.content = content;
        scroller = grid.scroller;
    }

    private void choose(int filter, List<Entry> all) {
        this.filter = filter;
        from = all;
        shown = filter < 0 ? all : all.stream().filter(entry -> (entry.filters() & 1 << filter) != 0).toList();
        items = shown.stream().map(Entry::item).toList();
        scroller.to(0);
    }

    @Override
    void draw(Canvas canvas, Canvas.Rect head, Canvas.Rect body, Canvas.Rect foot) {
        Optional<Content> known = content.get();
        if (known.isEmpty()) {
            title(canvas, head, title, note, head.right());
            canvas.textIn(ScreenTexts.text("waiting"), body, StyleColor.LEATHER_NOTE);
            return;
        }
        List<Entry> all = known.get().items;
        if (from != all) choose(filter, all);
        title(canvas, head, title, note, buttons(canvas, head, known.get()));
        int over = grid.draw(canvas, body, canvas.size(43), canvas.itemDot(), items);
        String left = over < 0 ? ScreenTexts.recipeKeys() : shown.get(over).chance().map(chance -> ScreenTexts.text("drops.chance_of", name(shown.get(over).item()), text.apply(chance)))
                .orElse(unknown);
        foot(canvas, foot, left, over < 0 ? StyleColor.LEATHER_NOTE : StyleColor.LEATHER_HEAD, shown.size() == 1 ? "" : ScreenTexts.text("drops.items", shown.size()));
    }

    /** At the right end, "All" first and then as many as fit. @return where they begin */
    private int buttons(Canvas canvas, Canvas.Rect head, Content content) {
        if (content.filters.isEmpty()) return head.right();
        List<String> names = new ArrayList<>(List.of(ScreenTexts.text("filter.all")));
        content.filters.forEach(filter -> names.add(ScreenTexts.words(filter)));
        int gap = canvas.size(8), pad = canvas.size(22), all = 0, count = 0;
        while (count < names.size() && all + canvas.width(names.get(count), canvas.text) + pad <= head.width()) all += canvas.width(names.get(count++), canvas.text) + pad + gap;
        int x = head.right() - all + gap, left = x - gap;
        for (int i = 0; i < count; i++) {
            int one = i - 1, width = canvas.width(names.get(i), canvas.text) + pad;
            Canvas.Rect place = new Canvas.Rect(x, head.y(), width, head.height());
            canvas.button(place, names.get(i), filter == one);
            canvas.spot(place, () -> choose(one, content.items));
            x += width + gap;
        }
        return left;
    }
}
