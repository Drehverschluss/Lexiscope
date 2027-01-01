package com.drehverschluss.lexiscope.client;

import com.drehverschluss.lexiscope.network.CodexList.Line;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.ToIntFunction;
import java.util.stream.Stream;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;

/** What the list shows and in which order. Without client classes, so that the fixed tests can use it. */
public final class BossList {
    private static final List<ResourceLocation> VANILLA = Stream.of(Level.OVERWORLD, Level.NETHER, Level.END).map(key -> key.location()).toList();

    /** One button of the filter on the left. */
    public sealed interface Choice {
        boolean fits(Line boss);
    }

    public record All() implements Choice {
        @Override
        public boolean fits(Line boss) {
            return true;
        }
    }

    /** @param tier 0 for the bosses without one */
    public record Tier(int tier) implements Choice {
        @Override
        public boolean fits(Line boss) {
            return boss.tier() == tier;
        }
    }

    /** @param id empty for the bosses nobody knows a place of */
    public record Dimension(Optional<ResourceLocation> id) implements Choice {
        @Override
        public boolean fits(Line boss) {
            return boss.dimension().equals(id);
        }
    }

    private BossList() {}

    public static boolean hasTiers(List<Line> bosses) {
        return bosses.stream().anyMatch(boss -> boss.tier() > 0);
    }

    /** Only what really exists: the tiers, or the dimensions if no boss has a tier. */
    public static List<Choice> choices(List<Line> bosses) {
        List<Choice> choices = new ArrayList<>();
        choices.add(new All());
        if (hasTiers(bosses)) {
            bosses.stream().map(Line::tier).distinct().sorted(Comparator.comparingInt(BossList::tierOrder)).forEach(tier -> choices.add(new Tier(tier)));
        } else {
            bosses.stream().map(Line::dimension).distinct().sorted(Comparator.comparingInt(BossList::dimensionOrder).thenComparing(Optional::toString)).forEach(id -> choices.add(new Dimension(id)));
        }
        return choices;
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

    /** By tier, then by level, then by name. */
    public static List<Line> sorted(List<Line> lines, Function<EntityType<?>, String> names) {
        return lines.stream().filter(Line::boss).sorted(Comparator.comparingInt((Line boss) -> tierOrder(boss.tier())).thenComparingInt(Line::level)
                .thenComparing(boss -> names.apply(boss.type()), String.CASE_INSENSITIVE_ORDER).thenComparing(boss -> EntityType.getKey(boss.type()))).toList();
    }

    /** @param search every word has to be in the name of the boss or of its mod */
    public static List<Line> shown(List<Line> sorted, Choice choice, String search, boolean onlyUndefeated, ToIntFunction<EntityType<?>> kills, Function<EntityType<?>, String> names) {
        List<String> words = Stream.of(search.toLowerCase(Locale.ROOT).split("\\s+")).filter(word -> !word.isEmpty()).toList();
        return sorted.stream().filter(boss -> choice.fits(boss) && (!onlyUndefeated || kills.applyAsInt(boss.type()) == 0)).filter(boss -> {
            String text = (names.apply(boss.type()) + "\n" + boss.modName()).toLowerCase(Locale.ROOT);
            return words.stream().allMatch(text::contains);
        }).toList();
    }
}
