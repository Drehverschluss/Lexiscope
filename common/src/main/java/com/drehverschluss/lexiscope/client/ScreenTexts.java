package com.drehverschluss.lexiscope.client;

import com.drehverschluss.lexiscope.Names;
import com.drehverschluss.lexiscope.codex.BossSteps;
import com.drehverschluss.lexiscope.data.AttackKind;
import com.drehverschluss.lexiscope.data.MobEntry.Place;
import com.drehverschluss.lexiscope.data.Range;
import com.drehverschluss.lexiscope.drops.Why;
import com.drehverschluss.lexiscope.network.CodexList;
import com.drehverschluss.lexiscope.network.CodexList.Line;
import com.drehverschluss.lexiscope.network.MobDetails;
import com.drehverschluss.lexiscope.places.Here;
import com.drehverschluss.lexiscope.places.PlaceOrigin;
import com.drehverschluss.lexiscope.strength.Strength;
import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import org.apache.commons.lang3.StringUtils;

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

    public static String name(Line entry) {
        return entry.isHidden() ? text("hidden.name") : ownName(entry) + EntryNames.behind(entry, ScreenTexts::ownName);
    }

    private static String ownName(Line entry) {
        return entry.special().map(special -> words(special.name())).orElseGet(() -> name(entry.type()));
    }

    // ------------------------------------------------------------ what a scanner would show

    /** "Danger Scanner 2 shows this.", with the tier that really helps where the boss lives. */
    public static String scanner(Line boss, BossSteps steps, String key, BossSteps.Step... needed) {
        int least = boss.clue().map(CodexList.Clue::least).orElse(1);
        return least == 0 ? text("scanner.none") : text("scanner." + key, steps.needed(List.of(needed), least));
    }

    /** What to do with a danger scanner at all. */
    public static String scannerHint(Line boss, BossSteps steps) {
        CodexList.Clue clue = boss.clue().orElse(new CodexList.Clue(1, true));
        if (clue.least() == 0) return text("scanner.none");
        int tier = steps.needed(List.of(BossSteps.Step.STRENGTH), clue.least());
        String hint = text((clue.inStructure() ? "scanner.scan" : "scanner.meet") + (tier > 1 ? ".tier" : ""), tier);
        return clue.least() > 1 ? hint + " " + text("scanner.below_ground") : hint;
    }

    /** What to do to see at all which boss it is. */
    public static String appearsHint(Line boss, BossSteps steps) {
        CodexList.Clue clue = boss.clue().orElse(new CodexList.Clue(1, true));
        int tier = clue.inStructure() ? steps.of(BossSteps.Step.APPEARS) : clue.least();
        if (!clue.inStructure() && tier == 0) return text("scanner.none");
        return text((clue.inStructure() ? "scanner.structure" : "scanner.meet") + (tier > 1 ? ".tier" : ""), tier);
    }

    /** How many kills show something about a normal mob, "after 20 kills". @param scans a danger scanner counts like the first one */
    public static String afterKills(int need, boolean scans) {
        return need == 1 ? text(scans ? "after_kill_or_scan" : "after_kill") : text("after_kills", need);
    }

    /** Some texts say "this boss", then there is another one for mobs. */
    public static String text(Line entry, String key) {
        return text(entry.boss() ? key : key + ".mob");
    }

    /** What files call a name can be a translation key or already the text. A value for the text can stand behind the key: {@code some.key|50%}. */
    public static String words(String keyOrText) {
        int end = keyOrText.indexOf('|');
        if (end > 0 && Language.getInstance().has(keyOrText.substring(0, end))) return Component.translatable(keyOrText.substring(0, end), keyOrText.substring(end + 1)).getString();
        return Language.getInstance().getOrDefault(keyOrText);
    }

    /** The keys for recipes, empty if no mod shows any. */
    public static String recipeKeys() {
        return RecipeViewer.get().map(viewer -> text("item.recipes", viewer.key(false).getString(), viewer.key(true).getString())).orElse("");
    }

    public static List<Component> copyHint(String id) {
        return List.of(Component.literal(id), Component.translatable("lexiscope.screen.tables.copy").withStyle(ChatFormatting.GRAY));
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

    /** "40%", "2.5%", "0.05%". The smaller, the more digits. */
    public static String percent(double chance, Locale locale) {
        double percent = chance * 100;
        if (percent > 0 && percent < 0.01) return "<" + percent(0.0001, locale);
        NumberFormat format = NumberFormat.getNumberInstance(locale);
        format.setMaximumFractionDigits(percent < 1 ? 2 : 1);
        // Only what is certain is 100%.
        return format.format(percent < 100 && percent > 99.9 ? 99.9 : percent) + "%";
    }

    /** For normal mobs, whose chances can be very small: "2.5%", but "1 in 12,500". */
    public static String rare(double chance, Locale locale) {
        return chance > 0 && chance < 0.01 ? text("drops.one_in", NumberFormat.getIntegerInstance(locale).format(Math.round(1 / chance))) : percent(chance, locale);
    }

    public static String range(Range range, Locale locale) {
        String low = number(range.min(), locale), high = number(range.max(), locale);
        return low.equals(high) ? low : low + "–" + high;
    }

    /** Nobody needs half a point of a large health. */
    public static String health(Range range, Locale locale) {
        return range(range.max() < 20 ? range : range.map(Math::round), locale);
    }

    /** "45 s", "12 min", "3 h", "2 days". Rounded up, so that it is never over too early. */
    public static String duration(long seconds) {
        if (seconds < 60) return text("time.seconds", seconds);
        if (seconds < 3600) return text("time.minutes", (seconds + 59) / 60);
        long hours = (seconds + 3599) / 3600;
        return hours < 48 ? text("time.hours", hours) : text("time.days", (hours + 23) / 24);
    }

    /** {@code de_de} of the game is {@code de-DE} of Java. */
    public static Locale locale(String language) {
        return Locale.forLanguageTag(language.replace('_', '-'));
    }

    /** "Melee, ranged". */
    public static String attacks(List<AttackKind> kinds) {
        return kinds.stream().map(kind -> text("attack." + kind.getSerializedName())).collect(Collectors.joining(", "));
    }

    // ------------------------------------------------------------ why not

    /** Why something does not come: "Only in the Nether", "If a skeleton kills it". */
    public static String why(Why why) {
        List<String> names = names(why);
        String some = String.join(", ", names.subList(0, Math.min(2, names.size())));
        if (names.size() > 2) some = text("place.and_more", some, names.size() - 2);
        return switch (why.kind()) {
            case WORDS, LEVEL -> why.kind() == Why.Kind.LEVEL ? text("why.level", some) : StringUtils.capitalize(some);
            case PLACE, LIGHTNING, CAPTAIN, CONDITIONS -> text("why." + why.kind().key());
            default -> names.isEmpty() ? text("why.place") : text("why." + why.kind().key(), some);
        };
    }

    /** All of them if the text is too short for them. */
    public static List<String> whyAll(Why why) {
        List<String> names = names(why);
        return names.size() > 2 ? names : List.of();
    }

    private static List<String> names(Why why) {
        return why.what().stream().map(one -> switch (why.kind()) {
            case WORDS -> words(one);
            case DIMENSION, BIOME, STRUCTURE, KILLER -> named(why.kind(), one);
            default -> one;
        }).distinct().toList();
    }

    /** Tags have no names in the game, so a file can give them one. Otherwise the id says enough. */
    private static String named(Why.Kind kind, String idOrTag) {
        boolean isTag = idOrTag.startsWith("#");
        ResourceLocation id = ResourceLocation.tryParse(isTag ? idOrTag.substring(1) : idOrTag);
        if (id == null) return idOrTag;
        String key = "lexiscope." + kind.key() + (isTag ? ".tag." : ".") + id.toLanguageKey().replace('/', '.');
        if (Language.getInstance().has(key)) return Language.getInstance().getOrDefault(key);
        if (isTag) return Names.readable(id.getPath());
        return switch (kind) {
            case DIMENSION -> dimension(id);
            case BIOME -> biome(id);
            case STRUCTURE -> structure(id);
            default -> BuiltInRegistries.ENTITY_TYPE.getOptional(id).map(ScreenTexts::name).orElseGet(() -> Names.readable(id.getPath()));
        };
    }

    /** "Here: The Nether, Soul Sand Valley, level 60". */
    public static String here(Here.View here, Locale locale) {
        List<String> parts = new ArrayList<>(List.of(dimension(here.dimension())));
        here.biome().ifPresent(id -> parts.add(biome(id)));
        here.structure().ifPresent(id -> parts.add(structure(id)));
        here.zone().ifPresent(zone -> parts.add(plain(zone)));
        here.mobLevel().ifPresent(level -> parts.add(text("here.level", range(level, locale))));
        here.worldTier().ifPresent(tier -> parts.add(text("here.world_tier", plain(tier))));
        return text("here", String.join(", ", parts));
    }

    /** Some mods put little pictures of a font of their own into their names, other fonts don't have them. */
    public static String plain(Component text) {
        return text.getString().codePoints().filter(Character::isBmpCodePoint).filter(one -> Character.getType(one) != Character.PRIVATE_USE)
                .collect(StringBuilder::new, StringBuilder::appendCodePoint, StringBuilder::append).toString().strip();
    }

    /** A name somebody else has written: without colors and breaks, whatever is in it. Never empty. */
    public static String oneLine(Component text) {
        String plain = ChatFormatting.stripFormatting(plain(text)).replaceAll("\\s+", " ").strip();
        return plain.isEmpty() ? "–" : plain;
    }

    // ------------------------------------------------------------ strength

    /** "+6,750", "-4". */
    private static String signed(Range range, String text) {
        return range.max() > 0 || range.min() >= 0 ? "+" + text : text;
    }

    /** How a value comes about, one line for each source: "Base 450", "Level 100: +6,750". Empty if nothing but the mob itself counts. */
    public static List<Component> parts(List<Strength.Part> parts, Function<Strength.Part, Range> value, Function<Range, String> text) {
        List<Component> lines = new ArrayList<>();
        for (int i = 1; i < parts.size(); i++) {
            Range added = value.apply(parts.get(i));
            if (!added.equals(Range.of(0))) lines.add(Component.translatable("lexiscope.screen.part", plain(parts.get(i).name()), signed(added, text.apply(added))));
        }
        if (!lines.isEmpty()) lines.addFirst(Component.translatable("lexiscope.screen.part.base", text.apply(value.apply(parts.getFirst()))));
        return lines;
    }

    /** "For one player. Each extra player adds 23 health and 3% attack, up to 5 players." */
    public static String perPlayer(Strength.PerPlayer more, Locale locale) {
        String now = more.players() < 2 ? text("per_player.one") : text("per_player.now", more.players());
        List<String> adds = new ArrayList<>();
        if (more.health().max() > 0) adds.add(text("per_player.health", health(more.health(), locale)));
        if (more.attack() > 0) adds.add(text("per_player.attack", number(more.attack() * 100, locale)));
        if (more.players() >= more.mostPlayers() || adds.isEmpty()) return now + " " + text("per_player.full");
        return now + " " + text("per_player.more", adds.size() == 1 ? adds.getFirst() : text("per_player.both", adds.get(0), adds.get(1)), more.mostPlayers());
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
