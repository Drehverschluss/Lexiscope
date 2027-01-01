package com.drehverschluss.lexiscope.client.screen;

import com.drehverschluss.lexiscope.client.ClientCodex;
import com.drehverschluss.lexiscope.client.ScreenTexts;
import com.drehverschluss.lexiscope.client.style.Style;
import com.drehverschluss.lexiscope.client.style.StyleColor;
import com.drehverschluss.lexiscope.client.ui.Canvas;
import com.drehverschluss.lexiscope.codex.Steps;
import com.drehverschluss.lexiscope.data.AttackKind;
import com.drehverschluss.lexiscope.data.Range;
import com.drehverschluss.lexiscope.network.CodexList.Line;
import com.drehverschluss.lexiscope.network.MobDetails;
import com.drehverschluss.lexiscope.strength.Strength;
import com.drehverschluss.lexiscope.strength.StrengthSource;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.Difficulty;

/** The tab "Info": strength, location, how to fight it. Written anew in every picture, from top to bottom. */
final class InfoPage {
    /** A value with its name, and what the mouse shows. */
    private record Value(String name, String value, List<Component> hover) {}

    private final Canvas canvas;
    private final Canvas.Rect body;
    private final Locale locale;
    private final Difficulty difficulty;
    /** Where the values of the first column begin. */
    private int valueX;
    private Line entry;

    InfoPage(Canvas canvas, Canvas.Rect body, Minecraft minecraft) {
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
        if (details.isPresent()) {
            y = (details.get().open() < Steps.STRENGTH ? hidden(y) : strength(details.get(), y)) + canvas.size(12);
            y = location(details.get().places(), y) + canvas.size(12);
        } else if (isLate) y = canvas.paragraph(ScreenTexts.text("waiting"), body.x(), y, body.width(), canvas.text, StyleColor.PAGE_NOTE) + canvas.size(12);
        Optional<String> fight = entry.special().isPresent() ? Optional.empty() : ScreenTexts.fight(entry.type());
        if (fight.isEmpty() || details.isEmpty() && !isLate) return y - canvas.size(12);
        return canvas.paragraph(fight.get(), body.x(), head("fight", y), body.width(), canvas.text, StyleColor.PAGE_BODY);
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
        String count = kills + "/" + need, after = ScreenTexts.text(need == 1 ? "after_kill" : "after_kills", need);
        canvas.text("???", body.x(), y, canvas.text, StyleColor.PAGE_FAINT);
        canvas.textRight(count, body.right() - canvas.size(4), y, canvas.text, StyleColor.PAGE_FAINT);
        canvas.textRight(after, body.right() - canvas.size(4) - canvas.width(count, canvas.text) - canvas.size(12), y, canvas.text, StyleColor.PAGE_FAINT);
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

    private int location(MobDetails.Places places, int y) {
        y = head("location", y);
        if (entry.special().isPresent()) {
            String about = ScreenTexts.words(entry.special().get().about());
            return canvas.paragraph(about.isEmpty() ? ScreenTexts.text("place.unknown") : about, body.x(), y, body.width(), canvas.text, about.isEmpty() ? StyleColor.PAGE_NOTE : StyleColor.PAGE_BODY);
        }
        for (ScreenTexts.PlaceLine line : ScreenTexts.places(places)) {
            int end = canvas.paragraph(line.text(), body.x(), y, body.width(), canvas.text, line.main() ? StyleColor.PAGE_TEXT : StyleColor.PAGE_NOTE) + canvas.size(3);
            hover(new Canvas.Rect(body.x(), y, body.width(), end - y), line.hover().stream().<Component>map(Component::literal).toList());
            y = end;
        }
        return y;
    }
}
