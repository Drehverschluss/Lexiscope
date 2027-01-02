package com.drehverschluss.lexiscope.codex;

import com.drehverschluss.lexiscope.Constants;
import com.drehverschluss.lexiscope.data.DropFiles;
import com.drehverschluss.lexiscope.data.EntryFiles;
import com.drehverschluss.lexiscope.data.GroupFiles;
import com.drehverschluss.lexiscope.platform.Services;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import javax.annotation.Nullable;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NumericTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.DefaultAttributes;

/** All bosses and mobs of the server, found without a list of supported mods. Built at the start and after {@code /reload}, never changed in between. */
public final class Codex {
    private final Map<EntityType<?>, CodexMob> mobs;
    private final Set<EntityType<?>> hidden;
    private final List<CodexMob> groups;
    private final Map<Integer, CodexMob> byKey = new HashMap<>();
    private final Map<ResourceLocation, CodexMob> byId = new HashMap<>();

    private Codex(Map<EntityType<?>, CodexMob> mobs, Set<EntityType<?>> hidden, List<CodexMob> groups) {
        this.mobs = Collections.unmodifiableMap(mobs);
        this.hidden = Set.copyOf(hidden);
        this.groups = List.copyOf(groups);
        entries().forEach(one -> {
            byKey.put(one.key(), one);
            byId.put(one.id(), one);
        });
    }

    private record Seen(EntityType<?> type, MobKind kind, String modName) {}

    /**
     * Creates every mob once in memory, looks at it and throws it away. None of them enters the world.
     *
     * @param seenInFights mobs that had a boss bar in a fight in this world
     */
    public static Codex build(ServerLevel level, Set<ResourceLocation> seenInFights) {
        BossBars bars = new BossBars();
        List<Seen> seen = new ArrayList<>();
        for (EntityType<?> type : BuiltInRegistries.ENTITY_TYPE) {
            if (!DefaultAttributes.hasSupplier(type)) continue;
            Mob mob = create(type, level);
            if (mob == null) continue; // players and armor stands, experiments that are off, and what can't be created
            try {
                seen.add(new Seen(type, MobKind.of(mob), Services.PLATFORM.modName(BuiltInRegistries.ENTITY_TYPE.getKey(type).getNamespace(), mob.getClass())));
                bars.add(type, mob.getClass());
            } catch (RuntimeException | LinkageError e) {
                failed(type, e);
            } finally {
                discard(mob);
            }
        }
        Set<EntityType<?>> barBosses = bars.bosses();
        List<CodexMob> all = new ArrayList<>();
        Set<EntityType<?>> hidden = new HashSet<>();
        for (Seen one : seen) {
            Optional<EntryFiles.Merged> files = EntryFiles.of(BuiltInRegistries.ENTITY_TYPE.getKey(one.type));
            if (one.type.is(MobTags.HIDDEN) || files.flatMap(merged -> merged.entry().hidden()).orElse(false)) {
                hidden.add(one.type);
                continue;
            }
            FoundBy foundBy = foundBy(one.type, files, barBosses, seenInFights);
            int tagTier = MobTags.tier(one.type);
            int tier = !foundBy.boss ? 0 : tagTier > 0 ? tagTier : files.flatMap(merged -> merged.entry().tier()).orElse(0);
            all.add(new CodexMob(one.type, foundBy, tier, foundBy.boss && one.type.is(MobTags.MINIBOSS), one.kind, one.modName, files, Optional.empty()));
        }
        all.sort(Comparator.comparing((CodexMob mob) -> !mob.isBoss()).thenComparing(CodexMob::tier).thenComparing(CodexMob::id));
        Map<EntityType<?>, CodexMob> mobs = new LinkedHashMap<>();
        all.forEach(mob -> mobs.put(mob.type(), mob));
        Set<ResourceLocation> known = new HashSet<>();
        seen.forEach(one -> known.add(BuiltInRegistries.ENTITY_TYPE.getKey(one.type)));
        for (EntryFiles.Merged merged : EntryFiles.all()) {
            if (!known.contains(merged.entry().entity())) Constants.LOG.warn("Lexiscope: {} is not a mob, its files do nothing: {}", merged.entry().entity(), merged.files());
        }
        return new Codex(mobs, hidden, groups(seen));
    }

    /** The entries that stand for several mobs, one for each file. */
    private static List<CodexMob> groups(List<Seen> seen) {
        List<CodexMob> groups = new ArrayList<>();
        for (DropFiles.Named<GroupFiles.Group> file : GroupFiles.current().groups()) {
            EntityType<?> model = BuiltInRegistries.ENTITY_TYPE.get(file.content().model());
            if (seen.stream().noneMatch(one -> one.type == model)) {
                Constants.LOG.warn("Lexiscope: leaving out {}, {} is not a mob that can be shown", file.file(), file.content().model());
                continue;
            }
            String mod = file.content().mod().orElseGet(() -> Services.PLATFORM.modName(file.file().getNamespace(), Codex.class));
            groups.add(new CodexMob(model, FoundBy.NOTHING, 0, false, MobKind.SPECIAL, mod, Optional.empty(), Optional.of(new CodexMob.Special(groups.size(), file))));
        }
        return groups;
    }

    private static FoundBy foundBy(EntityType<?> type, Optional<EntryFiles.Merged> files, Set<EntityType<?>> barBosses, Set<ResourceLocation> seenInFights) {
        if (type.is(MobTags.NOT_BOSS)) return FoundBy.NOT_BOSS_TAG;
        if (MobTags.tier(type) > 0) return FoundBy.TIER_TAG;
        if (type.is(MobTags.BOSS)) return FoundBy.BOSS_TAG;
        if (type.is(MobTags.MINIBOSS)) return FoundBy.MINIBOSS_TAG;
        if (type.is(MobTags.COMMON_BOSSES)) return FoundBy.COMMON_TAG;
        if (files.flatMap(merged -> merged.entry().tier()).isPresent()) return FoundBy.FILE;
        if (barBosses.contains(type)) return FoundBy.BOSS_BAR;
        return seenInFights.contains(BuiltInRegistries.ENTITY_TYPE.getKey(type)) ? FoundBy.FIGHT : FoundBy.NOTHING;
    }

    /** The mob in memory only, or null if it is no mob or its mod throws an error. Call {@link #discard} when done. */
    @Nullable
    public static Mob create(EntityType<?> type, ServerLevel level) {
        try {
            Entity entity = type.create(level);
            if (entity instanceof Mob mob) return mob;
            if (entity != null) discard(entity);
        } catch (RuntimeException | LinkageError | StackOverflowError | AssertionError e) {
            failed(type, e);
        }
        return null;
    }

    public static void discard(Entity entity) {
        try {
            entity.discard();
        } catch (RuntimeException | LinkageError e) {
            failed(entity.getType(), e);
        }
    }

    private static void failed(EntityType<?> type, Throwable error) {
        Constants.LOG.warn("Lexiscope: leaving out {}, its mod throws an error: {}", BuiltInRegistries.ENTITY_TYPE.getKey(type), error.toString());
        Constants.LOG.debug("Lexiscope: details", error);
    }

    /** Bosses first (by tier), then the other mobs. Without the entries that stand for several mobs. */
    public Collection<CodexMob> mobs() {
        return mobs.values();
    }

    /** All mobs, and the entries that stand for several of them. */
    public List<CodexMob> entries() {
        List<CodexMob> all = new ArrayList<>(mobs.values());
        all.addAll(groups);
        return all;
    }

    /** Only the entries that stand for several mobs. */
    public List<CodexMob> groups() {
        return groups;
    }

    /** The special entries this mob belongs to. */
    public List<CodexMob> groupsOf(Mob mob) {
        return groups.isEmpty() ? List.of() : groups.stream().filter(group -> fits(mob, group.special().orElseThrow().file().content())).toList();
    }

    private static boolean fits(Mob mob, GroupFiles.Group group) {
        EntityType<?> type = mob.getType();
        if (!group.members().isEmpty() && group.members().stream().noneMatch(one -> MobTags.fits(type, one))) return false;
        if (group.marker().isEmpty()) return true;
        GroupFiles.Marker marker = group.marker().get();
        return marker.tag().map(tag -> mob.getTags().contains(tag)).orElse(true) && marker.persistentData().map(name -> isSet(Services.PLATFORM.persistentData(mob).get(name))).orElse(true)
                && marker.saved().map(name -> isSet(mob.saveWithoutId(new CompoundTag()).get(name))).orElse(true);
    }

    private static boolean isSet(@Nullable Tag value) {
        return value != null && !(value instanceof NumericTag number && number.getAsDouble() == 0);
    }

    /** @param key as in packets */
    public Optional<CodexMob> get(int key) {
        return Optional.ofNullable(byKey.get(key));
    }

    public Optional<CodexMob> get(ResourceLocation id) {
        return Optional.ofNullable(byId.get(id));
    }

    public Optional<CodexMob> get(EntityType<?> type) {
        return Optional.ofNullable(mobs.get(type));
    }

    public boolean isHidden(EntityType<?> type) {
        return hidden.contains(type);
    }
}
