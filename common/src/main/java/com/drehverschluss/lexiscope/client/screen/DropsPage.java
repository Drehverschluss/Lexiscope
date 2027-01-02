package com.drehverschluss.lexiscope.client.screen;

import com.drehverschluss.lexiscope.client.ClientCodex;
import com.drehverschluss.lexiscope.client.ClientDrops;
import com.drehverschluss.lexiscope.client.DropGroups;
import com.drehverschluss.lexiscope.client.ScreenTexts;
import com.drehverschluss.lexiscope.client.style.Style;
import com.drehverschluss.lexiscope.client.style.StyleColor;
import com.drehverschluss.lexiscope.client.ui.Canvas;
import com.drehverschluss.lexiscope.codex.BossSteps;
import com.drehverschluss.lexiscope.codex.BossSteps.Step;
import com.drehverschluss.lexiscope.codex.Sight.Part;
import com.drehverschluss.lexiscope.codex.Steps;
import com.drehverschluss.lexiscope.drops.Drops;
import com.drehverschluss.lexiscope.drops.LootOrigin;
import com.drehverschluss.lexiscope.drops.Why;
import com.drehverschluss.lexiscope.network.CodexList;
import com.drehverschluss.lexiscope.network.DropItems;
import com.drehverschluss.lexiscope.network.DropsRequest.What;
import com.drehverschluss.lexiscope.network.LootView;
import com.drehverschluss.lexiscope.network.MobDrops;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** The tab "Drops": what only this boss has and everyday things, or all drops of a mob, and one line for each row the pack has. With the switch for loot tables every line also shows where it comes from. */
final class DropsPage {
    /** More single items than this open below. */
    private static final int MOST_ONLY = 5, MOST_ALSO = 6, MOST_OWN = 7, MOST_ABOVE = 4;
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
    private final CodexList.Line mob;
    private final int kills;
    private Optional<LootView> tables = Optional.empty();
    private boolean hasSwitch;
    /** The player may not know how often and how much. */
    private boolean isBlurred;
    /** Of all headings. */
    private Style.Letters letters;

    DropsPage(Canvas canvas, Canvas.Rect body, Minecraft minecraft, Host host, CodexList.Line mob) {
        this.mob = mob;
        kills = ClientCodex.kills(mob.key());
        this.canvas = canvas;
        this.body = body;
        this.host = host;
        locale = ScreenTexts.locale(minecraft.getLanguageManager().getSelected());
    }

    /** @param isLate the server has not answered for a while, so say that it takes longer @return the place below the last line */
    int draw(int y, boolean isLate) {
        letters = canvas.heading;
        if (mob.isHidden()) return unscanned(y);
        Optional<MobDrops> known = ClientDrops.drops(mob.key(), host.showsTables());
        if (known.isEmpty()) return isLate ? canvas.paragraph(ScreenTexts.text("drops.reading"), body.x(), y, body.width(), canvas.text, StyleColor.PAGE_NOTE) : y;
        MobDrops drops = known.get();
        hasSwitch = host.mayShowTables();
        if (mob.boss() && !drops.sight().has(Part.OWN_DROPS)) return unscanned(y);
        isBlurred = !drops.sight().has(Part.CHANCES);
        if (host.showsTables()) tables = ClientDrops.tables(mob.key());
        // A row whose table is missing only says something to whoever looks at the tables.
        List<Integer> rows = IntStream.range(0, drops.rows().size()).filter(i -> drops.rows().get(i).kinds() > 0 || isHidden(drops, drops.rows().get(i)) || drops.rows().get(i).why().isPresent() || tables.isPresent()).boxed().toList();
        List<Integer> only = new ArrayList<>(), also = new ArrayList<>();
        for (int i = 0; i < drops.lines().size(); i++) (drops.lines().get(i).only() || !mob.boss() ? only : also).add(i);

        // All headings have the same size.
        String first = ScreenTexts.text(!mob.boss() ? "drops.own" : !only.isEmpty() ? "drops.only" : "drops.all"), perKill = ScreenTexts.text("drops.per_kill");
        int room = body.width() - (hasSwitch ? switchSize() + canvas.size(10) : 0);
        letters = canvas.fits(first, room, canvas.heading) && canvas.fits(perKill, room, canvas.heading) ? canvas.heading : canvas.text;

        if (!mob.boss()) y = mobLines(drops, only, title(first, y, rows.isEmpty()), rows.isEmpty());
        else if (!only.isEmpty()) y = lines(drops, only, MOST_ONLY, "only", own(title(first, y, rows.isEmpty())), false);
        else if (rows.isEmpty() && also.isEmpty()) y = canvas.paragraph(ScreenTexts.text("drops.nothing"), body.x(), own(title(first, y, true)), body.width(), canvas.text, StyleColor.PAGE_BODY) + canvas.size(12);
        if (rows.isEmpty()) y = also(drops, also, y, only.isEmpty());
        else {
            hover(new Canvas.Rect(body.x(), y, room, letters.capitals()), List.of(Component.translatable("lexiscope.screen.drops.per_kill.hover")));
            y = here(drops, title(perKill, y, true));
            // Nobody needs "+1 more" where the one would fit as well.
            int most = rows.size() > MobDrops.MOST_ROWS && tables.isEmpty() ? MobDrops.MOST_ROWS - 1 : rows.size();
            for (int i : rows.subList(0, most)) y = isHidden(drops, drops.rows().get(i)) ? hidden(drops.rows().get(i).part(), y) : row(drops.rows().get(i), i, y);
            if (rows.size() > most) y = moreRows(drops, rows.subList(most, rows.size()), y);
            // The least important things last, so that the rows can be seen without scrolling.
            y += canvas.size(12);
            if (tables.isEmpty()) y = also.isEmpty() ? y : icons(drops, also, y);
            else if (mob.boss() && (!also.isEmpty() || only.isEmpty())) y = also(drops, also, y, false);
        }
        if (isBlurred) y = canvas.paragraph(chances(), body.x(), y, body.width(), canvas.text, StyleColor.PAGE_NOTE) + canvas.size(12);
        return (tables.isPresent() ? others(tables.get(), y) : y) - canvas.size(12);
    }

    /** What the player needs for anything here at all. */
    private int unscanned(int y) {
        y = title(ScreenTexts.text("drops.all"), y, true);
        canvas.text(ScreenTexts.text("hidden.value"), body.x(), y, canvas.text, StyleColor.PAGE_FAINT);
        return canvas.paragraph(scanner("drops", Step.DROPS), body.x(), y + canvas.lineHeight(canvas.text) + canvas.size(4), body.width(), canvas.text, StyleColor.PAGE_BODY);
    }

    private String scanner(String key, Step... needed) {
        return ScreenTexts.scanner(mob, ClientCodex.scanner().orElse(BossSteps.USUAL), key, needed);
    }

    private String chances() {
        return scanner("chances", Step.DROPS, Step.CHANCES);
    }

    /** Everything a normal mob drops itself. @param isAlone there is no other block that says where the player is */
    private int mobLines(MobDrops drops, List<Integer> lines, int y, boolean isAlone) {
        if (isAlone) y = here(drops, y);
        if (!drops.sight().has(Part.OWN_DROPS)) return hidden(Steps.OWN_DROPS, y) + canvas.size(12);
        if (mob.special().isPresent()) {
            String words = ScreenTexts.words(mob.special().get().drops());
            return canvas.paragraph(words.isEmpty() ? ScreenTexts.text("drops.special") : words, body.x(), y, body.width(), canvas.text, StyleColor.PAGE_BODY) + canvas.size(12);
        }
        y = own(y);
        if (lines.isEmpty()) return canvas.paragraph(ScreenTexts.text(mob, "drops.nothing"), body.x(), y, body.width(), canvas.text, StyleColor.PAGE_BODY) + canvas.size(12);
        // With rows below, they should be in sight. Nobody needs "+1 more" where the one would fit as well.
        int most = isAlone ? MOST_OWN : MOST_ABOVE;
        return lines(drops, lines, DropGroups.of(drops.lines(), lines).size() == most + 1 ? most + 1 : most, "own", y, false);
    }

    /** Only there if something would be different at another place. */
    private int here(MobDrops drops, int y) {
        String power = drops.power().map(level -> ScreenTexts.range(level, locale)).orElse("");
        if (mob.boss() && !power.isEmpty()) {
            String level = ScreenTexts.text("drops.power", power), text = mob.tier() > 0 ? ScreenTexts.text("tier", mob.tier()) + ", " + level : level;
            hover(new Canvas.Rect(body.x(), y - canvas.size(6), canvas.width(text, canvas.small), canvas.small.capitals() + canvas.size(8)), List.of(Component.translatable("lexiscope.screen.drops.power.hover")));
            return canvas.paragraph(text, body.x(), y - canvas.size(2), body.width(), canvas.small, StyleColor.PAGE_NOTE) + canvas.size(4);
        }
        if (drops.here().isEmpty()) return y;
        String here = ScreenTexts.here(drops.here().get(), locale) + (power.isEmpty() ? "" : " " + ScreenTexts.text("here.power", power));
        return canvas.paragraph(here, body.x(), y - canvas.size(2), body.width(), canvas.small, StyleColor.PAGE_NOTE) + canvas.size(4);
    }

    private static boolean isHidden(MobDrops drops, MobDrops.Row row) {
        return !drops.sight().hasRow(row.part());
    }

    /** What the player has not unlocked yet. The server has not sent more than that there is something. */
    private int hidden(int part, int y) {
        int need = Steps.kills(mob.steps(), part);
        return entry(new Entry("hidden/" + part, ItemStack.EMPTY, false, "???", "", ScreenTexts.text(need == 1 ? "after_kill" : "after_kills", need), kills + "/" + need, "", false, false, canvas.size(36), false, true, List.of(), null), y);
    }

    /** Everything that can also be found elsewhere, line by line. @param isFirst there is nothing above it */
    private int also(MobDrops drops, List<Integer> also, int y, boolean isFirst) {
        // In the view of loot tables it can also be the place for the own table. Mobs have that one further up.
        if (also.isEmpty() && (isFirst || tables.isEmpty() || !mob.boss() || drops.lines().stream().anyMatch(MobDrops.Line::only))) return y;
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
            spot(place, () -> host.toggle(table(key, use.table(), use.origin(), from(use))));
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
        List<List<Integer>> groups = DropGroups.of(drops.lines(), which);
        for (List<Integer> group : groups.subList(0, Math.min(most, groups.size()))) y = line(drops, group, y, isQuiet);
        if (groups.size() > most) {
            String text = ScreenTexts.text("drops.more", groups.subList(most, groups.size()).stream().mapToInt(List::size).sum()), full = "more/" + key;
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
            canvas.icon(drops.lines().get(i).item(), one, dot);
            if (canvas.isOver(body)) {
                canvas.tip(one, drops.lines().get(i).item());
                canvas.pick(one, drops.lines().get(i).item());
            }
            x += step;
        }
        if (which.size() > fit) canvas.text("+" + (which.size() - fit), x, middle, canvas.text, StyleColor.PAGE_ID);
        spot(place, () -> host.toggle(all(drops, which, "also")));
        return y + height + canvas.size(10);
    }

    /** Single items side by side below the model. */
    private ItemsPanel all(MobDrops drops, List<Integer> which, String key) {
        return items(drops, which, "more/" + key, ScreenTexts.text("drops." + key), "", isBlurred ? chances() : ScreenTexts.text("drops.sometimes"));
    }

    /** @param unknown in place of a chance */
    private ItemsPanel items(MobDrops drops, List<Integer> which, String key, String title, String note, String unknown) {
        List<DropItems.Entry> all = which.stream().map(i -> drops.lines().get(i)).map(line -> new DropItems.Entry(line.item(), line.chance(), 0)).toList();
        Optional<ItemsPanel.Content> content = Optional.of(new ItemsPanel.Content(all, List.of()));
        return new ItemsPanel(key, title, note, this::chance, unknown, () -> content);
    }

    /** @param group more than one for items with the same name of which only one comes, and for equipment that is equally likely */
    private int line(MobDrops drops, List<Integer> group, int y, boolean isQuiet) {
        int index = group.getFirst(), count = group.size();
        MobDrops.Line line = drops.lines().get(index);
        // Somebody can wear several things at once, so their chances don't add up.
        boolean isWorn = line.worn() != Drops.Worn.NO, isEach = isWorn && count > 1 && line.chance().isPresent();
        String name = count == 1 ? Panel.name(line.item()) : isWorn ? ScreenTexts.text("drops.equipment." + line.worn().key() + ".name") : line.item().getHoverName().getString();
        String oneOf = count == 1 ? "" : ScreenTexts.text(isEach ? "drops.each_of" : isWorn ? "drops.items" : "drops.one_of", count);
        Optional<LootView.Use> use = tables.filter(view -> index < view.lines().size()).map(view -> view.uses().get(view.lines().get(index)));
        boolean isElsewhere = line.why().filter(why -> why.kind().isPlace).isPresent();
        String variants = line.variants().stream().map(ScreenTexts::words).collect(Collectors.joining(", "));
        String note = !line.note().isEmpty() ? ScreenTexts.words(line.note()) : line.why().isPresent() ? ScreenTexts.why(line.why().get()) : !variants.isEmpty() ? ScreenTexts.text("drops.variants", variants)
                : isWorn ? ScreenTexts.text("drops.equipment." + line.worn().key()) : line.chance().isEmpty() && !isBlurred ? ScreenTexts.text("drops.sometimes") : "";
        // The own table already stands below the heading.
        boolean isOther = use.isPresent() && tables.get().lines().get(index) > 0;
        String source = isOther ? use.get().table().isEmpty() ? use.get().from() : use.get().table() : "";
        String key = "line/" + index, amount = line.max() > 1 ? "×" + (line.min() == line.max() ? line.min() : line.min() + "–" + line.max()) : "";
        String value = isBlurred ? ScreenTexts.text("hidden.value") : isElsewhere ? ScreenTexts.text("drops.not_here") : line.chance().map(chance -> chance(isEach ? chance : Math.min(1, chance * count))).orElse("–");
        boolean all = host.showsTables(), hasUses = mob.boss() ? line.only() : line.makes() > 0 || line.trims();
        Runnable click = use.isPresent() ? () -> host.toggle(table(key, use.get().table(), use.get().origin(), from(use.get())))
                : count > 1 ? () -> host.toggle(items(drops, group, key, name, note.isEmpty() ? oneOf : oneOf + ", " + note, isBlurred ? chances() : note))
                : hasUses ? () -> host.toggle(new UsesPanel(key, line.item(), line.trims(), () -> ClientDrops.items(mob.key(), What.MADE, index, all))) : null;
        List<Component> hover = new ArrayList<>(line.why().map(DropsPage::names).orElse(List.of()));
        if (count > 1 && use.isEmpty()) hover.add(Component.translatable("lexiscope.screen.drops.row.hover"));
        return entry(new Entry(key, line.item(), count == 1, name, amount, count > 1 ? oneOf : line.makes() > 0 ? ScreenTexts.text("drops.makes", line.makes()) : "", value, source.isEmpty() ? note : source,
                !source.isEmpty(), use.isPresent() && isOther && use.get().problems() > 0, canvas.size(isQuiet ? 33 : 38), isQuiet, isElsewhere, hover, click), y);
    }

    /** Normal mobs have much smaller chances than bosses. */
    private String chance(double chance) {
        return mob.boss() ? ScreenTexts.percent(chance, locale) : ScreenTexts.rare(chance, locale);
    }

    private static List<Component> names(Why why) {
        return ScreenTexts.whyAll(why).stream().<Component>map(Component::literal).toList();
    }

    /** What is behind a row, for everybody who does not look at loot tables. Null without items. */
    private ItemsPanel panel(MobDrops.Row row, int index) {
        if (row.kinds() == 0) return null;
        String below = behind(row), note = note(row);
        boolean all = host.showsTables();
        return new ItemsPanel("row/" + index, ScreenTexts.words(row.name()), below.isEmpty() || note.isEmpty() ? below + note : below + ", " + note, this::chance, isBlurred ? chances() : ScreenTexts.text("drops.sometimes"),
                () -> ClientDrops.items(mob.key(), What.ROW, index, all).map(items -> new ItemsPanel.Content(items.items(), items.filters())));
    }

    private String behind(MobDrops.Row row) {
        if (isBlurred) return "";
        boolean isCertain = row.chance().isPresent() && row.chance().get() > 0.99999;
        return row.chance().map(chance -> isCertain ? value(row) : ScreenTexts.text("drops.per_kill_short", chance(chance))).orElse(row.why().isPresent() || row.pieces().isPresent() ? value(row) : "");
    }

    private static String number(MobDrops.Row row) {
        return row.min() == row.max() ? String.valueOf(row.min()) : row.min() + "–" + row.max();
    }

    private String note(MobDrops.Row row) {
        if (row.why().isPresent()) return ScreenTexts.why(row.why().get());
        if (!row.note().isEmpty()) return ScreenTexts.words(row.note());
        if (row.pieces().isPresent()) return row.pieces().get().most() > 0 && !isBlurred ? ScreenTexts.text("drops.pool_most", row.pieces().get().most()) : "";
        return row.kinds() > 1 ? ScreenTexts.text("drops.one_of", row.kinds()) : "";
    }

    private String value(MobDrops.Row row) {
        if (isBlurred) return ScreenTexts.text("hidden.value");
        boolean isAway = row.why().isPresent();
        if (isAway) return row.why().get().kind().isPlace ? ScreenTexts.text("drops.not_here") : "–";
        if (row.pieces().isPresent()) return row.pieces().get().count() == 1 ? ScreenTexts.text("drops.pool_item") : ScreenTexts.text("drops.pool_items", row.pieces().get().count());
        if (row.kinds() == 0) return ScreenTexts.text("drops.missing");
        // With a certain row only the number says something.
        return row.chance().isPresent() && row.chance().get() > 0.99999 && row.max() > 1 ? ScreenTexts.text("drops.pieces", number(row)) : row.chance().map(this::chance).orElse("–");
    }

    /** The last ones open in place of the list, each with its items behind it. */
    private int moreRows(MobDrops drops, List<Integer> which, int y) {
        int height = canvas.size(30);
        Canvas.Rect place = new Canvas.Rect(body.x(), y, body.width(), height);
        back(place, host.open().equals("more/rows"), true);
        canvas.text(ScreenTexts.text("drops.more", which.size()), body.x() + canvas.size(46), y + (height - canvas.text.capitals()) / 2, canvas.text, StyleColor.PAGE_ID);
        spot(place, () -> host.toggle(new RowsPanel("more/rows", which.stream().map(i -> {
            MobDrops.Row row = drops.rows().get(i);
            if (isHidden(drops, row)) return new RowsPanel.Line(ItemStack.EMPTY, "???", "", List.of(), null);
            ItemsPanel items = panel(row, i);
            return new RowsPanel.Line(row.icon(), ScreenTexts.words(row.name()), value(row), hover(row), items == null ? null : () -> host.open(items));
        }).toList())));
        return place.bottom();
    }

    private List<Component> hover(MobDrops.Row row) {
        boolean isAway = row.why().isPresent(), isCertain = row.chance().isPresent() && row.chance().get() > 0.99999;
        List<Component> hover = new ArrayList<>(row.why().map(DropsPage::names).orElse(List.of()));
        if (isBlurred) return new ArrayList<>(List.of(Component.literal(chances())));
        if (row.pieces().isPresent()) {
            hover.add(Component.translatable("lexiscope.screen.drops.pool.hover"));
            if (row.pieces().get().most() > 0) hover.add(Component.translatable("lexiscope.screen.drops.pool.most.hover" + (mob.boss() ? "" : ".mob"), row.pieces().get().most()));
        } else if (row.chance().isEmpty() && row.kinds() > 0 && !isAway) hover.add(Component.translatable("lexiscope.screen.drops.sometimes"));
        if (!isCertain && !isAway && row.max() > 1 && row.pieces().isEmpty()) hover.add(Component.translatable("lexiscope.screen.drops.if_any", number(row)));
        if (row.isAlsoInPool() && !isAway) hover.add(Component.translatable("lexiscope.screen.drops.also_in_pool.hover"));
        return hover;
    }

    private int row(MobDrops.Row row, int index, int y) {
        Optional<LootView.Row> table = tables.filter(view -> index < view.rows().size()).map(view -> view.rows().get(index));
        String key = "row/" + index;
        List<Component> hover = hover(row);
        if (table.isEmpty() && row.kinds() > 0) hover.add(Component.translatable("lexiscope.screen.drops.row.hover"));
        ItemsPanel items = panel(row, index);
        Runnable click = table.isPresent() ? () -> host.toggle(table(key, table.get().table(), LootOrigin.OWN, inside(table.get()))) : items == null ? null : () -> host.toggle(items);
        return entry(new Entry(key, row.icon(), false, ScreenTexts.words(row.name()), "", note(row), value(row), table.map(LootView.Row::table).orElse(""), true, table.isPresent() && table.get().problems() > 0, canvas.size(36), false, row.why().isPresent(), hover, click), y);
    }

    /**
     * @param isDrop the icon is the item itself, so its hover text shows
     * @param amount right behind the name
     * @param middle before the value
     * @param below a second line, an id or some words
     * @param isFaint it does not come here or is still hidden
     * @param click null if nothing happens
     */
    private record Entry(String key, ItemStack icon, boolean isDrop, String name, String amount, String middle, String value, String below, boolean isId, boolean isBad, int height, boolean isQuiet, boolean isFaint, List<Component> hover, Runnable click) {
        private Entry withMiddleBelow() {
            return new Entry(key, icon, isDrop, name, amount, "", value, middle, false, false, height, isQuiet, isFaint, hover, click);
        }
    }

    private void back(Canvas.Rect place, boolean isSelected, boolean canClick) {
        if (isSelected || canClick && canvas.isOver(body) && canvas.isOver(place)) canvas.fill(place.x(), place.y(), place.width(), place.height(), isSelected ? StyleColor.PAGE_SELECTED_FILL : StyleColor.PAGE_HOVER_FILL);
    }

    private int entry(Entry one, int y) {
        Entry entry = one;
        // A reason has to be readable, so it goes below the name if there is no room beside it.
        if (entry.isFaint && !entry.middle.isEmpty() && entry.below.isEmpty()) {
            int dot = canvas.itemDot(), x = body.x() + Math.max(canvas.size(46), canvas.size(10) + 16 * dot);
            int end = Math.min(body.right() - canvas.size(62), body.right() - canvas.size(4) - canvas.width(entry.value, canvas.text) - canvas.size(12));
            if (!canvas.fits(entry.name, end - x - canvas.width(entry.middle, canvas.text) - canvas.size(8), canvas.text)) entry = entry.withMiddleBelow();
        }
        boolean isTwo = !entry.below.isEmpty();
        int letters = isTwo ? canvas.twoLines() : canvas.text.capitals(), height = Math.max(entry.height, !isTwo ? 0 : canvas.twoLineHeight() + (entry.isId || canvas.small == canvas.text ? 0 : canvas.size(4)));
        Canvas.Rect place = new Canvas.Rect(body.x(), y, body.width(), height);
        // Nothing of it can be seen
        if (place.bottom() <= body.y() || y >= body.bottom()) return place.bottom();
        back(new Canvas.Rect(place.x(), y, place.width(), height - canvas.line), host.open().equals(entry.key), entry.click != null);
        canvas.fill(place.x(), place.bottom() - canvas.line, place.width(), canvas.line, StyleColor.PAGE_LINE);

        int dot = canvas.itemDot(), x = body.x() + Math.max(canvas.size(46), canvas.size(10) + 16 * dot), top = y + (height - canvas.line - letters) / 2, right = body.right() - canvas.size(4), middle = y + (height - canvas.line - canvas.text.capitals()) / 2;
        Canvas.Rect icon = new Canvas.Rect(body.x() + canvas.size(4), y, 16 * dot, height - canvas.line);
        canvas.icon(entry.icon, icon, dot);
        if (entry.isFaint && !entry.icon.isEmpty()) canvas.veil(icon, StyleColor.PAGE_FADE);
        // The words before the value stand below each other, unless a value needs more room.
        int end = Math.min(body.right() - canvas.size(62), right - canvas.width(entry.value, canvas.text) - canvas.size(12));
        int room = end - x - (entry.amount.isEmpty() ? 0 : canvas.width(entry.amount, canvas.text) + canvas.size(8)), middleRoom = entry.middle.isEmpty() ? 0 : canvas.width(entry.middle, canvas.text) + canvas.size(8);
        // The name matters more than the words behind it, they move into the hover text.
        boolean hasMiddle = middleRoom > 0 && canvas.fits(entry.name, room - middleRoom, canvas.text);
        // Words below the name end before the value. If they are too long, the value moves up.
        int before = (hasMiddle ? end - middleRoom : right - canvas.width(entry.value, canvas.text) - canvas.size(8)) - x;
        int value = isTwo && (entry.isId || hasMiddle || !canvas.fits(entry.below, before, canvas.small)) ? top : middle;
        canvas.textRight(entry.value, right, value, canvas.text, entry.isFaint ? StyleColor.PAGE_FAINT : entry.isQuiet ? StyleColor.PAGE_NOTE : StyleColor.PAGE_TEXT);
        if (hasMiddle) {
            canvas.textRight(entry.middle, end, value, canvas.text, entry.isFaint ? StyleColor.PAGE_FAINT : entry.isDrop ? StyleColor.PAGE_ID : StyleColor.PAGE_NOTE);
            end -= middleRoom;
            room -= middleRoom;
        }
        String name = canvas.fit(entry.name, room, canvas.text);
        canvas.text(name, x, top, canvas.text, entry.isFaint ? StyleColor.PAGE_FAINT : entry.isQuiet ? StyleColor.PAGE_BODY : StyleColor.PAGE_TEXT);
        canvas.text(entry.amount, x + canvas.width(name, canvas.text) + canvas.size(8), top, canvas.text, StyleColor.PAGE_NOTE);
        int second = top + letters - canvas.small.capitals();
        if (isTwo && entry.isId) id(entry.below, x, second, body.right() - x, entry.isBad);
        else if (isTwo) canvas.text(canvas.fit(entry.below, body.right() - x, canvas.small), x, second, canvas.small, entry.isFaint ? StyleColor.PAGE_FAINT : StyleColor.PAGE_NOTE);
        if (entry.isDrop && canvas.isOver(body) && canvas.tip().isEmpty()) {
            canvas.tip(new Canvas.Rect(place.x(), y, end - place.x(), height), entry.icon);
            // The rest of the line has a click of its own.
            canvas.pick(entry.click == null ? new Canvas.Rect(place.x(), y, end - place.x(), height) : new Canvas.Rect(place.x(), y, icon.right() - place.x(), height), entry.icon);
        }
        List<Component> hover = new ArrayList<>(entry.hover);
        if (isTwo && !entry.isId && !canvas.fits(entry.below, body.right() - x, canvas.small)) {
            hover.addFirst(Component.literal(entry.below));
            hover(new Canvas.Rect(x, second - canvas.size(3), body.right() - x, place.bottom() - second), hover);
        }
        if (!hasMiddle && middleRoom > 0) hover.addFirst(Component.literal(entry.middle));
        if (!name.equals(entry.name) && !entry.isDrop) hover.addFirst(Component.literal(entry.name));
        if (canvas.tip().isEmpty()) hover(place, hover);
        if (entry.click != null) spot(place, entry.click);
        return place.bottom();
    }

    // ------------------------------------------------------------ loot tables

    private TablePanel table(String key, String table, LootOrigin origin, String from) {
        return new TablePanel(key, mob, table, from, origin, locale, host::copy, other -> host.open(table(key, other, LootOrigin.OWN, ScreenTexts.text("tables.inside", table))));
    }

    private static String from(LootView.Use use) {
        return ScreenTexts.text("tables.from." + use.origin().name().toLowerCase(Locale.ROOT), use.from());
    }

    private String inside(LootView.Row row) {
        return tables.map(view -> view.uses().get(row.use())).map(use -> use.table().isEmpty() || use.table().equals(row.table()) ? from(use) : ScreenTexts.text("tables.inside", use.table())).orElse("");
    }
}
