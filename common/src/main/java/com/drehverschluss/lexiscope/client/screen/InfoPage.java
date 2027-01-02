package com.drehverschluss.lexiscope.client.screen;

import com.drehverschluss.lexiscope.client.ClientCodex;
import com.drehverschluss.lexiscope.client.MapStops;
import com.drehverschluss.lexiscope.client.ScreenTexts;
import com.drehverschluss.lexiscope.client.style.Style;
import com.drehverschluss.lexiscope.client.style.StyleColor;
import com.drehverschluss.lexiscope.client.ui.Canvas;
import com.drehverschluss.lexiscope.client.ui.Pictures;
import com.drehverschluss.lexiscope.codex.BossSteps;
import com.drehverschluss.lexiscope.codex.Sight.Part;
import com.drehverschluss.lexiscope.codex.Steps;
import com.drehverschluss.lexiscope.data.AttackKind;
import com.drehverschluss.lexiscope.data.Range;
import com.drehverschluss.lexiscope.network.CodexList.Line;
import com.drehverschluss.lexiscope.network.MobDetails;
import com.drehverschluss.lexiscope.scan.ScannerMod.Find;
import com.drehverschluss.lexiscope.strength.Strength;
import com.drehverschluss.lexiscope.strength.StrengthSource;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.Difficulty;

/** The tab "Info": strength, location, how to fight it. Written anew in every picture, from top to bottom. */
final class InfoPage {
    /** A value with its name, and what the mouse shows. */
    private record Value(String name, String value, List<Component> hover) {}

    /** What the page needs from the screen around it. */
    interface Host {
        /** What the button for the map does now. */
        MapStops.State map(Optional<List<Find>> finds);

        void showOnMap(Find find);
    }

    private final Canvas canvas;
    private final Canvas.Rect body;
    private final Locale locale;
    private final Difficulty difficulty;
    private final Host host;
    /** Where the values of the first column begin. */
    private int valueX;
    private Line entry;

    InfoPage(Canvas canvas, Canvas.Rect body, Minecraft minecraft, Host host) {
        this.host = host;
        this.canvas = canvas;
        this.body = body;
        locale = ScreenTexts.locale(minecraft.getLanguageManager().getSelected());
        difficulty = minecraft.level == null ? Difficulty.NORMAL : minecraft.level.getDifficulty();
    }

    /**
     * @param isLate nothing has come from the server for a while, so say that it is missing
     * @return the place below the last line
     */
    int draw(Line entry, Optional<MobDetails> details, int y, boolean isLate) {
        this.entry = entry;
        Optional<BossSteps> scanner = ClientCodex.scanner();
        if (entry.isHidden()) return hiddenBoss(scanner.orElse(BossSteps.USUAL), y);
        if (details.isPresent()) {
            boolean isKnown = details.get().sight().has(Part.STRENGTH);
            y = (isKnown ? strength(details.get(), y) : entry.boss() ? unscanned(scanner.orElse(BossSteps.USUAL), y) : hidden(y)) + canvas.size(12);
            y = location(details.get(), y) + canvas.size(12);
        } else if (isLate) y = canvas.paragraph(ScreenTexts.text("waiting"), body.x(), y, body.width(), canvas.text, StyleColor.PAGE_NOTE) + canvas.size(12);
        Optional<String> fight = entry.special().isPresent() ? Optional.empty() : ScreenTexts.fight(entry.type());
        if (fight.isEmpty() || details.isEmpty() && !isLate) return y - canvas.size(12);
        boolean isOpen = details.map(known -> known.sight().has(Part.FIGHT)).orElse(scanner.isEmpty());
        return canvas.paragraph(isOpen ? fight.get() : ScreenTexts.scanner(entry, scanner.orElse(BossSteps.USUAL), "this", BossSteps.Step.FIGHT), body.x(), head("fight", y), body.width(), canvas.text, StyleColor.PAGE_BODY);
    }

    // ------------------------------------------------------------ what was not scanned

    /** The server has not sent more than the tier, and what helps to find it. */
    private int hiddenBoss(BossSteps scanner, int y) {
        String unknown = ScreenTexts.text("hidden.value");
        y = head("location", unscanned(scanner, y) + canvas.size(12));
        canvas.text(ScreenTexts.text("hidden.name"), body.x(), y, canvas.text, StyleColor.PAGE_TEXT);
        canvas.text(unknown, body.x(), y += canvas.lineHeight(canvas.text) + canvas.size(6), canvas.text, StyleColor.PAGE_NOTE);
        y += canvas.lineHeight(canvas.text);
        if (entry.clue().map(clue -> clue.inStructure()).orElse(false)) y = mapOff(ScreenTexts.text("hidden.structure"), y) - canvas.size(3);
        return canvas.paragraph(ScreenTexts.scanner(entry, scanner, "this", BossSteps.Step.FIGHT), body.x(), head("fight", y + canvas.size(12)), body.width(), canvas.text, StyleColor.PAGE_BODY);
    }

    private int unscanned(BossSteps scanner, int y) {
        y = head("strength", y);
        List<Value> values = new ArrayList<>();
        for (String name : List.of("level", "health", "armor", "attack")) values.add(new Value(ScreenTexts.text(name), ScreenTexts.text("hidden.value"), List.of()));
        return note(ScreenTexts.scannerHint(entry, scanner), List.of(), grid(values, 0, y));
    }

    private int head(String key, int y) {
        String text = ScreenTexts.text(key);
        Style.Letters letters = canvas.largest(text, body.width());
        canvas.text(text, body.x(), y, letters, StyleColor.PAGE_TEXT);
        return y + letters.capitals() + canvas.size(16);
    }

    private int note(String text, List<Component> hover, int y) {
        int end = canvas.paragraph(text, body.x(), y, body.width(), canvas.text, StyleColor.PAGE_NOTE);
        hover(new Canvas.Rect(body.x(), y, body.width(), end - y), hover);
        return end;
    }

    /** Not for lines that are scrolled away. */
    private void hover(Canvas.Rect place, List<Component> lines) {
        if (canvas.isOver(body)) canvas.tip(place, lines);
    }

    // ------------------------------------------------------------ strength

    /** Until the player has killed enough of them. */
    private int hidden(int y) {
        y = head("strength", y);
        int kills = ClientCodex.kills(entry.key()), need = Steps.kills(entry.steps(), Steps.STRENGTH);
        String count = kills + "/" + need, after = ScreenTexts.afterKills(need, ClientCodex.scans());
        canvas.text("???", body.x(), y, canvas.text, StyleColor.PAGE_FAINT);
        canvas.textRight(count, body.right() - canvas.size(4), y, canvas.text, StyleColor.PAGE_FAINT);
        int right = body.right() - canvas.size(4) - canvas.width(count, canvas.text) - canvas.size(12);
        // At GUI scale 1 and in some languages all of it does not fit in one line.
        if (right - canvas.width(after, canvas.text) < body.x() + canvas.width("???", canvas.text) + canvas.size(12)) return canvas.paragraph(after, body.x(), y + canvas.lineHeight(canvas.text), body.width(), canvas.text, StyleColor.PAGE_FAINT);
        canvas.textRight(after, right, y, canvas.text, StyleColor.PAGE_FAINT);
        return y + canvas.lineHeight(canvas.text);
    }

    private int strength(MobDetails details, int y) {
        Optional<Strength> known = details.strength();
        y = head("strength", y);
        if (entry.special().isPresent()) return special(details.extras(), y);
        if (known.isEmpty()) return note(ScreenTexts.text(entry, "no_values"), List.of(), y);
        Strength strength = known.get();
        List<Value> values = new ArrayList<>();
        strength.level().ifPresent(level -> values.add(new Value(ScreenTexts.text("level"), ScreenTexts.range(level, locale), List.of())));
        values.add(new Value(ScreenTexts.text("health"), ScreenTexts.health(strength.health(), locale), ScreenTexts.parts(strength.parts(), Strength.Part::health, part -> ScreenTexts.health(part, locale))));
        List<Component> armor = new ArrayList<>(ScreenTexts.parts(strength.parts(), Strength.Part::armor, part -> ScreenTexts.range(part, locale)));
        if (strength.toughness().max() > 0) {
            armor.add(Component.translatable("lexiscope.screen.armor.hover", ScreenTexts.range(strength.toughness(), locale)));
            ScreenTexts.parts(strength.parts(), Strength.Part::toughness, part -> ScreenTexts.range(part, locale)).forEach(line -> armor.add(Component.literal("  ").append(line)));
        }
        armor.addAll(notes(strength, "armor"));
        values.add(new Value(ScreenTexts.text("armor"), ScreenTexts.range(strength.armor(), locale), armor));
        values.add(attack(strength));
        String kinds = ScreenTexts.attacks(strength.attackKinds()), name = ScreenTexts.text("combat");
        y = grid(values, canvas.width(name, canvas.text), y);
        // Does not depend on the columns above, it can be long.
        canvas.text(name, body.x(), y, canvas.text, StyleColor.PAGE_NOTE);
        y = canvas.paragraph(kinds, body.x() + valueX, y, body.width() - valueX, canvas.text, StyleColor.PAGE_TEXT) + canvas.size(3);
        if (details.here().isPresent()) y = note(ScreenTexts.here(details.here().get(), locale), List.of(Component.translatable("lexiscope.screen.here.hover")), y + canvas.size(4));
        if (strength.perPlayer().isPresent()) y = note(ScreenTexts.perPlayer(strength.perPlayer().get(), locale), List.of(), y + canvas.size(4));
        if (details.hidesMorePlayers()) y = note(ScreenTexts.scanner(entry, ClientCodex.scanner().orElse(BossSteps.USUAL), "more_players", BossSteps.Step.STRENGTH, BossSteps.Step.MORE_PLAYERS), List.of(), y + canvas.size(4));
        return strength.adjusted() ? note(ScreenTexts.text("adjusted"), List.of(Component.translatable(entry.boss() ? "lexiscope.screen.adjusted.hover" : "lexiscope.screen.adjusted.hover.mob")), y) : y;
    }

    /** What all of them have more than a normal mob. They are different mobs, so nothing else is sure. */
    private int special(List<StrengthSource.Extra> extras, int y) {
        if (extras.isEmpty()) return note(ScreenTexts.text("strength.special"), List.of(), y);
        y = canvas.paragraph(ScreenTexts.text("strength.extras"), body.x(), y, body.width(), canvas.text, StyleColor.PAGE_NOTE) + canvas.size(3);
        List<Value> values = new ArrayList<>();
        for (StrengthSource.Extra extra : extras) {
            String unit = extra.isShare() ? "%" : "";
            Range amount = extra.isShare() ? extra.amount().map(share -> share * 100) : extra.amount();
            values.add(new Value(ScreenTexts.text(extra.stat()), "+" + ScreenTexts.number(amount.min(), locale) + unit, amount.isFixed() ? List.of()
                    : List.of(Component.translatable("lexiscope.screen.strength.extras.hover", "+" + ScreenTexts.number(amount.max(), locale) + unit))));
        }
        return grid(values, 0, y);
    }

    /** The number is what a player really loses, so it follows the difficulty. */
    private Value attack(Strength strength) {
        Optional<Range> damage = strength.attackOnPlayers(difficulty);
        String name = ScreenTexts.text("attack");
        if (damage.isEmpty()) return new Value(name, "–", why(strength.attackKinds()));
        List<Component> hover = new ArrayList<>(ScreenTexts.parts(strength.parts(), Strength.Part::attack, part -> ScreenTexts.range(part, locale)));
        if (!hover.isEmpty() && !damage.equals(strength.attack())) hover.add(Component.translatable("lexiscope.screen.part.now", difficulty.getDisplayName(), ScreenTexts.range(damage.get(), locale)));
        hover.addAll(notes(strength, "attack"));
        hover.add(Component.translatable("lexiscope.screen.attack.hover", difficulty.getDisplayName()));
        if (strength.attackKinds().contains(AttackKind.MELEE) && strength.attackKinds().size() > 1) hover.add(Component.translatable("lexiscope.screen.attack.hover.melee"));
        return new Value(name, ScreenTexts.range(damage.get(), locale), hover);
    }

    private static List<Component> notes(Strength strength, String stat) {
        return strength.notes().stream().filter(note -> note.stat().equals(stat)).map(StrengthSource.Note::text).toList();
    }

    /** A dash needs a reason. */
    private static List<Component> why(List<AttackKind> kinds) {
        List<Component> lines = new ArrayList<>();
        if (!kinds.contains(AttackKind.NONE)) lines.add(Component.translatable("lexiscope.screen.attack.hover.none"));
        kinds.forEach(kind -> lines.add(Component.translatable("lexiscope.screen.attack.hover.none." + kind.getSerializedName())));
        return lines;
    }

    /** Two columns, or one if something does not fit. @param least the names of the first column take at least so much room, something below lines up with them */
    private int grid(List<Value> values, int least, int y) {
        int gap = canvas.size(12), half = (body.width() - gap) / 2, space = canvas.size(10), line = canvas.lineHeight(canvas.text) + canvas.size(3);
        int[] names = {least, 0};
        int most = 0;
        for (int i = 0; i < values.size(); i++) names[i % 2] = Math.max(names[i % 2], canvas.width(values.get(i).name, canvas.text));
        for (int i = 0; i < values.size(); i++) most = Math.max(most, names[i % 2] + space + canvas.width(values.get(i).value, canvas.text) - canvas.line);
        int columns = most <= half ? 2 : 1, widest = Math.max(names[0], names[1]);
        valueX = (columns == 2 ? names[0] : widest) + space;
        for (int i = 0; i < values.size(); i++) {
            Value value = values.get(i);
            int column = i % columns, x = body.x() + column * (half + gap), top = y + i / columns * line;
            canvas.text(value.name, x, top, canvas.text, StyleColor.PAGE_NOTE);
            canvas.text(value.value, x + (columns == 2 ? names[column] : widest) + space, top, canvas.text, StyleColor.PAGE_TEXT);
            hover(new Canvas.Rect(x, top - canvas.size(6), columns == 2 ? half : body.width(), line), value.hover);
        }
        return y + (values.size() + columns - 1) / columns * line;
    }

    // ------------------------------------------------------------ location

    private int location(MobDetails details, int y) {
        y = head("location", y);
        if (entry.special().isPresent()) {
            String about = ScreenTexts.words(entry.special().get().about());
            return canvas.paragraph(about.isEmpty() ? ScreenTexts.text("place.unknown") : about, body.x(), y, body.width(), canvas.text, about.isEmpty() ? StyleColor.PAGE_NOTE : StyleColor.PAGE_BODY);
        }
        for (ScreenTexts.PlaceLine line : ScreenTexts.places(details.places())) {
            int end = canvas.paragraph(line.text(), body.x(), y, body.width(), canvas.text, line.main() ? StyleColor.PAGE_TEXT : StyleColor.PAGE_NOTE) + canvas.size(3);
            hover(new Canvas.Rect(body.x(), y, body.width(), end - y), line.hover().stream().<Component>map(Component::literal).toList());
            y = end;
        }
        return map(details, y);
    }

    /** Nothing without a map, or if the mob is in no structure. */
    private int map(MobDetails details, int y) {
        MapStops.State state = host.map(details.finds());
        switch (state.kind()) {
            case NONE -> {
                return y;
            }
            case NOT_FOUND -> {
                return mapOff(ScreenTexts.text("map.not_found"), y);
            }
            case ELSEWHERE -> {
                return scanned(mapOff(ScreenTexts.text("map.travel", ScreenTexts.dimension(state.dimension().orElseThrow())), y));
            }
            default -> {}
        }
        Canvas.Rect place = mapPlace(y), inner = new Canvas.Rect(place.x() + canvas.line, place.y() + canvas.line, place.width() - 2 * canvas.line, place.height() - 2 * canvas.line);
        canvas.box(place, StyleColor.MAP_BORDER, StyleColor.MAP_BORDER);
        canvas.box(inner, canvas.isOver(body) && canvas.isOver(place) ? StyleColor.MAP_HOVER_FILL : StyleColor.MAP_FILL, StyleColor.MAP_LINE);
        int dot = Math.max(1, canvas.size(2.5)), gap = canvas.size(11), pin = Pictures.PIN.width(dot);
        String text = canvas.fit(ScreenTexts.text("map.show"), inner.width() - pin - 3 * gap, canvas.text);
        int x = place.x() + (place.width() - pin - gap - canvas.width(text, canvas.text)) / 2;
        Pictures.PIN.draw(canvas, x, place.y() + (place.height() - Pictures.PIN.height(dot)) / 2, dot, StyleColor.MAP_PIN);
        canvas.text(text, x + pin + gap, place.y() + (place.height() - canvas.text.capitals()) / 2, canvas.text, StyleColor.MAP_TEXT);
        // Not where it is scrolled away
        int top = Math.max(place.y(), body.y()), bottom = Math.min(place.bottom(), body.bottom());
        if (bottom > top) canvas.spot(new Canvas.Rect(place.x(), top, place.width(), bottom - top), () -> host.showOnMap(state.next().orElseThrow()));
        if (state.count() > 1) hover(place, List.of(Component.translatable("lexiscope.screen.map.count", state.number(), state.count()), Component.translatable("lexiscope.screen.map.count.hover").withStyle(ChatFormatting.GRAY)));
        return scanned(place.bottom() + canvas.size(12));
    }

    private Canvas.Rect mapPlace(int y) {
        return new Canvas.Rect(body.x(), y + canvas.size(9), body.width(), canvas.size(55));
    }

    /** It looks like the button, but nothing happens. @return the place below it */
    private int mapOff(String text, int y) {
        Canvas.Rect place = mapPlace(y);
        canvas.box(place, StyleColor.MAP_OFF_FILL, StyleColor.MAP_OFF_BORDER);
        String fitting = canvas.fit(text, place.width() - canvas.size(16), canvas.text);
        canvas.textIn(fitting, place, StyleColor.MAP_OFF_TEXT);
        if (!fitting.equals(text)) hover(place, List.of(Component.literal(text)));
        return place.bottom() + canvas.size(12);
    }

    /** Only while the player still has something to scan. */
    private int scanned(int y) {
        return entry.clue().isEmpty() ? y : note(ScreenTexts.text("map.scanned"), List.of(), y);
    }
}
