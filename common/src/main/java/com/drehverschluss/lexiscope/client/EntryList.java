package com.drehverschluss.lexiscope.client;

import com.drehverschluss.lexiscope.codex.MobKind;
import com.drehverschluss.lexiscope.codex.Steps;
import com.drehverschluss.lexiscope.network.CodexList.Line;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Stream;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;

/** What the lists show and in which order. Without client classes, so that the fixed tests can use it. */
public final class EntryList {
    private static final List<ResourceLocation> VANILLA = Stream.of(Level.OVERWORLD, Level.NETHER, Level.END).map(key -> key.location()).toList();

    /** The lists of the screen, each with its own filter. */
    public enum Section {
        BOSSES, MOBS;

        public String key() {
            return name().toLowerCase(Locale.ROOT);
        }

        /** What this section shows, in its order. */
        public List<Line> of(List<Line> lines, Function<Line, String> names) {
            Comparator<Line> byName = Comparator.comparing((Line line) -> plain(names.apply(line)), String.CASE_INSENSITIVE_ORDER).thenComparing(Line::id);
            return switch (this) {
                // By tier, then by level, then by name. Whoever is hidden has no place of its own, only its tier is known.
                case BOSSES -> lines.stream().filter(Line::boss).sorted(Comparator.comparingInt((Line boss) -> tierOrder(boss.tier())).thenComparing(Line::isHidden).thenComparingInt(Line::level).thenComparingInt(Line::number).thenComparing(byName)).toList();
                case MOBS -> lines.stream().filter(line -> !line.boss()).sorted(Comparator.comparing((Line mob) -> mob.special().isEmpty()).thenComparing(byName)).toList();
            };
        }

        /** Only what really exists. Bosses by tier, or by dimension if no boss has a tier. */
        public List<Choice> choices(List<Line> entries) {
            List<Choice> choices = new ArrayList<>();
            choices.add(new All());
            if (this == MOBS) entries.stream().map(Line::kind).distinct().sorted().forEach(kind -> choices.add(new Kind(kind)));
            else if (hasTiers(entries)) entries.stream().map(Line::tier).distinct().sorted(Comparator.comparingInt(EntryList::tierOrder)).forEach(tier -> choices.add(new Tier(tier)));
            else entries.stream().map(Line::dimension).distinct().sorted(Comparator.comparingInt(EntryList::dimensionOrder).thenComparing(Optional::toString)).forEach(id -> choices.add(new Dimension(id)));
            return choices;
        }
    }

    /** One button of the filter on the left. */
    public sealed interface Choice {
        boolean fits(Line entry);
    }

    public record All() implements Choice {
        @Override
        public boolean fits(Line entry) {
            return true;
        }
    }

    /** @param tier 0 for the bosses without one */
    public record Tier(int tier) implements Choice {
        @Override
        public boolean fits(Line entry) {
            return entry.tier() == tier;
        }
    }

    /** @param id empty for the bosses nobody knows a place of */
    public record Dimension(Optional<ResourceLocation> id) implements Choice {
        @Override
        public boolean fits(Line entry) {
            return entry.dimension().equals(id);
        }
    }

    public record Kind(MobKind kind) implements Choice {
        @Override
        public boolean fits(Line entry) {
            return entry.kind() == kind;
        }
    }

    private EntryList() {}

    /** Without dots and accents, so that "Wächter" stands before "Wolf". */
    private static String plain(String name) {
        return Normalizer.normalize(name, Normalizer.Form.NFD).replaceAll("\\p{M}", "");
    }

    public static boolean hasTiers(List<Line> bosses) {
        return bosses.stream().anyMatch(boss -> boss.tier() > 0);
    }

    /** Without a tier at the end. */
    private static int tierOrder(int tier) {
        return tier == 0 ? Integer.MAX_VALUE : tier;
    }

    private static int dimensionOrder(Optional<ResourceLocation> dimension) {
        if (dimension.isEmpty()) return Integer.MAX_VALUE;
        int vanilla = VANILLA.indexOf(dimension.get());
        return vanilla < 0 ? VANILLA.size() : vanilla;
    }

    /** One kill, or as many as it takes until everything about it is open. */
    public static boolean isDone(Line entry, int kills) {
        return kills >= Math.max(1, Steps.last(entry.steps()));
    }

    /** @param search every word has to be in the name of the entry or of its mod */
    public static List<Line> shown(List<Line> sorted, Choice choice, String search, boolean onlyOpen, Predicate<Line> isDone, Function<Line, String> names) {
        List<String> words = Stream.of(search.toLowerCase(Locale.ROOT).split("\\s+")).filter(word -> !word.isEmpty()).toList();
        return sorted.stream().filter(entry -> choice.fits(entry) && (!onlyOpen || !isDone.test(entry))).filter(entry -> {
            if (words.isEmpty()) return true;
            if (entry.isHidden()) return false;
            String text = (names.apply(entry) + "\n" + entry.modName()).toLowerCase(Locale.ROOT);
            return words.stream().allMatch(text::contains);
        }).toList();
    }
}
