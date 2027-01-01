package com.drehverschluss.lexiscope.client.screen;

import com.drehverschluss.lexiscope.client.ClientDrops;
import com.drehverschluss.lexiscope.client.ScreenTexts;
import com.drehverschluss.lexiscope.client.style.Style;
import com.drehverschluss.lexiscope.client.style.StyleColor;
import com.drehverschluss.lexiscope.client.ui.Canvas;
import com.drehverschluss.lexiscope.network.CodexList;
import com.drehverschluss.lexiscope.network.DropItems;
import com.drehverschluss.lexiscope.network.DropsRequest.What;
import com.drehverschluss.lexiscope.network.LootView;
import com.drehverschluss.lexiscope.network.MobDrops;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.stream.IntStream;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** The tab "Drops": what only this boss has, everyday things, and one line for each row the pack has. With the switch for loot tables every line also shows where it comes from. */
final class DropsPage {
    /** More single items than this open below. */
    private static final int MOST_ONLY = 5, MOST_ALSO = 6;
    private static final ItemStack CHEST = new ItemStack(Items.CHEST);

    /** What the page needs from the screen around it. */
    interface Host {
        /** Puts something in place of the list. The panel that is already open goes away instead. */
        void toggle(Panel panel);

        void open(Panel panel);

        /** The key of the open panel, or an empty text. */
        String open();

        void copy(String id);

        /** Is the switch there at all, and is it on. */
        boolean mayShowTables();

        boolean showsTables();

        void switchTables();
    }

    private final Canvas canvas;
    private final Canvas.Rect body;
    private final Locale locale;
    private final Host host;
    private EntityType<?> mob;
    private Optional<LootView> tables = Optional.empty();
    private boolean hasSwitch;
    /** Of all headings. */
    private Style.Letters letters;

    DropsPage(Canvas canvas, Canvas.Rect body, Minecraft minecraft, Host host) {
        this.canvas = canvas;
        this.body = body;
        this.host = host;
        locale = ScreenTexts.locale(minecraft.getLanguageManager().getSelected());
    }

    /** @param isLate the server has not answered for a while, so say that it takes longer @return the place below the last line */
    int draw(CodexList.Line boss, int y, boolean isLate) {
        mob = boss.type();
        Optional<MobDrops> known = ClientDrops.drops(mob);
        if (known.isEmpty()) return isLate ? canvas.paragraph(ScreenTexts.text("drops.reading"), body.x(), y, body.width(), canvas.text, StyleColor.PAGE_NOTE) : y;
        MobDrops drops = known.get();
        hasSwitch = host.mayShowTables();
        if (host.showsTables()) tables = ClientDrops.tables(mob);
        // A row whose table is missing only says something to whoever looks at the tables.
        List<Integer> rows = IntStream.range(0, drops.rows().size()).filter(i -> drops.rows().get(i).kinds() > 0 || tables.isPresent()).boxed().toList();
        List<Integer> only = new ArrayList<>(), also = new ArrayList<>();
        for (int i = 0; i < drops.lines().size(); i++) (drops.lines().get(i).only() ? only : also).add(i);

        // All headings have the same size.
        String first = ScreenTexts.text(!only.isEmpty() ? "drops.only" : "drops.all"), perKill = ScreenTexts.text("drops.per_kill");
        int room = body.width() - (hasSwitch ? switchSize() + canvas.size(10) : 0);
        letters = canvas.fits(first, room, canvas.heading) && canvas.fits(perKill, room, canvas.heading) ? canvas.heading : canvas.text;

        if (!only.isEmpty()) y = lines(drops, only, MOST_ONLY, "only", own(title(first, y, rows.isEmpty())), false);
        else if (rows.isEmpty() && also.isEmpty()) y = canvas.paragraph(ScreenTexts.text("drops.nothing"), body.x(), own(title(first, y, true)), body.width(), canvas.text, StyleColor.PAGE_BODY) + canvas.size(12);
        if (rows.isEmpty()) y = also(drops, also, y, only.isEmpty());
        else {
            hover(new Canvas.Rect(body.x(), y, room, letters.capitals()), List.of(Component.translatable("lexiscope.screen.drops.per_kill.hover")));
            y = title(perKill, y, true);
            for (int i : rows) y = row(drops.rows().get(i), i, y);
            // The least important things last, so that the rows can be seen without scrolling.
            y += canvas.size(12);
            if (tables.isEmpty()) y = also.isEmpty() ? y : icons(drops, also, y);
            else if (!also.isEmpty() || only.isEmpty()) y = also(drops, also, y, false);
        }
        return (tables.isPresent() ? others(tables.get(), y) : y) - canvas.size(12);
    }

    /** Everything that can also be found elsewhere, line by line. @param isFirst there is nothing above it */
    private int also(MobDrops drops, List<Integer> also, int y, boolean isFirst) {
        if (also.isEmpty() && (isFirst || tables.isEmpty())) return y;
        if (isFirst) return lines(drops, also, MOST_ALSO, "also", own(title(ScreenTexts.text("drops.all"), y, true)), false);
        canvas.text(ScreenTexts.text("drops.also"), body.x(), y, canvas.text, StyleColor.PAGE_NOTE);
        y += canvas.text.capitals() + canvas.size(8);
        // The own table is named once, and this is the only block for it if nothing is special.
        if (drops.lines().stream().noneMatch(MobDrops.Line::only)) y = own(y);
        return lines(drops, also, MOST_ALSO, "also", y, true);
    }

    /** Tables that belong to this boss and give it nothing, mostly because something is wrong with them. */
    private int others(LootView view, int y) {
        List<Integer> others = IntStream.range(1, view.uses().size()).filter(i -> !view.uses().get(i).table().isEmpty() && !view.lines().contains(i) && view.rows().stream().noneMatch(row -> row.use() == i)).boxed().toList();
        if (others.isEmpty()) return y;
        canvas.text(ScreenTexts.text("tables.others"), body.x(), y, canvas.text, StyleColor.PAGE_NOTE);
        y += canvas.text.capitals() + canvas.size(6);
        for (int i : others) {
            LootView.Use use = view.uses().get(i);
            String key = "table/" + i;
            int height = canvas.size(28);
            Canvas.Rect place = new Canvas.Rect(body.x(), y, body.width(), height);
            back(place, host.open().equals(key), true);
            id(use.table(), body.x() + canvas.size(4), y + (height - canvas.small.capitals()) / 2, body.width() - canvas.size(8), use.problems() > 0);
            canvas.fill(place.x(), place.bottom() - canvas.line, place.width(), canvas.line, StyleColor.PAGE_LINE);
            spot(place, () -> host.toggle(table(key, use.table(), from(use))));
            y += height;
        }
        return y + canvas.size(12);
    }

    // ------------------------------------------------------------ headings

    private int title(String text, int y, boolean withSwitch) {
        if (withSwitch && hasSwitch) tablesSwitch(y);
        int room = body.width() - (hasSwitch ? switchSize() + canvas.size(10) : 0);
        canvas.text(canvas.fit(text, room, letters), body.x(), y + (canvas.heading.capitals() - letters.capitals()) / 2, letters, StyleColor.PAGE_TEXT);
        return y + canvas.heading.capitals() + canvas.size(12);
    }

    /** In the view of loot tables the own table of the boss, below the first heading. */
    private int own(int y) {
        if (tables.isEmpty() || tables.get().uses().isEmpty()) return y;
        LootView.Use own = tables.get().uses().getFirst();
        id(own.table(), body.x(), y, body.width(), own.problems() > 0);
        return y + canvas.small.capitals() + canvas.size(8);
    }

    private int switchSize() {
        return canvas.size(30);
    }

    /** A chest on a small button. Only whoever makes packs ever sees it. */
    private void tablesSwitch(int y) {
        int size = switchSize();
        Canvas.Rect place = new Canvas.Rect(body.right() - size, y + (canvas.heading.capitals() - size) / 2, size, size);
        canvas.box(place, host.showsTables() ? StyleColor.TABLES_SELECTED_FILL : canvas.isOver(place) ? StyleColor.TABLES_HOVER_FILL : StyleColor.TABLES_FILL, StyleColor.TABLES_BORDER);
        canvas.icon(CHEST, place, canvas.size(24) / 16F);
        spot(place, host::switchTables);
        hover(place, List.of(Component.translatable("lexiscope.screen.tables"), Component.translatable("lexiscope.screen.tables.hover").withStyle(ChatFormatting.GRAY)));
    }

    /** Not for lines that are scrolled away. */
    private void hover(Canvas.Rect place, List<Component> lines) {
        if (canvas.isOver(body)) canvas.tip(place, lines);
    }

    private void spot(Canvas.Rect place, Runnable action) {
        int top = Math.max(place.y(), body.y()), bottom = Math.min(place.bottom(), body.bottom());
        if (bottom > top) canvas.spot(new Canvas.Rect(place.x(), top, place.width(), bottom - top), action);
    }

    private void id(String id, int x, int y, int room, boolean isBad) {
        String fitting = canvas.fit(id, room, canvas.small);
        canvas.text(fitting, x, y, canvas.small, isBad ? StyleColor.PAGE_ID_BAD : StyleColor.PAGE_ID);
        Canvas.Rect place = new Canvas.Rect(x, y - canvas.size(3), canvas.width(fitting, canvas.small), canvas.small.capitals() + canvas.size(6));
        spot(place, () -> host.copy(id));
        hover(place, ScreenTexts.copyHint(id));
    }

    // ------------------------------------------------------------ lines

    private int lines(MobDrops drops, List<Integer> which, int most, String key, int y, boolean isQuiet) {
        for (int i : which.subList(0, Math.min(most, which.size()))) y = line(drops.lines().get(i), i, y, isQuiet);
        if (which.size() > most) {
            String text = ScreenTexts.text("drops.more", which.size() - most), full = "more/" + key;
            int height = canvas.size(30);
            Canvas.Rect place = new Canvas.Rect(body.x(), y, body.width(), height);
            back(place, host.open().equals(full), true);
            canvas.text(text, body.x() + canvas.size(46), y + (height - canvas.text.capitals()) / 2, canvas.text, StyleColor.PAGE_ID);
            spot(place, () -> host.toggle(all(drops, which, key)));
            y += height;
        }
        return y + canvas.size(12);
    }

    /** Everyday things in a single line of pictures, so that a boss with many rows fits on the page. */
    private int icons(MobDrops drops, List<Integer> which, int y) {
        int dot = canvas.itemDot(), size = 16 * dot, step = size + canvas.size(6), height = Math.max(canvas.size(36), size + canvas.size(4)), middle = y + (height - canvas.text.capitals()) / 2;
        String label = ScreenTexts.text("drops.also");
        Canvas.Rect place = new Canvas.Rect(body.x(), y, body.width(), height);
        back(place, host.open().equals("more/also"), true);
        canvas.text(label, body.x(), middle, canvas.text, StyleColor.PAGE_NOTE);
        int x = body.x() + canvas.width(label, canvas.text) + canvas.size(12), fit = (body.right() - x) / step;
        if (which.size() > fit) fit = (body.right() - x - canvas.size(50)) / step;
        for (int i : which.subList(0, Math.min(fit, which.size()))) {
            Canvas.Rect one = new Canvas.Rect(x, y, size, height);
            canvas.item(drops.lines().get(i).item(), one, dot);
            if (canvas.isOver(body)) canvas.tip(one, drops.lines().get(i).item());
            x += step;
        }
        if (which.size() > fit) canvas.text("+" + (which.size() - fit), x, middle, canvas.text, StyleColor.PAGE_ID);
        spot(place, () -> host.toggle(all(drops, which, "also")));
        return y + height + canvas.size(10);
    }

    /** Single items side by side below the model. */
    private ItemsPanel all(MobDrops drops, List<Integer> which, String key) {
        List<DropItems.Entry> all = which.stream().map(i -> drops.lines().get(i)).map(line -> new DropItems.Entry(line.item(), line.chance(), 0)).toList();
        Optional<ItemsPanel.Content> content = Optional.of(new ItemsPanel.Content(all, List.of()));
        return new ItemsPanel("more/" + key, ScreenTexts.text("drops." + key), "", locale, () -> content);
    }

    private int line(MobDrops.Line line, int index, int y, boolean isQuiet) {
        Optional<LootView.Use> use = tables.filter(view -> index < view.lines().size()).map(view -> view.uses().get(view.lines().get(index)));
        String note = line.note().isEmpty() ? line.chance().isEmpty() ? ScreenTexts.text("drops.sometimes") : "" : ScreenTexts.words(line.note());
        // The own table already stands below the heading.
        boolean isOther = use.isPresent() && tables.get().lines().get(index) > 0;
        String source = isOther ? use.get().table().isEmpty() ? use.get().from() : use.get().table() : "";
        String key = "line/" + index, amount = line.max() > 1 ? "×" + (line.min() == line.max() ? line.min() : line.min() + "–" + line.max()) : "";
        String value = line.chance().map(chance -> ScreenTexts.percent(chance, locale)).orElse("–");
        Runnable click = use.isPresent() ? () -> host.toggle(table(key, use.get().table(), from(use.get())))
                : line.only() ? () -> host.toggle(new UsesPanel(key, line.item(), line.trims(), () -> ClientDrops.items(mob, What.MADE, index))) : null;
        return entry(new Entry(key, line.item(), true, Panel.name(line.item()), amount, line.makes() > 0 ? ScreenTexts.text("drops.makes", line.makes()) : "", value, source.isEmpty() ? note : source,
                !source.isEmpty(), use.isPresent() && isOther && use.get().problems() > 0, canvas.size(isQuiet ? 33 : 38), isQuiet, List.of(), click), y);
    }

    private int row(MobDrops.Row row, int index, int y) {
        Optional<LootView.Row> table = tables.filter(view -> index < view.rows().size()).map(view -> view.rows().get(index));
        boolean isMissing = row.kinds() == 0, isCertain = row.chance().isPresent() && row.chance().get() > 0.99999;
        String note = row.note().isEmpty() ? row.kinds() > 1 ? ScreenTexts.text("drops.one_of", row.kinds()) : "" : ScreenTexts.words(row.note());
        String number = row.min() == row.max() ? String.valueOf(row.min()) : row.min() + "–" + row.max();
        // With a certain row only the number says something.
        String value = isMissing ? ScreenTexts.text("drops.missing") : isCertain && row.max() > 1 ? ScreenTexts.text("drops.pieces", number) : row.chance().map(chance -> ScreenTexts.percent(chance, locale)).orElse("–");
        String key = "row/" + index, name = ScreenTexts.words(row.name());
        List<Component> hover = new ArrayList<>();
        if (!isCertain && row.max() > 1) hover.add(Component.translatable("lexiscope.screen.drops.if_any", number));
        if (row.chance().isEmpty() && !isMissing) hover.add(Component.translatable("lexiscope.screen.drops.sometimes"));
        if (table.isEmpty()) hover.add(Component.translatable("lexiscope.screen.drops.row.hover"));
        String below = row.chance().map(chance -> isCertain ? value : ScreenTexts.text("drops.per_kill_short", ScreenTexts.percent(chance, locale))).orElse("");
        Runnable click = table.isPresent() ? () -> host.toggle(table(key, table.get().table(), inside(table.get())))
                : () -> host.toggle(new ItemsPanel(key, name, below.isEmpty() || note.isEmpty() ? below + note : below + ", " + note, locale, () -> ClientDrops.items(mob, What.ROW, index).map(items -> new ItemsPanel.Content(items.items(), items.filters()))));
        return entry(new Entry(key, row.icon(), false, name, "", note, value, table.map(LootView.Row::table).orElse(""), true, table.isPresent() && table.get().problems() > 0, canvas.size(36), false, hover, click), y);
    }

    /**
     * @param isDrop the icon is the item itself, so its hover text shows
     * @param amount right behind the name
     * @param middle before the value
     * @param below a second line, an id or some words
     * @param click null if nothing happens
     */
    private record Entry(String key, ItemStack icon, boolean isDrop, String name, String amount, String middle, String value, String below, boolean isId, boolean isBad, int height, boolean isQuiet, List<Component> hover, Runnable click) {}

    private void back(Canvas.Rect place, boolean isSelected, boolean canClick) {
        if (isSelected || canClick && canvas.isOver(body) && canvas.isOver(place)) canvas.fill(place.x(), place.y(), place.width(), place.height(), isSelected ? StyleColor.PAGE_SELECTED_FILL : StyleColor.PAGE_HOVER_FILL);
    }

    private int entry(Entry entry, int y) {
        boolean isTwo = !entry.below.isEmpty();
        int letters = isTwo ? canvas.twoLines() : canvas.text.capitals(), height = Math.max(entry.height, isTwo ? canvas.twoLineHeight() : 0);
        Canvas.Rect place = new Canvas.Rect(body.x(), y, body.width(), height);
        // Nothing of it can be seen
        if (place.bottom() <= body.y() || y >= body.bottom()) return place.bottom();
        back(new Canvas.Rect(place.x(), y, place.width(), height - canvas.line), host.open().equals(entry.key), entry.click != null);
        canvas.fill(place.x(), place.bottom() - canvas.line, place.width(), canvas.line, StyleColor.PAGE_LINE);

        int dot = canvas.itemDot(), x = body.x() + Math.max(canvas.size(46), canvas.size(10) + 16 * dot), top = y + (height - canvas.line - letters) / 2, right = body.right() - canvas.size(4), middle = y + (height - canvas.line - canvas.text.capitals()) / 2;
        Canvas.Rect icon = new Canvas.Rect(body.x() + canvas.size(4), y, 16 * dot, height - canvas.line);
        if (entry.isDrop) canvas.item(entry.icon, icon, dot);
        else canvas.icon(entry.icon, icon, dot);
        // Words below the name end before the value. If they are too long, the value moves up.
        int before = right - canvas.width(entry.value, canvas.text) - canvas.size(8) - x;
        int value = isTwo && (entry.isId || !canvas.fits(entry.below, before, canvas.small)) ? top : middle;
        canvas.textRight(entry.value, right, value, canvas.text, entry.isQuiet ? StyleColor.PAGE_NOTE : StyleColor.PAGE_TEXT);
        // The words before the value stand below each other, unless a value needs more room.
        int end = Math.min(body.right() - canvas.size(62), right - canvas.width(entry.value, canvas.text) - canvas.size(12));
        int room = end - x - (entry.amount.isEmpty() ? 0 : canvas.width(entry.amount, canvas.text) + canvas.size(8)), middleRoom = entry.middle.isEmpty() ? 0 : canvas.width(entry.middle, canvas.text) + canvas.size(8);
        // The name matters more than the words behind it, they move into the hover text.
        boolean hasMiddle = middleRoom > 0 && canvas.fits(entry.name, room - middleRoom, canvas.text);
        if (hasMiddle) {
            canvas.textRight(entry.middle, end, value, canvas.text, entry.isDrop ? StyleColor.PAGE_ID : StyleColor.PAGE_NOTE);
            end -= middleRoom;
            room -= middleRoom;
        }
        String name = canvas.fit(entry.name, room, canvas.text);
        canvas.text(name, x, top, canvas.text, entry.isQuiet ? StyleColor.PAGE_BODY : StyleColor.PAGE_TEXT);
        canvas.text(entry.amount, x + canvas.width(name, canvas.text) + canvas.size(8), top, canvas.text, StyleColor.PAGE_NOTE);
        int second = top + letters - canvas.small.capitals();
        if (isTwo && entry.isId) id(entry.below, x, second, body.right() - x, entry.isBad);
        else if (isTwo) canvas.text(canvas.fit(entry.below, body.right() - x, canvas.small), x, second, canvas.small, StyleColor.PAGE_NOTE);
        if (entry.isDrop && canvas.isOver(body) && canvas.tip().isEmpty()) canvas.tip(new Canvas.Rect(place.x(), y, end - place.x(), height), entry.icon);
        List<Component> hover = new ArrayList<>(entry.hover);
        if (!hasMiddle && middleRoom > 0) hover.addFirst(Component.literal(entry.middle));
        if (!name.equals(entry.name) && !entry.isDrop) hover.addFirst(Component.literal(entry.name));
        if (canvas.tip().isEmpty()) hover(place, hover);
        if (entry.click != null) spot(place, entry.click);
        return place.bottom();
    }

    // ------------------------------------------------------------ loot tables

    private TablePanel table(String key, String table, String from) {
        return new TablePanel(key, mob, table, from, locale, host::copy, other -> host.open(table(key, other, ScreenTexts.text("tables.inside", table))));
    }

    private static String from(LootView.Use use) {
        return ScreenTexts.text("tables.from." + use.origin().name().toLowerCase(Locale.ROOT), use.from());
    }

    private String inside(LootView.Row row) {
        return tables.map(view -> view.uses().get(row.use())).map(use -> use.table().isEmpty() || use.table().equals(row.table()) ? from(use) : ScreenTexts.text("tables.inside", use.table())).orElse("");
    }
}
