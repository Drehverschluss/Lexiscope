package com.drehverschluss.lexiscope.client;

import com.drehverschluss.lexiscope.Names;
import com.drehverschluss.lexiscope.data.AttackKind;
import com.drehverschluss.lexiscope.data.MobEntry.Place;
import com.drehverschluss.lexiscope.data.Range;
import com.drehverschluss.lexiscope.network.MobDetails;
import com.drehverschluss.lexiscope.places.PlaceOrigin;
import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;

/** Turns what the server says into short texts in the language of the player. Without client classes, so that the fixed tests can use it. */
public final class ScreenTexts {
    /** So many structures and biomes of a dimension are written out, the rest is in the hover text. */
    private static final int MOST_STRUCTURES = 4, MOST_BIOMES = 3;

    private ScreenTexts() {}

    public static String text(String key, Object... values) {
        return Component.translatable("lexiscope.screen." + key, values).getString();
    }

    public static String name(EntityType<?> type) {
        return type.getDescription().getString();
    }

    private static String named(ResourceLocation id, String... keys) {
        for (String key : keys) {
            String whole = key + "." + id.toLanguageKey();
            if (Language.getInstance().has(whole)) return Language.getInstance().getOrDefault(whole);
        }
        return Names.readable(id.getPath());
    }

    public static String dimension(ResourceLocation id) {
        return named(id, "lexiscope.dimension", "dimension");
    }

    /** Other mods also use {@code structure.<namespace>.<name>}. */
    public static String structure(ResourceLocation id) {
        return named(id, "lexiscope.structure", "structure");
    }

    public static String biome(ResourceLocation id) {
        return named(id, "biome");
    }

    /** "How to fight it", a text of a language file: {@code lexiscope.fight.<namespace>.<name>}. */
    public static Optional<String> fight(EntityType<?> type) {
        String key = "lexiscope.fight." + BuiltInRegistries.ENTITY_TYPE.getKey(type).toLanguageKey();
        return Language.getInstance().has(key) ? Optional.of(Language.getInstance().getOrDefault(key)) : Optional.empty();
    }

    // ------------------------------------------------------------ numbers

    /** "7,200" in English, "7.200" in German, at most one digit behind the point. */
    public static String number(double value, Locale locale) {
        NumberFormat format = NumberFormat.getNumberInstance(locale);
        format.setMaximumFractionDigits(1);
        return format.format(value);
    }

    public static String range(Range range, Locale locale) {
        String low = number(range.min(), locale), high = number(range.max(), locale);
        return low.equals(high) ? low : low + "–" + high;
    }

    /** {@code de_de} of the game is {@code de-DE} of Java. */
    public static Locale locale(String language) {
        return Locale.forLanguageTag(language.replace('_', '-'));
    }

    /** "Melee, ranged". */
    public static String attacks(List<AttackKind> kinds) {
        return kinds.stream().map(kind -> text("attack." + kind.getSerializedName())).collect(Collectors.joining(", "));
    }

    // ------------------------------------------------------------ places

    /**
     * @param main a place, otherwise something said about the places above it
     * @param hover empty without more to say
     */
    public record PlaceLine(String text, boolean main, List<String> hover) {}

    /** Everything about one dimension stays together, its name follows below. */
    public static List<PlaceLine> places(MobDetails.Places places) {
        List<PlaceLine> lines = new ArrayList<>();
        if (places.origin().isEmpty()) {
            lines.add(new PlaceLine(text(places.searching() ? "place.searching" : "place.unknown"), false, List.of()));
            return lines;
        }
        if (places.list().isEmpty()) lines.add(new PlaceLine(text("place.nowhere"), false, List.of()));
        Map<Optional<ResourceLocation>, List<Place>> byDimension = new LinkedHashMap<>();
        // Whoever is summoned can be summoned anywhere. The dimension of the entry is only for sorting then.
        for (Place place : places.list()) byDimension.computeIfAbsent(place.type() == Place.Kind.SUMMONED ? Optional.empty() : place.dimension(), id -> new ArrayList<>()).add(place);
        byDimension.forEach((dimension, here) -> {
            for (Place place : here) {
                if (place.type() == Place.Kind.SUMMONED) lines.add(new PlaceLine(text("place.summoned"), true, List.of()));
                if (place.type() == Place.Kind.NATURAL) lines.add(new PlaceLine(text(places.origin().get() == PlaceOrigin.FOUND ? "place.almost_everywhere" : "place.natural"), true, List.of()));
            }
            List<String> structures = names(here, Place.Kind.STRUCTURE), biomes = names(here, Place.Kind.BIOME);
            structures.stream().limit(MOST_STRUCTURES).forEach(name -> lines.add(new PlaceLine(name, true, List.of())));
            if (structures.size() > MOST_STRUCTURES) lines.add(new PlaceLine(text("place.more", structures.size() - MOST_STRUCTURES), false, structures));
            if (biomes.size() == 1) lines.add(new PlaceLine(text("place.biome", biomes.getFirst()), true, List.of()));
            if (biomes.size() > 1) {
                String some = biomes.stream().limit(MOST_BIOMES).collect(Collectors.joining(", "));
                lines.add(new PlaceLine(text("place.biomes", biomes.size() > MOST_BIOMES ? text("place.and_more", some, biomes.size() - MOST_BIOMES) : some), true, biomes.size() > MOST_BIOMES ? biomes : List.of()));
            }
            dimension.ifPresent(id -> lines.add(new PlaceLine(dimension(id), false, List.of())));
        });
        if (places.more() > 0) lines.add(new PlaceLine(text("place.more", places.more()), false, List.of()));
        if (places.origin().get() == PlaceOrigin.LEARNED) lines.add(new PlaceLine(text("place.learned"), false, List.of()));
        if (places.searching()) lines.add(new PlaceLine(text("place.searching_more"), false, List.of()));
        return lines;
    }

    private static List<String> names(List<Place> places, Place.Kind kind) {
        return places.stream().filter(place -> place.type() == kind).flatMap(place -> place.id().stream()).map(id -> kind == Place.Kind.BIOME ? biome(id) : structure(id)).distinct().sorted().toList();
    }
}
