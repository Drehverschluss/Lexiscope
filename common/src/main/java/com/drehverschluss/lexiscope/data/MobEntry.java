package com.drehverschluss.lexiscope.data;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.Difficulty;

/**
 * One file in {@code data/<namespace>/lexiscope/entries/}. Only {@code entity} is required, every other field replaces what
 * Lexiscope finds on its own. The boss files of Boss Checklist Additions can be read without changes.
 *
 * @param byDifficulty some mods multiply the own values of their mobs when they appear, for example health by 1.25 on normal and by 1.5 on hard
 */
public record MobEntry(
        ResourceLocation entity,
        Optional<ResourceLocation> dimension,
        Optional<Place> location,
        Optional<List<Place>> locations,
        Optional<List<Place>> moreLocations,
        Optional<Integer> tier,
        Map<ResourceLocation, Range> baseAttributes,
        Map<Difficulty, Map<ResourceLocation, Double>> byDifficulty,
        Optional<List<Hit>> hits,
        Optional<List<AttackKind>> attack,
        Loot loot,
        Optional<List<String>> quests,
        Optional<Model> model,
        Optional<List<String>> accepted,
        Optional<Boolean> hidden) {

    private static final ResourceLocation ATTACK = ResourceLocation.withDefaultNamespace("generic.attack_damage");

    /** Every field a file can have. Anything else is probably a typo. */
    static final Set<String> FIELDS = Set.of("entity", "dimension", "location", "locations", "more_locations", "tier", "base_attributes", "by_difficulty", "hits", "attack", "loot_tables",
            "extra_drops", "only_own_loot", "scripted_loot", "late_loot", "quests", "model", "accepted", "hidden");

    private static final Codec<ResourceLocation> ATTRIBUTE = Codec.STRING.comapFlatMap(MobEntry::attribute, ResourceLocation::toString);

    public static final Codec<MobEntry> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            ResourceLocation.CODEC.fieldOf("entity").forGetter(MobEntry::entity),
            ResourceLocation.CODEC.optionalFieldOf("dimension").forGetter(MobEntry::dimension),
            Place.CODEC.optionalFieldOf("location").forGetter(MobEntry::location),
            Place.CODEC.listOf().optionalFieldOf("locations").forGetter(MobEntry::locations),
            Place.CODEC.listOf().optionalFieldOf("more_locations").forGetter(MobEntry::moreLocations),
            Codec.intRange(1, 6).optionalFieldOf("tier").forGetter(MobEntry::tier),
            Codec.unboundedMap(ATTRIBUTE, Range.CODEC)
                    .optionalFieldOf("base_attributes", Map.of()).forGetter(MobEntry::baseAttributes),
            Codec.unboundedMap(Difficulty.CODEC, Codec.unboundedMap(ATTRIBUTE, Codec.doubleRange(0, 1000)))
                    .optionalFieldOf("by_difficulty", Map.of()).forGetter(MobEntry::byDifficulty),
            Hit.CODEC.listOf(1, 16).optionalFieldOf("hits").forGetter(MobEntry::hits),
            AttackKind.LIST_CODEC.optionalFieldOf("attack").forGetter(MobEntry::attack),
            Loot.CODEC.forGetter(MobEntry::loot),
            Codec.STRING.listOf().optionalFieldOf("quests").forGetter(MobEntry::quests),
            Model.CODEC.optionalFieldOf("model").forGetter(MobEntry::model),
            Codec.STRING.listOf().optionalFieldOf("accepted").forGetter(MobEntry::accepted),
            Codec.BOOL.optionalFieldOf("hidden").forGetter(MobEntry::hidden)).apply(instance, MobEntry::new));

    /** "max_health" is short for "minecraft:generic.max_health". An attribute of a mod that is not installed is no mistake. */
    private static DataResult<ResourceLocation> attribute(String name) {
        ResourceLocation id = ResourceLocation.tryParse(name);
        if (id == null) return DataResult.error(() -> "not an attribute: " + name);
        if (BuiltInRegistries.ATTRIBUTE.containsKey(id)) return DataResult.success(id);
        ResourceLocation generic = id.withPrefix("generic.");
        if (BuiltInRegistries.ATTRIBUTE.containsKey(generic)) return DataResult.success(generic);
        if (id.getNamespace().equals(ResourceLocation.DEFAULT_NAMESPACE)) return DataResult.error(() -> "unknown attribute: " + name);
        return DataResult.success(id);
    }

    /** This entry with everything a later file says about the same mob. Base attributes are replaced one by one. */
    MobEntry with(MobEntry later) {
        Map<ResourceLocation, Range> attributes = new LinkedHashMap<>(baseAttributes);
        attributes.putAll(later.baseAttributes);
        // "location" and "locations" answer the same question, so a later file with one of them replaces both.
        boolean moved = later.location.isPresent() || later.locations.isPresent();
        // A later number for the attack damage means just this number, however the hits were calculated before.
        boolean newAttack = later.baseAttributes.containsKey(ATTACK);
        return new MobEntry(entity, later.dimension.or(() -> dimension), moved ? later.location : location, moved ? later.locations : locations, later.moreLocations.or(() -> moreLocations),
                later.tier.or(() -> tier), Map.copyOf(attributes), later.byDifficulty.isEmpty() ? byDifficulty : later.byDifficulty, newAttack ? later.hits : later.hits.or(() -> hits), later.attack.or(() -> attack), loot.with(later.loot),
                later.quests.or(() -> quests), later.model.or(() -> model), later.accepted.or(() -> accepted),
                later.hidden.or(() -> hidden));
    }

    public List<ResourceLocation> lootTables() {
        return loot.tables.orElse(List.of());
    }

    public List<ExtraDrop> extraDrops() {
        return loot.extraDrops.orElse(List.of());
    }

    public boolean onlyOwnLoot() {
        return loot.onlyOwn.orElse(false);
    }

    public boolean scriptedLoot() {
        return loot.scripted.orElse(false);
    }

    public boolean lateLoot() {
        return loot.late.orElse(false);
    }

    /** {@code location} and {@code locations} together, with the dimension of the entry where a place has none. Empty if the files say nothing, an empty list means nowhere. */
    public Optional<List<Place>> places() {
        if (location.isEmpty() && locations.isEmpty()) return Optional.empty();
        return Optional.of(Stream.concat(location.stream(), locations.stream().flatMap(List::stream))
                .map(this::inDimension).distinct().toList());
    }

    /** In addition to what Lexiscope finds, for mobs that also appear by code. Does not matter if {@link #places} knows something. */
    public List<Place> morePlaces() {
        return moreLocations.orElse(List.of()).stream().map(this::inDimension).toList();
    }

    private Place inDimension(Place place) {
        return new Place(place.type, place.id, place.dimension.or(() -> dimension));
    }

    /**
     * Everything about what it drops, in the same object as the rest.
     *
     * @param onlyOwn the mob rolls its table by itself, without the game noticing that something drops. So it drops nothing that it wears, and nothing that scripts
     *     and mods give to dying mobs, only what they add to the table itself
     * @param scripted for a mob with {@code onlyOwn}: a script of the pack has found a way to it, so what {@code drop_sources} give and the Power Level count anyway
     * @param late the loot only comes long after the death, when the game does not know any more who it was. Then it still counts as killed by a player, but nobody has done it
     */
    public record Loot(Optional<List<ResourceLocation>> tables, Optional<List<ExtraDrop>> extraDrops, Optional<Boolean> onlyOwn, Optional<Boolean> scripted, Optional<Boolean> late) {
        static final MapCodec<Loot> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
                ResourceLocation.CODEC.listOf().optionalFieldOf("loot_tables").forGetter(Loot::tables),
                ExtraDrop.CODEC.listOf().optionalFieldOf("extra_drops").forGetter(Loot::extraDrops),
                Codec.BOOL.optionalFieldOf("only_own_loot").forGetter(Loot::onlyOwn),
                Codec.BOOL.optionalFieldOf("scripted_loot").forGetter(Loot::scripted),
                Codec.BOOL.optionalFieldOf("late_loot").forGetter(Loot::late)).apply(instance, Loot::new));

        private Loot with(Loot later) {
            return new Loot(later.tables.or(() -> tables), later.extraDrops.or(() -> extraDrops), later.onlyOwn.or(() -> onlyOwn), later.scripted.or(() -> scripted), later.late.or(() -> late));
        }
    }

    /**
     * For mobs whose hits are not simply their attack damage: {@code times} the attack damage, {@code plus} something. Bonuses of other mods change the attack damage, so
     * they only count as far as the hit depends on it. With {@code "times": 0} the damage is fixed.
     *
     * @param attackDamage of this kind of the mob, for example of a small slime. Without it the one the mob has
     * @param times {@code min} belongs to the weakest hit, {@code max} to the strongest
     * @param plus like {@code times}, can be below 0
     * @param whole the mob only uses the whole part of its attack damage, like a bee
     */
    public record Hit(Optional<Double> attackDamage, Range times, Range plus, boolean whole) {
        public static final Codec<Hit> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Codec.doubleRange(0, 2048).optionalFieldOf("attack_damage").forGetter(Hit::attackDamage),
                Range.CODEC.optionalFieldOf("times", Range.of(1)).forGetter(Hit::times),
                Range.ANY_CODEC.optionalFieldOf("plus", Range.of(0)).forGetter(Hit::plus),
                Codec.BOOL.optionalFieldOf("whole", false).forGetter(Hit::whole)).apply(instance, Hit::new));
    }

    /** Where a mob can be found. {@code structure} and {@code biome} need an id. */
    public record Place(Kind type, Optional<ResourceLocation> id, Optional<ResourceLocation> dimension) {
        public static final Codec<Place> CODEC = RecordCodecBuilder.<Place>create(instance -> instance.group(
                StringRepresentable.fromEnum(Kind::values).fieldOf("type").forGetter(Place::type),
                ResourceLocation.CODEC.optionalFieldOf("id").forGetter(Place::id),
                ResourceLocation.CODEC.optionalFieldOf("dimension").forGetter(Place::dimension)).apply(instance, Place::new))
                .validate(place -> place.id.isEmpty() && (place.type == Kind.STRUCTURE || place.type == Kind.BIOME)
                        ? DataResult.error(() -> "a location of the type " + place.type.getSerializedName() + " needs an id")
                        : DataResult.success(place));

        public enum Kind implements StringRepresentable {
            STRUCTURE("structure"), BIOME("biome"), SUMMONED("summoned"), NATURAL("natural");

            private final String name;

            Kind(String name) {
                this.name = name;
            }

            @Override
            public String getSerializedName() {
                return name;
            }
        }
    }

    /**
     * A drop that is in no loot table, because the code of the mob gives it.
     *
     * @param chance 0 for something that never comes in a usual kill, then the note should say when
     * @param note something to know about it, a translation key or plain text
     * @param equipment the mob wears or holds it. The chance is the one for a drop, so without those that don't have it
     */
    public record ExtraDrop(ResourceLocation item, float chance, Range count, Optional<String> note, Optional<Equipped> equipment) {
        public static final Codec<ExtraDrop> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                ResourceLocation.CODEC.fieldOf("item").forGetter(ExtraDrop::item),
                Codec.floatRange(0, 1).optionalFieldOf("chance", 1F).forGetter(ExtraDrop::chance),
                Range.CODEC.optionalFieldOf("count", Range.of(1)).forGetter(ExtraDrop::count),
                Codec.STRING.optionalFieldOf("note").forGetter(ExtraDrop::note),
                StringRepresentable.fromEnum(Equipped::values).optionalFieldOf("equipment").forGetter(ExtraDrop::equipment)).apply(instance, ExtraDrop::new));

        /** Which of the mobs have it. */
        public enum Equipped implements StringRepresentable {
            ALWAYS, SOMETIMES;

            @Override
            public String getSerializedName() {
                return name().toLowerCase(Locale.ROOT);
            }
        }
    }

    /** Corrections for the picture of the mob. */
    public record Model(float scale, List<Float> offset, float rotation) {
        public static final Codec<Model> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                ExtraCodecs.POSITIVE_FLOAT.optionalFieldOf("scale", 1F).forGetter(Model::scale),
                Codec.FLOAT.listOf(2, 2).optionalFieldOf("offset", List.of(0F, 0F)).forGetter(Model::offset),
                Codec.FLOAT.optionalFieldOf("rotation", 0F).forGetter(Model::rotation)).apply(instance, Model::new));
    }
}
