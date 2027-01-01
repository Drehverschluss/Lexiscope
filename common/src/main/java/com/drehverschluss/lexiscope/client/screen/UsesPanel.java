package com.drehverschluss.lexiscope.client.screen;

import com.drehverschluss.lexiscope.client.ScreenTexts;
import com.drehverschluss.lexiscope.client.style.StyleColor;
import com.drehverschluss.lexiscope.client.ui.Canvas;
import com.drehverschluss.lexiscope.network.DropItems;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;

/** What can be made of one item, each with its name. */
final class UsesPanel extends Panel {
    private static final int COLUMNS = 3;

    private final ItemStack item;
    private final boolean trims;
    private final Supplier<Optional<DropItems>> uses;

    /** @param trims it is a template that decorates armor */
    UsesPanel(String key, ItemStack item, boolean trims, Supplier<Optional<DropItems>> uses) {
        super(key);
        this.item = item;
        this.trims = trims;
        this.uses = uses;
    }

    @Override
    void draw(Canvas canvas, Canvas.Rect head, Canvas.Rect body, Canvas.Rect foot) {
        String name = name(item);
        Optional<DropItems> known = uses.get();
        List<ItemStack> made = known.stream().flatMap(one -> one.items().stream()).map(DropItems.Entry::item).toList();
        title(canvas, head, name, made.isEmpty() ? "" : ScreenTexts.text("drops.used_to_make"), head.right());
        if (known.isEmpty() || made.isEmpty()) canvas.textIn(ScreenTexts.text(known.isEmpty() ? "waiting" : trims ? "drops.trims" : "drops.makes_nothing"), body, StyleColor.LEATHER_NOTE);

        int bar = canvas.size(8), gap = canvas.size(8), height = canvas.size(50), width = (body.width() - bar - canvas.size(10) - (COLUMNS - 1) * gap) / COLUMNS, rows = (body.height() + gap) / (height + gap);
        scroller.fit(rows, Mth.positiveCeilDiv(made.size(), COLUMNS));
        scroller.draw(canvas, new Canvas.Rect(body.right() - bar, body.y(), bar, rows * (height + gap) - gap), StyleColor.SCROLLBAR_TRACK, StyleColor.SCROLLBAR_THUMB);
        int first = scroller.at() * COLUMNS;
        for (int i = first; i < Math.min(made.size(), first + rows * COLUMNS); i++) {
            Canvas.Rect place = new Canvas.Rect(body.x() + (i - first) % COLUMNS * (width + gap), body.y() + (i - first) / COLUMNS * (height + gap), width, height);
            canvas.box(place, StyleColor.GRID_FILL, StyleColor.GRID_BORDER);
            int dot = canvas.itemDot(), icon = 16 * dot, pad = canvas.size(10);
            canvas.icon(made.get(i), new Canvas.Rect(place.x() + pad, place.y(), icon, height), dot);
            canvas.linesIn(name(made.get(i)), new Canvas.Rect(place.x() + 2 * pad + icon, place.y(), width - 3 * pad - icon, height), 2, StyleColor.GRID_TEXT);
            canvas.tip(place, made.get(i));
            canvas.pick(place, made.get(i));
        }
        String gives = known.stream().flatMap(one -> one.gives().stream()).map(one -> one.getCount() + " " + name(one)).collect(Collectors.joining(", "));
        String keys = ScreenTexts.recipeKeys();
        if (!gives.isEmpty() || !keys.isEmpty()) foot(canvas, foot, keys, StyleColor.LEATHER_NOTE, gives.isEmpty() ? "" : ScreenTexts.text("drops.gives", gives));
    }
}
