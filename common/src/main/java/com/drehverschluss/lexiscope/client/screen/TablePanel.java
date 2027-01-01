package com.drehverschluss.lexiscope.client.screen;

import com.drehverschluss.lexiscope.client.ClientDrops;
import com.drehverschluss.lexiscope.client.ScreenTexts;
import com.drehverschluss.lexiscope.client.style.StyleColor;
import com.drehverschluss.lexiscope.client.ui.Canvas;
import com.drehverschluss.lexiscope.drops.LootOrigin;
import com.drehverschluss.lexiscope.drops.Problem;
import com.drehverschluss.lexiscope.drops.TableEntry;
import com.drehverschluss.lexiscope.network.CodexList.Line;
import com.drehverschluss.lexiscope.network.TableView;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.function.Consumer;
import net.minecraft.network.chat.Component;

/** One loot table for pack makers: every entry with its id, weight and chance, where the table comes from, and what is wrong with it. */
final class TablePanel extends Panel {
    private final Line mob;
    private final String table, from;
    private final Locale locale;
    private final LootOrigin origin;
    private final Consumer<String> copy, open;
    private boolean showsProblems;

    /**
     * @param table empty for an item that is in no table
     * @param from where it comes from, already as a text
     * @param origin only matters for an item that is in no table
     * @param copy takes an id that was clicked
     * @param open takes the id of a table inside of this one
     */
    TablePanel(String key, Line mob, String table, String from, LootOrigin origin, Locale locale, Consumer<String> copy, Consumer<String> open) {
        super(key);
        this.mob = mob;
        this.table = table;
        this.from = from;
        this.locale = locale;
        this.origin = origin;
        this.copy = copy;
        this.open = open;
    }

    @Override
    void draw(Canvas canvas, Canvas.Rect head, Canvas.Rect body, Canvas.Rect foot) {
        if (table.isEmpty()) {
            title(canvas, head, ScreenTexts.text("tables.none"), "", head.right());
            canvas.paragraph(ScreenTexts.text(mob, origin == LootOrigin.EQUIPMENT ? "tables.equipment.text" : "tables.none.text"), body.x(), body.y() + canvas.size(6), body.width(), canvas.text, StyleColor.LEATHER_NOTE);
            foot(canvas, foot, "", StyleColor.LEATHER_NOTE, from);
            return;
        }
        int end = title(canvas, head, table, "", head.right()) - canvas.size(12);
        id(canvas, new Canvas.Rect(head.x(), head.y(), end - head.x(), head.height()), table);
        Optional<TableView> known = ClientDrops.table(mob.key(), table);
        if (known.isEmpty()) {
            canvas.textIn(ScreenTexts.text("waiting"), body, StyleColor.LEATHER_NOTE);
            return;
        }
        List<Problem> problems = known.get().problems();
        List<TableEntry> entries = known.get().entries();
        if (!problems.isEmpty() && (entries.isEmpty() || showsProblems)) problems(canvas, body, problems);
        else if (entries.isEmpty()) canvas.textIn(ScreenTexts.text("tables.empty"), body, StyleColor.LEATHER_NOTE);
        else entries(canvas, body, entries);

        String found = problems.isEmpty() ? ScreenTexts.text("tables.fine") : problems.size() == 1 ? ScreenTexts.text("tables.problem") : ScreenTexts.text("tables.problems", problems.size());
        foot(canvas, foot, found, problems.isEmpty() ? StyleColor.LEATHER_GOOD : StyleColor.LEATHER_BAD, from);
        if (!problems.isEmpty() && !entries.isEmpty()) {
            Canvas.Rect place = new Canvas.Rect(foot.x(), foot.y(), canvas.width(found, canvas.text), foot.height());
            canvas.spot(place, () -> showsProblems = !showsProblems);
            canvas.tip(place, List.of(Component.translatable(showsProblems ? "lexiscope.screen.tables.problem.back" : "lexiscope.screen.tables.problem.click")));
        }
    }

    private void id(Canvas canvas, Canvas.Rect place, String id) {
        canvas.spot(place, () -> copy.accept(id));
        canvas.tip(place, ScreenTexts.copyHint(id));
    }

    private void problems(Canvas canvas, Canvas.Rect body, List<Problem> problems) {
        int pad = canvas.size(18), y = body.y() + canvas.size(14), line = canvas.lineHeight(canvas.text) + canvas.size(4);
        int most = Math.max(1, (body.height() - canvas.size(20)) / line), lines = 0;
        // As many as fit, the command writes all of them into a file.
        for (Problem problem : problems) lines += problem.better().isEmpty() ? 2 : 4;
        int height = Math.min(lines, most) * line + canvas.size(20);
        canvas.box(new Canvas.Rect(body.x(), body.y(), body.width(), height), StyleColor.PROBLEM_FILL, StyleColor.PROBLEM_BORDER);
        int left = most;
        for (Problem problem : problems) {
            String kind = problem.kind().name().toLowerCase(Locale.ROOT);
            String[] texts = problem.better().isEmpty() ? new String[] {ScreenTexts.text("problem." + kind), problem.what()}
                    : new String[] {ScreenTexts.text("problem." + kind), problem.what(), ScreenTexts.text("problem." + kind + ".better"), problem.better()};
            for (int i = 0; i < texts.length && left > 0; i++, left--, y += line) {
                String fitting = canvas.fit(texts[i], body.width() - 2 * pad, canvas.text);
                canvas.text(fitting, body.x() + pad, y, canvas.text, i == 3 ? StyleColor.PROBLEM_ID : StyleColor.PROBLEM_TEXT);
                if (i % 2 == 1) id(canvas, new Canvas.Rect(body.x() + pad, y - canvas.size(4), canvas.width(fitting, canvas.text), line), texts[i]);
            }
        }
    }

    private void entries(Canvas canvas, Canvas.Rect body, List<TableEntry> entries) {
        int bar = canvas.size(8), right = body.right() - bar - canvas.size(14), weight = right - canvas.size(100), dot = canvas.itemDot(), icon = 16 * dot, x = body.x() + icon + canvas.size(10);
        int top = body.y() + canvas.small.capitals() + canvas.size(8), room = body.bottom() - canvas.size(3) - top, rows = Math.max(1, Math.round(room / (float) Math.max(canvas.size(39), canvas.twoLineHeight()))), height = room / rows;
        canvas.text(ScreenTexts.text("tables.item"), x, body.y(), canvas.small, StyleColor.LEATHER_NOTE);
        canvas.textRight(ScreenTexts.text("tables.weight"), weight, body.y(), canvas.small, StyleColor.LEATHER_NOTE);
        canvas.textRight(ScreenTexts.text("tables.chance"), right, body.y(), canvas.small, StyleColor.LEATHER_NOTE);
        scroller.fit(rows, entries.size());
        scroller.draw(canvas, new Canvas.Rect(body.right() - bar, top, bar, rows * height), StyleColor.SCROLLBAR_TRACK, StyleColor.SCROLLBAR_THUMB);
        int letters = canvas.twoLines();
        for (int i = scroller.at(); i < Math.min(entries.size(), scroller.at() + rows); i++) {
            TableEntry entry = entries.get(i);
            int y = top + (i - scroller.at()) * height, name = y + (height - canvas.line - letters) / 2, id = name + letters - canvas.small.capitals(), middle = y + (height - canvas.line - canvas.text.capitals()) / 2, wide = weight - canvas.size(60) - x;
            canvas.icon(entry.item(), new Canvas.Rect(body.x(), y, icon, height - canvas.line), dot);
            canvas.tip(new Canvas.Rect(body.x(), y, icon, height), entry.item());
            canvas.pick(new Canvas.Rect(body.x(), y, icon, height), entry.item());
            canvas.text(canvas.fit(name(entry), wide, canvas.text), x, name, canvas.text, StyleColor.LEATHER_TEXT);
            String fitting = canvas.fit(entry.id(), wide, canvas.small);
            canvas.text(fitting, x, id, canvas.small, StyleColor.LEATHER_ID);
            id(canvas, new Canvas.Rect(x, id - canvas.size(3), canvas.width(fitting, canvas.small), canvas.small.capitals() + canvas.size(6)), entry.id());
            canvas.textRight(String.valueOf(entry.weight()), weight, middle, canvas.text, StyleColor.LEATHER_TEXT);
            canvas.textRight(entry.chance().map(chance -> ScreenTexts.percent(chance, locale)).orElse("?"), right, middle, canvas.text, StyleColor.LEATHER_TEXT);
            if (entry.chance().isEmpty()) canvas.tip(new Canvas.Rect(weight + canvas.size(10), y, right - weight, height), List.of(Component.translatable("lexiscope.screen.drops.sometimes")));
            if (entry.kind() == TableEntry.Kind.TABLE) canvas.spot(new Canvas.Rect(body.x(), y, right - body.x(), height), () -> open.accept(entry.id()));
            canvas.fill(body.x(), y + height - canvas.line, right - body.x(), canvas.line, StyleColor.LEATHER_LINE);
        }
    }

    private static String name(TableEntry entry) {
        return entry.kind() == TableEntry.Kind.ITEM ? name(entry.item()) : ScreenTexts.text("tables.entry." + entry.kind().name().toLowerCase(Locale.ROOT));
    }
}
