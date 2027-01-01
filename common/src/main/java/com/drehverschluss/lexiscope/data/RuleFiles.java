package com.drehverschluss.lexiscope.data;

import com.drehverschluss.lexiscope.Constants;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.Dynamic;
import com.mojang.serialization.JsonOps;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import net.minecraft.resources.FileToIdConverter;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.util.profiling.ProfilerFiller;

/**
 * Reads {@code data/<namespace>/lexiscope/drop_rules/*.json}: loot that a script or a mod gives to every hostile mob, or to the entries of {@link GroupFiles}. Lexiscope
 * only shows it. A single row that can't be used only loses itself.
 */
public final class RuleFiles extends SimplePreparableReloadListener<RuleFiles.Loaded> {
    private static final FileToIdConverter FILES = FileToIdConverter.json(Constants.MOD_ID + "/drop_rules");
    /** The source of every hostile mob that is no boss. */
    public static final String NORMAL = "normal";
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

    /** All items of a tag, equally likely. */
    public record Pool(ResourceLocation tag, Need need) {
        static final Codec<Pool> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                ResourceLocation.CODEC.fieldOf("tag").forGetter(Pool::tag),
                Need.CODEC.forGetter(Pool::need)).apply(instance, Pool::new));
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
     * @param table what can come, or {@code pools}
     * @param places only there, with the chances there
     * @param where a few words for everybody who is not at such a place
     * @param sources who has the row if {@code places} give the chance
     */
    public record Rule(String id, DropFiles.Look look, Map<String, Double> chance, Optional<String> chanceOf, boolean worldTier, Need need, Optional<ResourceLocation> table, List<Pool> pools, List<Place> places,
            Optional<String> where, List<String> sources) {
        static final Codec<Rule> CODEC = RecordCodecBuilder.<Rule>create(instance -> instance.group(
                Codec.STRING.fieldOf("id").forGetter(Rule::id),
                DropFiles.Look.codec("").forGetter(Rule::look),
                Codec.unboundedMap(Codec.STRING, Codec.doubleRange(0, 1)).optionalFieldOf("chance", Map.of()).forGetter(Rule::chance),
                Codec.STRING.optionalFieldOf("chance_of").forGetter(Rule::chanceOf),
                Codec.BOOL.optionalFieldOf("world_tier", false).forGetter(Rule::worldTier),
                Need.CODEC.forGetter(Rule::need),
                ResourceLocation.CODEC.optionalFieldOf("table").forGetter(Rule::table),
                Pool.CODEC.listOf().optionalFieldOf("pools", List.of()).forGetter(Rule::pools),
                Place.CODEC.listOf().optionalFieldOf("places", List.of()).forGetter(Rule::places),
                Codec.STRING.optionalFieldOf("where").forGetter(Rule::where),
                Codec.STRING.listOf().optionalFieldOf("sources", List.of(NORMAL)).forGetter(Rule::sources)).apply(instance, Rule::new));

        private Rule with(Map<String, Double> chance, List<Place> places, String name) {
            return new Rule(id, look.name().isEmpty() ? look.named(name) : look, chance, chanceOf, worldTier, need, table, pools, places, where, sources);
        }

        private Optional<String> problem() {
            if (table.isEmpty() && pools.isEmpty() && places.stream().noneMatch(place -> place.table.isPresent())) return Optional.of("needs a \"table\", \"pools\", or \"places\" with a table");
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

    /** @param worldTierFactor for the World Tiers 0, 1, 2 and so on, the last one also counts for higher ones */
    public record Rules(List<Double> worldTierFactor, Optional<BossHealth> bossHealth, List<Rule> rows) {
        public double factor(int worldTier) {
            return worldTierFactor.isEmpty() ? 1 : worldTierFactor.get(Math.clamp(worldTier, 0, worldTierFactor.size() - 1));
        }
    }

    public record Loaded(List<DropFiles.Named<Rules>> files, List<DropFiles.Broken> broken) {}

    /** The whole file, with rows that are still raw. */
    private record Raw(List<Double> factor, Optional<BossHealth> bossHealth, List<Dynamic<?>> rows, List<Dynamic<?>> dungeon) {
        static final Codec<Raw> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Codec.DOUBLE.listOf().optionalFieldOf("world_tier_factor", List.of()).forGetter(Raw::factor),
                BossHealth.CODEC.optionalFieldOf("boss_health").forGetter(Raw::bossHealth),
                Codec.PASSTHROUGH.listOf().optionalFieldOf("rows", List.of()).forGetter(Raw::rows),
                Codec.PASSTHROUGH.listOf().optionalFieldOf(DUNGEON, List.of()).forGetter(Raw::dungeon)).apply(instance, Raw::new));
    }

    /** The one of the last file that has one. */
    public static Optional<BossHealth> bossHealth() {
        return current.files.stream().flatMap(file -> file.content().bossHealth.stream()).reduce((before, later) -> later);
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
            files.add(new DropFiles.Named<>(file.file(), new Rules(file.content().factor, file.content().bossHealth, List.copyOf(good))));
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
