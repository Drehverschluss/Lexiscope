package com.drehverschluss.lexiscope.compat;

import com.drehverschluss.lexiscope.LootModifiers;
import com.drehverschluss.lexiscope.codex.CodexMob;
import com.drehverschluss.lexiscope.data.DropFiles.Look;
import com.drehverschluss.lexiscope.data.GroupFiles;
import com.drehverschluss.lexiscope.drops.DropSource;
import com.drehverschluss.lexiscope.drops.Drops;
import com.drehverschluss.lexiscope.drops.LootOrigin;
import com.drehverschluss.lexiscope.drops.Why;
import com.drehverschluss.lexiscope.places.Here;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.serialization.JsonOps;
import dev.shadowsoffire.apotheosis.Apoth;
import dev.shadowsoffire.apotheosis.loot.AffixLootEntry;
import dev.shadowsoffire.apotheosis.loot.AffixLootRegistry;
import dev.shadowsoffire.apotheosis.loot.LootCategory;
import dev.shadowsoffire.apotheosis.mobs.registries.AugmentRegistry;
import dev.shadowsoffire.apotheosis.mobs.registries.EliteRegistry;
import dev.shadowsoffire.apotheosis.mobs.registries.InvaderRegistry;
import dev.shadowsoffire.apotheosis.mobs.types.Augmentation;
import dev.shadowsoffire.apotheosis.mobs.types.Elite;
import dev.shadowsoffire.apotheosis.mobs.types.Invader;
import dev.shadowsoffire.apotheosis.mobs.util.BasicBossData;
import dev.shadowsoffire.apotheosis.mobs.util.EntityModifier;
import dev.shadowsoffire.apotheosis.socket.gem.Gem;
import dev.shadowsoffire.apotheosis.socket.gem.GemRegistry;
import dev.shadowsoffire.apotheosis.socket.gem.Purity;
import dev.shadowsoffire.apotheosis.tiers.Constraints;
import dev.shadowsoffire.apotheosis.tiers.GenContext;
import dev.shadowsoffire.apotheosis.tiers.TieredWeights;
import dev.shadowsoffire.apotheosis.tiers.WorldTier;
import dev.shadowsoffire.apotheosis.util.LootPatternMatcher;
import dev.shadowsoffire.apothic_attributes.modifiers.EquipmentSlotCompat;
import dev.shadowsoffire.placebo.json.WeightedItemStack;
import dev.shadowsoffire.placebo.codec.CodecProvider;
import dev.shadowsoffire.placebo.reload.DynamicHolder;
import dev.shadowsoffire.placebo.reload.DynamicRegistry;
import dev.shadowsoffire.placebo.systems.gear.GearSet;
import dev.shadowsoffire.placebo.systems.gear.GearSetRegistry;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import javax.annotation.Nullable;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.loot.LootTable;

/**
 * Loot of Apotheosis, tested with 8.9.1: gems, equipment with affixes that mobs wear, and what elites and invaders have. All weights and chances come from what the mod
 * has loaded, for the World Tier of the player who asks. Affixes, rarities and the purity of gems are rolled by the mod later, they are not shown.
 */
final class ApotheosisLoot implements DropSource {
    private static final String MOD = "apotheosis", GEMS = MOD + ":gems", AFFIX_LOOT = MOD + ":affix_loot", GEM_ENTRY = MOD + ":random_gem", AFFIX_ENTRY = MOD + ":random_affix_item";
    /** These change items that are already there, or only do something with a weapon that has such an affix. */
    private static final Set<String> HARMLESS = Set.of(MOD + ":affix_conversion", MOD + ":code_hook");
    private static final Look GEM = look("gem", 80), AFFIX_GEAR = look("affix_gear", 65), GEAR = look("elite_gear", 67), BONUS = look("elite_bonus", 68);
    private static final Look WORN = new Look(AFFIX_GEAR.name(), Optional.empty(), AFFIX_GEAR.order(), Optional.of("lexiscope.row.affix_gear.natural"), List.of(), false);
    /** What the game takes for everything a mob wears, unless somebody says something else. */
    private static final float USUAL = 0.085F;

    private final Field dropChance;
    /** For whom the last question was, entries of loot tables are read right after it. */
    private GenContext last;
    private RegistryOps<JsonElement> ops;

    ApotheosisLoot() {
        List.of(GemRegistry.INSTANCE, AffixLootRegistry.INSTANCE, AugmentRegistry.INSTANCE, EliteRegistry.INSTANCE, InvaderRegistry.INSTANCE, GearSetRegistry.INSTANCE, Purity.values(), LootPatternMatcher.class,
                EntityModifier.RandomAffixItemModifier.class, GenContext.class, EquipmentSlotCompat.class);
        try {
            dropChance = WeightedItemStack.class.getDeclaredField("dropChance");
            dropChance.setAccessible(true);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    private static Look look(String name, int order) {
        return new Look("lexiscope.row." + name, Optional.empty(), order, Optional.empty(), List.of(), false);
    }

    /** The stand-in is no player in the world, so nobody hears about it. */
    @Override
    public void prepare(ServerPlayer killer, Here here) {
        killer.setData(Apoth.Attachments.WORLD_TIER, tier(here));
        last = context(killer.server, here);
        ops = killer.server.registryAccess().createSerializationContext(JsonOps.INSTANCE);
    }

    private static WorldTier tier(@Nullable Here here) {
        return here == null || here.worldTier().isEmpty() ? WorldTier.HAVEN : WorldTier.values()[Math.clamp(here.worldTier().get() - 1, 0, WorldTier.values().length - 1)];
    }

    /** Without luck, as everywhere here. */
    private static GenContext context(MinecraftServer server, @Nullable Here here) {
        var level = here == null ? server.overworld() : here.level();
        var place = here == null ? level.getSharedSpawnPos() : here.place();
        return new GenContext(RandomSource.create(0), tier(here), 0, level.dimension(), level.getBiome(place), Set.of());
    }

    /** How likely each of them is. Nothing if none of them has any weight. */
    private static <T extends TieredWeights.Weighted> Map<T, Double> shares(Collection<T> all, GenContext now, Predicate<T> fits) {
        Map<T, Double> shares = new LinkedHashMap<>();
        double sum = 0;
        for (T one : all) {
            int weight = fits.test(one) ? Math.max(0, one.weights().getWeight(now.tier(), now.luck())) : 0;
            if (weight == 0) continue;
            shares.put(one, (double) weight);
            sum += weight;
        }
        double whole = sum;
        shares.replaceAll((one, weight) -> weight / whole);
        return shares;
    }

    private static <T extends CodecProvider<? super T>> List<T> bound(Collection<DynamicHolder<T>> holders) {
        return holders.stream().filter(DynamicHolder::isBound).map(DynamicHolder::get).toList();
    }

    // ------------------------------------------------------------ gems and affixes

    /** @param only empty for all gems that fit here */
    private static Map<Gem, Double> gems(GenContext now, Collection<Gem> only) {
        return only.isEmpty() ? shares(GemRegistry.INSTANCE.getValues(), now, Constraints.eval(now)) : shares(only, now, gem -> true);
    }

    /** With the purity that comes most often. */
    private static ItemStack stack(Gem gem, GenContext now, Set<Purity> only) {
        return gem.toStack(shares(only.isEmpty() ? Purity.ALL_PURITIES : only, now, purity -> true).entrySet().stream().max(Map.Entry.comparingByValue()).map(Map.Entry::getKey).orElse(Purity.CRACKED));
    }

    private static Map<AffixLootEntry, Double> gear(GenContext now, Collection<AffixLootEntry> only) {
        return only.isEmpty() ? shares(AffixLootRegistry.INSTANCE.getValues(), now, Constraints.eval(now)) : shares(only, now, entry -> true);
    }

    @Override
    public void collect(MinecraftServer server, Asked asked, Out out) {
        GenContext now = context(server, asked.here());
        out.asksPlayer();
        for (LootModifiers.Modifier one : LootModifiers.all(server)) {
            if (one.type().equals(GEMS)) entry(one, asked.table()).ifPresent(entry -> {
                double chance = entry.get("chance").getAsDouble();
                List<Drops.Item> items = new ArrayList<>();
                gems(now, byId(GemRegistry.INSTANCE, entry.get("gems"))).forEach((gem, share) -> items.add(new Drops.Item(stack(gem, now, purities(entry.get("purities"))), Optional.of(chance * share))));
                out.row(new Roll(GEM, Optional.of(chance), items), one.conditions(), LootOrigin.MODIFIER, one.file());
            });
            if (one.type().equals(AFFIX_LOOT)) entry(one, asked.table()).ifPresent(entry -> {
                double chance = entry.get("chance").getAsDouble();
                List<Drops.Item> items = new ArrayList<>();
                gear(now, byId(AffixLootRegistry.INSTANCE, entry.get("entries"))).forEach((gear, share) -> items.add(new Drops.Item(gear.stack(), Optional.of(chance * share))));
                out.row(new Roll(AFFIX_GEAR, Optional.of(chance), items), one.conditions(), LootOrigin.MODIFIER, one.file());
            });
        }
    }

    /** The first one whose pattern fits counts, as in the mod. */
    private static Optional<JsonObject> entry(LootModifiers.Modifier modifier, ResourceLocation table) {
        for (JsonElement one : modifier.json().getAsJsonArray("entries")) {
            JsonObject pattern = one.getAsJsonObject().getAsJsonObject("pattern");
            String path = pattern.get("path_regex").getAsString();
            if ((pattern.has("domain") ? LootPatternMatcher.of(pattern.get("domain").getAsString(), path) : LootPatternMatcher.of(path)).matches(table)) return Optional.of(one.getAsJsonObject());
        }
        return Optional.empty();
    }

    private static List<String> strings(@Nullable JsonElement list) {
        return list instanceof JsonArray array ? array.asList().stream().map(JsonElement::getAsString).toList() : List.of();
    }

    @Override
    public boolean knowsModifier(String type) {
        return type.equals(GEMS) || type.equals(AFFIX_LOOT) || HARMLESS.contains(type);
    }

    // ------------------------------------------------------------ conditions and entries

    @Override
    public Optional<JsonObject> condition(JsonObject condition) {
        if (!condition.get("condition").getAsString().equals(MOD + ":killed_by_real_player")) return Optional.empty();
        // Unlike in the game it has to be the one who has done it. A real player is what Lexiscope always means.
        JsonObject killer = json("condition", "minecraft:entity_properties");
        killer.addProperty("entity", "attacker");
        killer.add("predicate", json("type", "minecraft:player"));
        return Optional.of(killer);
    }

    @Override
    public Decides decides(JsonObject condition) {
        return condition.get("condition").getAsString().equals(MOD + ":has_world_tier") ? new Decides(false, true, new Why(Why.Kind.WORDS, List.of("lexiscope.why.world_tier"))) : null;
    }

    /** As the game would write them: one gem or one piece of gear, each with its weight. */
    @Override
    public List<JsonObject> entries(JsonObject entry) {
        return switch (entry.get("type").getAsString()) {
            case "placebo:stack_entry" -> {
                JsonObject stack = entry.getAsJsonObject("stack"), item = item(stack.get("id").getAsString(), 1), count = json("type", "minecraft:uniform"), set = json("function", "minecraft:set_count");
                count.add("min", entry.get("min"));
                count.add("max", entry.get("max"));
                set.add("count", count);
                JsonArray functions = new JsonArray();
                functions.add(set);
                if (stack.has("components")) {
                    JsonObject components = json("function", "minecraft:set_components");
                    components.add("components", stack.get("components"));
                    functions.add(components);
                }
                item.add("functions", functions);
                yield List.of(item);
            }
            case GEM_ENTRY, AFFIX_ENTRY -> {
                if (last == null) yield List.of(); // before anybody asks
                boolean isGem = entry.get("type").getAsString().equals(GEM_ENTRY);
                Map<ItemStack, Double> all = new LinkedHashMap<>();
                if (isGem) gems(last, byId(GemRegistry.INSTANCE, entry.get("gems"))).forEach((gem, share) -> all.put(stack(gem, last, purities(entry.get("purities"))), share));
                else gear(last, byId(AffixLootRegistry.INSTANCE, entry.get("entries"))).forEach((gear, share) -> all.put(gear.stack(), share));
                JsonArray entries = new JsonArray(), pools = new JsonArray();
                all.forEach((stack, share) -> {
                    JsonObject item = item(BuiltInRegistries.ITEM.getKey(stack.getItem()).toString(), (int) Math.round(share * 1e6)), components = json("function", "minecraft:set_components");
                    components.add("components", DataComponentPatch.CODEC.encodeStart(ops, stack.getComponentsPatch()).getOrThrow());
                    JsonArray functions = new JsonArray();
                    functions.add(components);
                    item.add("functions", functions);
                    entries.add(item);
                });
                JsonObject pool = new JsonObject(), table = new JsonObject(), inline = json("type", "minecraft:loot_table");
                pool.addProperty("rolls", 1);
                pool.add("entries", entries);
                pools.add(pool);
                table.add("pools", pools);
                inline.add("value", table);
                yield List.of(inline);
            }
            default -> List.of();
        };
    }

    private static <V extends CodecProvider<? super V>> List<V> byId(DynamicRegistry<V> registry, @Nullable JsonElement ids) {
        return strings(ids).stream().map(id -> registry.getValue(ResourceLocation.parse(id))).filter(Objects::nonNull).toList();
    }

    private static Set<Purity> purities(@Nullable JsonElement names) {
        return Arrays.stream(Purity.values()).filter(purity -> strings(names).contains(purity.getSerializedName())).collect(Collectors.toSet());
    }

    private static JsonObject item(String id, int weight) {
        JsonObject item = json("type", "minecraft:item");
        item.addProperty("name", id);
        item.addProperty("weight", weight);
        return item;
    }

    private static JsonObject json(String key, String value) {
        JsonObject json = new JsonObject();
        json.addProperty(key, value);
        return json;
    }

    // ------------------------------------------------------------ what mobs wear

    @Override
    public void mob(MinecraftServer server, CodexMob mob, Mob body, @Nullable Here here, Out out) {
        if (here == null) {
            out.asksPlayer();
            return;
        }
        GenContext now = context(server, here);
        switch (marker(mob)) {
            case Invader.BOSS_KEY -> invaders(now, out);
            case Elite.MINIBOSS_KEY -> elites(now, out);
            default -> {
                if (mob.special().isEmpty() && !mob.isBoss()) augmentations(now, here, body, out);
            }
        }
        out.asksPlayer();
    }

    /** Equipment that some of the mobs get right before they put on their own. */
    private static void augmentations(GenContext now, Here here, Mob body, Out out) {
        for (Augmentation one : AugmentRegistry.getAll()) {
            if (!one.canApply(here.level(), body, MobSpawnType.NATURAL, now)) continue;
            for (EntityModifier modifier : one.modifiers()) {
                if (!(modifier instanceof EntityModifier.RandomAffixItemModifier gear)) continue;
                List<Piece> pieces = new ArrayList<>();
                gear(now, bound(gear.entries())).forEach((entry, share) -> pieces.add(new Piece(entry.stack(), slot(entry.stack()), share * one.chance())));
                out.equips(one.canApply(here.level(), body, MobSpawnType.SPAWNER, now) ? AFFIX_GEAR : WORN, pieces, String.valueOf(AugmentRegistry.INSTANCE.getKey(one)));
            }
        }
    }

    private static EquipmentSlot slot(ItemStack item) {
        LootCategory category = LootCategory.forItem(item);
        return Arrays.stream(EquipmentSlot.values()).filter(slot -> category.getSlots().test(EquipmentSlotCompat.fromVanilla(slot))).findFirst().orElse(EquipmentSlot.MAINHAND);
    }

    // ------------------------------------------------------------ elites and invaders

    private static String marker(CodexMob mob) {
        return mob.special().flatMap(special -> special.file().content().marker()).flatMap(GroupFiles.Marker::persistentData).orElse("");
    }

    @Override
    public Collection<EntityType<?>> kinds(CodexMob group) {
        return switch (marker(group)) {
            case Invader.BOSS_KEY -> InvaderRegistry.INSTANCE.getValues().stream().<EntityType<?>>map(Invader::entity).distinct().toList();
            case Elite.MINIBOSS_KEY -> EliteRegistry.INSTANCE.getValues().stream().flatMap(one -> one.getEntities().stream()).<EntityType<?>>map(Holder::value).distinct().toList();
            default -> List.of();
        };
    }

    /** What a gear set gives: the piece that gets affixes and always drops, and all others. @param any how likely anything else of it drops */
    private record Worn(Map<Key, Double> affixed, Map<Key, Double> others, double hasAffixed, double any) {}

    /** An item with its components. */
    private record Key(Item item, DataComponentPatch components) {
        static Key of(ItemStack stack) {
            return new Key(stack.getItem(), stack.getComponentsPatch());
        }

        ItemStack stack() {
            return new ItemStack(BuiltInRegistries.ITEM.wrapAsHolder(item), 1, components);
        }
    }

    private Worn worn(BasicBossData data, GenContext now) {
        Map<Key, Double> affixed = new LinkedHashMap<>(), others = new LinkedHashMap<>();
        List<GearSet> sets = sets(data, now.tier());
        double hasAffixed = 0, any = 0, weights = sets.stream().mapToDouble(set -> weight(set, now)).sum();
        for (GearSet set : sets) {
            double share = weight(set, now) / weights;
            List<List<WeightedItemStack>> slots = Arrays.stream(GearSet.VALID_SLOTS).map(set::getPotentials).filter(all -> !all.isEmpty()).toList();
            double[] valid = slots.stream().mapToDouble(all -> part(all, one -> !LootCategory.forItem(one.getStack()).isNone())).toArray();
            double none = 1;
            for (double one : valid) none *= 1 - one;
            hasAffixed += share * (1 - none);
            double nothing = 1;
            for (int i = 0; i < slots.size(); i++) {
                // One of all pieces that can have affixes is chosen, each equally likely.
                double chosen = oneOf(valid, i), sum = slots.get(i).stream().mapToInt(one -> one.getWeight().asInt()).sum(), drops = 0;
                for (WeightedItemStack one : slots.get(i)) {
                    double p = share * one.getWeight().asInt() / sum, own = LootCategory.forItem(one.getStack()).isNone() ? 0 : chosen, chance = Math.min(1, chance(one));
                    Key key = Key.of(one.getStack());
                    if (own > 0) affixed.merge(key, p * own, Double::sum);
                    if (chance > 0) others.merge(key, p * (1 - own) * chance, Double::sum);
                    drops += one.getWeight().asInt() / sum * (1 - own) * chance;
                }
                nothing *= 1 - drops;
            }
            any += share * (1 - nothing);
        }
        return new Worn(affixed, others, hasAffixed, any);
    }

    private double chance(WeightedItemStack one) {
        try {
            float chance = dropChance.getFloat(one);
            return chance < 0 ? USUAL : chance;
        } catch (IllegalAccessException e) {
            throw new IllegalStateException(e);
        }
    }

    private static double weight(GearSet set, GenContext now) {
        return Math.max(0, set.getWeight() + Math.round(set.getQuality() * now.luck()));
    }

    private static List<GearSet> sets(BasicBossData data, WorldTier tier) {
        List<GearSet.SetPredicate> wanted = data.gearSets().getOrDefault(tier, List.of());
        return wanted.isEmpty() ? List.of() : GearSetRegistry.INSTANCE.getValues().stream().filter(set -> wanted.stream().anyMatch(one -> one.test(set))).toList();
    }

    private static double part(List<WeightedItemStack> all, Predicate<WeightedItemStack> which) {
        return (double) all.stream().filter(which).mapToInt(one -> one.getWeight().asInt()).sum() / all.stream().mapToInt(one -> one.getWeight().asInt()).sum();
    }

    /** How likely this one is chosen if it is there, when one of all that are there is chosen. */
    private static double oneOf(double[] there, int which) {
        double[] others = {1};
        for (int i = 0; i < there.length; i++) {
            if (i == which) continue;
            double[] next = new double[others.length + 1];
            for (int n = 0; n < others.length; n++) {
                next[n] += others[n] * (1 - there[i]);
                next[n + 1] += others[n] * there[i];
            }
            others = next;
        }
        double chosen = 0;
        for (int n = 0; n < others.length; n++) chosen += others[n] / (n + 1);
        return chosen;
    }

    private void invaders(GenContext now, Out out) {
        Map<Key, Double> affixed = new LinkedHashMap<>(), others = new LinkedHashMap<>();
        Map<ResourceKey<LootTable>, Double> bonus = new HashMap<>();
        double any = 0;
        for (Map.Entry<Invader, Double> one : shares(InvaderRegistry.INSTANCE.getValues(), now, Constraints.eval(now)).entrySet()) {
            double share = one.getValue();
            BasicBossData data = one.getKey().basicData();
            one.getKey().basicData().bonusLoot().tables().forEach(table -> bonus.merge(table, share, Double::sum));
            if (sets(data, now.tier()).isEmpty()) {
                gear(now, List.of()).forEach((entry, p) -> affixed.merge(Key.of(entry.stack()), p * share, Double::sum));
                continue;
            }
            Worn worn = worn(data, now);
            worn.affixed.forEach((key, p) -> affixed.merge(key, p * share, Double::sum));
            worn.others.forEach((key, p) -> others.merge(key, p * share, Double::sum));
            any += worn.any * share;
        }
        row(AFFIX_GEAR, Optional.of(affixed.values().stream().mapToDouble(p -> p).sum()), affixed, true, out);
        row(GEAR, Optional.of(any), others, true, out);
        bonus.forEach((table, share) -> {
            out.tableRow(BONUS, table.location(), share, "apotheosis invaders");
            out.addedTo(table.location(), share, "apotheosis invaders");
        });
    }

    /** Which elite it is depends on which mobs are around. So there only is a number if it is the same for all of them. */
    private void elites(GenContext now, Out out) {
        Map<Key, Double> affixed = new LinkedHashMap<>(), others = new LinkedHashMap<>();
        Map<ResourceKey<LootTable>, Double> bonus = new HashMap<>();
        List<Double> chances = new ArrayList<>(), any = new ArrayList<>();
        Collection<Elite> all = shares(EliteRegistry.INSTANCE.getValues(), now, Constraints.eval(now)).keySet();
        for (Elite one : all) {
            double chance = Math.clamp(one.afxData().chance(), 0, 1);
            Worn worn = worn(one.basicData(), now);
            one.basicData().bonusLoot().tables().forEach(table -> bonus.merge(table, 1.0 / all.size(), Double::sum));
            if (chance > 0) worn.affixed.keySet().forEach(key -> affixed.put(key, 0.0));
            worn.others.keySet().forEach(key -> others.put(key, 0.0));
            chances.add(chance * worn.hasAffixed);
            any.add(worn.any);
        }
        row(ranged(AFFIX_GEAR, chances), same(chances), affixed, false, out);
        row(ranged(GEAR, any), Optional.empty(), others, false, out);
        bonus.forEach((table, share) -> out.tableRow(BONUS, table.location(), share, "apotheosis elites"));
    }

    private static Optional<Double> same(List<Double> all) {
        return all.stream().mapToLong(one -> Math.round(one * 1e6)).distinct().count() == 1 ? Optional.of(all.getFirst()) : Optional.empty();
    }

    /** "25–45%" in place of a number. */
    private static Look ranged(Look look, List<Double> all) {
        long least = Math.round(100 * all.stream().mapToDouble(one -> one).min().orElse(0)), most = Math.round(100 * all.stream().mapToDouble(one -> one).max().orElse(0));
        return least == most ? look : new Look(look.name(), look.icon(), look.order(), Optional.of("lexiscope.row.depends_on_elite|" + least + "–" + most + "%"), look.filters(), look.rare());
    }

    private static void row(Look look, Optional<Double> chance, Map<Key, Double> items, boolean hasNumbers, Out out) {
        List<Drops.Item> all = new ArrayList<>();
        items.forEach((key, p) -> all.add(new Drops.Item(key.stack(), hasNumbers ? Optional.of(p) : Optional.empty())));
        out.row(new Roll(look, chance.filter(p -> p > 0), all), null, LootOrigin.EQUIPMENT, MOD);
    }
}
