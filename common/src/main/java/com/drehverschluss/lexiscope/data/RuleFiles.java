package com.drehverschluss.lexiscope.data;

import com.drehverschluss.lexiscope.Constants;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.mojang.datafixers.util.Either;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.Dynamic;
import com.mojang.serialization.JsonOps;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.NavigableMap;
import java.util.Optional;
import java.util.TreeMap;
import java.util.stream.Stream;
import net.minecraft.resources.FileToIdConverter;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.util.ExtraCodecs.TagOrElementLocation;
import net.minecraft.util.StringRepresentable;
import net.minecraft.util.profiling.ProfilerFiller;

/**
 * Reads {@code data/<namespace>/lexiscope/drop_rules/*.json}: loot that a script or a mod gives to every hostile mob, or to the entries of {@link GroupFiles}. Lexiscope
 * only shows it. A single row that can't be used only loses itself.
 */
public final class RuleFiles extends SimplePreparableReloadListener<RuleFiles.Loaded> {
    private static final FileToIdConverter FILES = FileToIdConverter.json(Constants.MOD_ID + "/drop_rules");
    /** The source of every hostile mob that is no boss, and those of bosses. */
    public static final String NORMAL = "normal", BOSS = "boss", MINIBOSS = "miniboss";
    /** The row that shows the list {@code dungeon} of a file. */
    private static final String DUNGEON = "dungeon";
    private static volatile Loaded current = new Loaded(List.of(), List.of());

    /**
     * What has to be reached before something can drop, one of both is enough. Without any source that knows levels or a World Tier nobody ever reaches them.
     */
    public record Need(Optional<Integer> level, Optional<Integer> worldTier) {
        public static final Need NOTHING = new Need(Optional.empty(), Optional.empty());
        static final MapCodec<Need> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
                Codec.INT.optionalFieldOf("from_level").forGetter(Need::level),
                Codec.INT.optionalFieldOf("or_world_tier").forGetter(Need::worldTier)).apply(instance, Need::new));
    }

    /** The id of a tag or table. {@code %s} in it stands for the stage. */
    public record Name(String text) {
        static final Codec<Name> CODEC = Codec.STRING.comapFlatMap(text -> ResourceLocation.tryParse(text.replace("%s", "1")) == null ? DataResult.error(() -> "not an id: " + text) : DataResult.success(new Name(text)), Name::text);

        public boolean hasStage() {
            return text.contains("%s");
        }

        public ResourceLocation at(int stage) {
            return ResourceLocation.parse(text.replace("%s", String.valueOf(stage)));
        }
    }

    /**
     * Items of a tag, equally likely.
     *
     * @param weight against the other pools, if one of them is chosen by weight
     * @param mostStage there are no better ones of this kind
     */
    public record Pool(Name tag, int weight, int mostStage, Need need) {
        static final Codec<Pool> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Name.CODEC.fieldOf("tag").forGetter(Pool::tag),
                Codec.intRange(1, 1_000_000).optionalFieldOf("weight", 1).forGetter(Pool::weight),
                Codec.intRange(0, 1000).optionalFieldOf("max", 1000).forGetter(Pool::mostStage),
                Need.CODEC.forGetter(Pool::need)).apply(instance, Pool::new));
    }

    /** How one item is found in several pools. */
    public enum Pick implements StringRepresentable {
        /** First one of the pools by weight, then one of its items. */
        POOL,
        /** All items of all pools are equally likely. */
        ITEM;

        @Override
        public String getSerializedName() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    /**
     * What a row chooses from.
     *
     * @param pools also called {@code kinds}, then one is chosen by weight
     * @param pick without it nobody knows how the script chooses between several pools, then the items have no numbers
     * @param without these are left out of every pool
     */
    public record Choice(List<Pool> pools, Optional<Pick> pick, List<TagOrElementLocation> without) {
        private record Raw(List<Pool> pools, List<Pool> kinds, Optional<Pick> pick, List<TagOrElementLocation> without) {}

        static final MapCodec<Choice> CODEC = RecordCodecBuilder.<Raw>mapCodec(instance -> instance.group(
                Pool.CODEC.listOf().optionalFieldOf("pools", List.of()).forGetter(Raw::pools),
                Pool.CODEC.listOf().optionalFieldOf("kinds", List.of()).forGetter(Raw::kinds),
                StringRepresentable.fromEnum(Pick::values).optionalFieldOf("pick").forGetter(Raw::pick),
                DropFiles.SEVERAL.optionalFieldOf("without", List.of()).forGetter(Raw::without)).apply(instance, Raw::new))
                .xmap(raw -> raw.kinds.isEmpty() ? new Choice(raw.pools, raw.pick, raw.without) : new Choice(raw.kinds, Optional.of(raw.pick.orElse(Pick.POOL)), raw.without), choice -> new Raw(choice.pools, List.of(), choice.pick, choice.without));
    }

    /** A number for every level from one on, as {@code {"1": 1, "25": 2}}. */
    private static final Codec<NavigableMap<Integer, Integer>> STEPS = Codec.unboundedMap(Codec.STRING.comapFlatMap(RuleFiles::whole, String::valueOf), Codec.INT).xmap(TreeMap::new, map -> map);

    private static DataResult<Integer> whole(String text) {
        try {
            return DataResult.success(Integer.parseInt(text));
        } catch (NumberFormatException e) {
            return DataResult.error(() -> "not a whole number: " + text);
        }
    }

    private static int at(NavigableMap<Integer, Integer> steps, int level, int otherwise) {
        Map.Entry<Integer, Integer> step = steps.floorEntry(level);
        return step == null ? otherwise : step.getValue();
    }

    private static int at(List<Integer> tiers, int tier, int otherwise) {
        return tiers.isEmpty() ? otherwise : tiers.get(Math.clamp(tier, 0, tiers.size() - 1));
    }

    /**
     * How good the items of a row are. The better one of both counts.
     *
     * @param byLevel for every level of the mob from one on
     * @param byWorldTier for the World Tiers 0, 1, 2 and so on, never less than that
     * @param oneLower how likely the stage is one lower, but never lower than the World Tier wants, and not for items that have no better stage
     */
    public record Stage(NavigableMap<Integer, Integer> byLevel, List<Integer> byWorldTier, double oneLower) {
        static final Codec<Stage> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                STEPS.optionalFieldOf("by_level", new TreeMap<>()).forGetter(Stage::byLevel),
                Codec.INT.listOf().optionalFieldOf("by_world_tier", List.of()).forGetter(Stage::byWorldTier),
                Codec.doubleRange(0, 1).optionalFieldOf("one_lower", 0.0).forGetter(Stage::oneLower)).apply(instance, Stage::new));

        /** How likely every stage is for a pool. */
        public Map<Integer, Double> of(int level, int worldTier, int most) {
            int least = at(byWorldTier, worldTier, 1), best = Math.max(at(byLevel, level, 1), least), top = Math.min(best, most);
            boolean canBeLower = oneLower > 0 && top == best && top - 1 >= Math.max(1, Math.min(least, top));
            return canBeLower ? Map.of(top, 1 - oneLower, top - 1, oneLower) : Map.of(top, 1.0);
        }
    }

    /**
     * The level that difficulty mods give to dropped equipment, set by a script of the pack. The highest number counts.
     *
     * @param byLevel for every level of a mob from one on
     * @param atLeast for mobs
     * @param bosses for every tier, a number or a range
     */
    public record PowerLevel(NavigableMap<Integer, Integer> byLevel, List<Least> atLeast, Map<Integer, Range> bosses, List<Least> bossesAtLeast) {
        private record Bosses(Map<Integer, Range> byTier, List<Least> atLeast) {
            private static final Codec<Bosses> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                    Codec.unboundedMap(Codec.STRING.comapFlatMap(RuleFiles::whole, String::valueOf), Range.CODEC).fieldOf("by_tier").forGetter(Bosses::byTier),
                    Least.CODEC.listOf().optionalFieldOf("at_least", List.of()).forGetter(Bosses::atLeast)).apply(instance, Bosses::new));
        }

        static final Codec<PowerLevel> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                STEPS.optionalFieldOf("by_level", new TreeMap<>()).forGetter(PowerLevel::byLevel),
                Least.CODEC.listOf().optionalFieldOf("at_least", List.of()).forGetter(PowerLevel::atLeast),
                Bosses.CODEC.optionalFieldOf("bosses", new Bosses(Map.of(), List.of())).forGetter(one -> new Bosses(one.bosses, one.bossesAtLeast)))
                .apply(instance, (levels, least, bosses) -> new PowerLevel(levels, least, bosses.byTier, bosses.atLeast)));

        /** @param zone the loot level of the place, 0 without one */
        public Range ofMob(Range levels, int worldTier, int zone) {
            int least = Math.max(1, least(atLeast, worldTier, zone));
            return levels.map(level -> Math.max(least, at(byLevel, (int) level, 1)));
        }

        /** Empty for a boss of a tier the file does not know. */
        public Optional<Range> ofBoss(int tier, int worldTier, int zone) {
            int least = least(bossesAtLeast, worldTier, zone);
            return Optional.ofNullable(bosses.get(tier)).map(range -> range.map(level -> Math.max(least, level)));
        }

        private static int least(List<Least> all, int worldTier, int zone) {
            return all.stream().mapToInt(one -> switch (one.of) {
                case WORLD_TIER -> worldTier == 0 ? 0 : worldTier + one.plus;
                case ZONE -> zone == 0 ? 0 : zone + one.plus;
            }).max().orElse(0);
        }
    }

    /** A number the Power Level is never below: {@code "world_tier"} or {@code {"of": "world_tier", "plus": 1}}. */
    public record Least(Of of, int plus) {
        public enum Of implements StringRepresentable {
            WORLD_TIER, ZONE;

            @Override
            public String getSerializedName() {
                return name().toLowerCase(Locale.ROOT);
            }
        }

        private static final Codec<Of> NAME = StringRepresentable.fromEnum(Of::values);
        static final Codec<Least> CODEC = Codec.either(NAME, RecordCodecBuilder.<Least>create(instance -> instance.group(
                NAME.fieldOf("of").forGetter(Least::of),
                Codec.INT.optionalFieldOf("plus", 0).forGetter(Least::plus)).apply(instance, Least::new)))
                .xmap(either -> either.map(of -> new Least(of, 0), least -> least), least -> least.plus == 0 ? Either.left(least.of) : Either.right(least));
    }

    /**
     * Another chance at some places. The first one that fits counts.
     *
     * @param where {@code structures}, {@code biomes} and {@code dimension}, as in a location predicate of the game
     */
    public record Place(JsonObject where, Optional<ResourceLocation> table, double chance, Optional<String> note) {
        static final List<String> KEYS = List.of("dimension", "structures", "biomes");

        private record Raw(Optional<JsonElement> dimension, Optional<JsonElement> structures, Optional<JsonElement> biomes, Optional<ResourceLocation> table, double chance, Optional<String> note) {}

        static final Codec<Place> CODEC = RecordCodecBuilder.<Raw>create(instance -> instance.group(
                ExtraCodecs.JSON.optionalFieldOf("dimension").forGetter(Raw::dimension),
                ExtraCodecs.JSON.optionalFieldOf("structures").forGetter(Raw::structures),
                ExtraCodecs.JSON.optionalFieldOf("biomes").forGetter(Raw::biomes),
                ResourceLocation.CODEC.optionalFieldOf("table").forGetter(Raw::table),
                Codec.doubleRange(0, 1).fieldOf("chance").forGetter(Raw::chance),
                Codec.STRING.optionalFieldOf("note").forGetter(Raw::note)).apply(instance, Raw::new)).comapFlatMap(raw -> {
                    JsonObject where = new JsonObject();
                    raw.dimension.ifPresent(one -> where.add("dimension", one));
                    raw.structures.ifPresent(one -> where.add("structures", one));
                    raw.biomes.ifPresent(one -> where.add("biomes", one));
                    return where.isEmpty() ? DataResult.error(() -> "a place needs one of " + KEYS) : DataResult.success(new Place(where, raw.table, raw.chance, raw.note));
                }, place -> new Raw(Optional.ofNullable(place.where.get("dimension")), Optional.ofNullable(place.where.get("structures")), Optional.ofNullable(place.where.get("biomes")), place.table, place.chance, place.note));
    }

    /**
     * One line of "Chance per kill".
     *
     * @param look without a name {@code lexiscope.row.<namespace>.<id>}
     * @param chance for every source, a source without one does not have this row
     * @param chanceOf another row of the file whose chances count
     * @param worldTier the chance grows with the World Tier
     * @param table what can come, or {@code choice}
     * @param oneOfChest the table is opened like a chest, with everything mods put into it, and one stack of all that comes
     * @param stage what {@code %s} in the names of tables and tags stands for
     * @param places only there, with the chances there
     * @param where a few words for everybody who is not at such a place
     * @param sources who has the row if {@code places} give the chance
     */
    public record Rule(String id, DropFiles.Look look, Map<String, Double> chance, Optional<String> chanceOf, boolean worldTier, Need need, Optional<Name> table, boolean oneOfChest, Choice choice, Optional<Stage> stage, List<Place> places,
            Optional<String> where, List<String> sources) {
        static final Codec<Rule> CODEC = RecordCodecBuilder.<Rule>create(instance -> instance.group(
                Codec.STRING.fieldOf("id").forGetter(Rule::id),
                DropFiles.Look.codec("").forGetter(Rule::look),
                Codec.unboundedMap(Codec.STRING, Codec.doubleRange(0, 1)).optionalFieldOf("chance", Map.of()).forGetter(Rule::chance),
                Codec.STRING.optionalFieldOf("chance_of").forGetter(Rule::chanceOf),
                Codec.BOOL.optionalFieldOf("world_tier", false).forGetter(Rule::worldTier),
                Need.CODEC.forGetter(Rule::need),
                Name.CODEC.optionalFieldOf("table").forGetter(Rule::table),
                Codec.BOOL.optionalFieldOf("one_of_chest", false).forGetter(Rule::oneOfChest),
                Choice.CODEC.forGetter(Rule::choice),
                Stage.CODEC.optionalFieldOf("stage").forGetter(Rule::stage),
                Place.CODEC.listOf().optionalFieldOf("places", List.of()).forGetter(Rule::places),
                Codec.STRING.optionalFieldOf("where").forGetter(Rule::where),
                Codec.STRING.listOf().optionalFieldOf("sources", List.of(NORMAL)).forGetter(Rule::sources)).apply(instance, Rule::new));

        private Rule with(Map<String, Double> chance, List<Place> places, String name) {
            return new Rule(id, look.name().isEmpty() ? look.named(name) : look, chance, chanceOf, worldTier, need, table, oneOfChest, choice, stage, places, where, sources);
        }

        private Optional<String> problem() {
            if (stage.isEmpty() && Stream.concat(table.stream(), choice.pools.stream().map(Pool::tag)).anyMatch(Name::hasStage)) return Optional.of("needs a \"stage\" for %s");
            if (table.isEmpty() && choice.pools.isEmpty() && places.stream().noneMatch(place -> place.table.isPresent())) return Optional.of("needs a \"table\", \"pools\", or \"places\" with a table");
            return chance.isEmpty() && places.isEmpty() ? Optional.of("needs a \"chance\", \"chance_of\" or \"places\"") : Optional.empty();
        }
    }

    /**
     * More health for bosses when several players are on the server, given by a script of the pack. Lexiscope only calculates with it.
     *
     * @param perPlayer for every player after the first one, as a share of the health the boss has with all other bonuses. 0.05 is 5 percent
     * @param mostPlayers players beyond this number change nothing
     * @param modifier the id of the attribute modifier the script uses, so that Lexiscope recognizes it on a real boss
     */
    public record BossHealth(double perPlayer, int mostPlayers, Optional<ResourceLocation> modifier) {
        static final Codec<BossHealth> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Codec.doubleRange(0, 100).fieldOf("per_player").forGetter(BossHealth::perPlayer),
                Codec.intRange(2, 10000).fieldOf("most_players").forGetter(BossHealth::mostPlayers),
                ResourceLocation.CODEC.optionalFieldOf("modifier").forGetter(BossHealth::modifier)).apply(instance, BossHealth::new));
    }

    /**
     * @param worldTierFactor for the World Tiers 0, 1, 2 and so on, the last one also counts for higher ones
     * @param accepted what {@code /lexiscope check} finds and is meant to be so, for all mobs and for everything that belongs to none: {@code "unknown_modifier"} or {@code "unknown_modifier some_mod:name"}
     */
    public record Rules(List<Double> worldTierFactor, Optional<BossHealth> bossHealth, Optional<PowerLevel> powerLevel, List<Rule> rows, List<String> accepted) {
        public double factor(int worldTier) {
            return worldTierFactor.isEmpty() ? 1 : worldTierFactor.get(Math.clamp(worldTier, 0, worldTierFactor.size() - 1));
        }
    }

    public record Loaded(List<DropFiles.Named<Rules>> files, List<DropFiles.Broken> broken) {}

    /** The whole file, with rows that are still raw. */
    private record Raw(List<Double> factor, Optional<BossHealth> bossHealth, Optional<PowerLevel> powerLevel, List<Dynamic<?>> rows, List<Dynamic<?>> dungeon, List<String> accepted, Optional<String> needsMod) implements DropFiles.ForMod {
        static final Codec<Raw> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Codec.DOUBLE.listOf().optionalFieldOf("world_tier_factor", List.of()).forGetter(Raw::factor),
                BossHealth.CODEC.optionalFieldOf("boss_health").forGetter(Raw::bossHealth),
                PowerLevel.CODEC.optionalFieldOf("power_level").forGetter(Raw::powerLevel),
                Codec.PASSTHROUGH.listOf().optionalFieldOf("rows", List.of()).forGetter(Raw::rows),
                Codec.PASSTHROUGH.listOf().optionalFieldOf(DUNGEON, List.of()).forGetter(Raw::dungeon),
                Codec.STRING.listOf().optionalFieldOf("accepted", List.of()).forGetter(Raw::accepted),
                DropFiles.NEEDS_MOD.forGetter(Raw::needsMod)).apply(instance, Raw::new));
    }

    /** The one of the last file that has one. */
    public static Optional<BossHealth> bossHealth() {
        return current.files.stream().flatMap(file -> file.content().bossHealth.stream()).reduce((before, later) -> later);
    }

    /** The one of the last file that has one. Without one nobody says anything about it. */
    public static Optional<PowerLevel> powerLevel() {
        return current.files.stream().flatMap(file -> file.content().powerLevel.stream()).reduce((before, later) -> later);
    }

    /** For tests: these rules count until it is closed. */
    public static AutoCloseable during(Loaded rules) {
        Loaded before = current;
        current = rules;
        return () -> current = before;
    }

    public static Loaded current() {
        return current;
    }

    @Override
    protected Loaded prepare(ResourceManager manager, ProfilerFiller profiler) {
        Map<ResourceLocation, String> texts = new TreeMap<>();
        List<DropFiles.Broken> broken = new ArrayList<>();
        DropFiles.text(FILES, manager, texts::put, broken);
        return read(texts, broken);
    }

    public static Loaded read(Map<ResourceLocation, String> texts, List<DropFiles.Broken> before) {
        List<DropFiles.Broken> broken = new ArrayList<>(before);
        List<DropFiles.Named<Rules>> files = new ArrayList<>();
        DropFiles.read(texts, Raw.CODEC, broken).forEach(file -> {
            List<Place> dungeon = list(file.file(), "dungeon", file.content().dungeon, Place.CODEC, broken);
            Map<String, Rule> rows = new LinkedHashMap<>();
            list(file.file(), "row", file.content().rows, Rule.CODEC, broken).forEach(rule -> rows.put(rule.id, rule));
            List<Rule> good = new ArrayList<>();
            for (Rule rule : rows.values()) {
                Map<String, Double> chance = rule.chanceOf.map(rows::get).map(Rule::chance).orElse(rule.chance);
                Rule whole = rule.with(chance, rule.places.isEmpty() && rule.id.equals(DUNGEON) ? dungeon : rule.places, "lexiscope.row." + file.file().getNamespace() + "." + rule.id);
                whole.problem().ifPresentOrElse(problem -> broken.add(new DropFiles.Broken(file.file(), "row \"" + rule.id + "\" " + problem)), () -> good.add(whole));
            }
            files.add(new DropFiles.Named<>(file.file(), new Rules(file.content().factor, file.content().bossHealth, file.content().powerLevel, List.copyOf(good), file.content().accepted)));
        });
        return new Loaded(List.copyOf(files), List.copyOf(broken));
    }

    private static <T> List<T> list(ResourceLocation file, String what, List<Dynamic<?>> raw, Codec<T> codec, List<DropFiles.Broken> broken) {
        List<T> all = new ArrayList<>();
        for (int i = 0; i < raw.size(); i++) {
            var result = codec.parse(raw.get(i));
            String where = what + " " + (i + 1) + raw.get(i).get("id").asString().result().map(id -> " (\"" + id + "\")").orElse("") + ": ";
            result.ifSuccess(all::add).ifError(error -> broken.add(new DropFiles.Broken(file, where + EntryFiles.firstLine(error.message()))));
        }
        return all;
    }

    @Override
    protected void apply(Loaded loaded, ResourceManager manager, ProfilerFiller profiler) {
        current = loaded;
        DropFiles.report(loaded.broken);
    }
}
