package com.drehverschluss.lexiscope.learn;

import com.drehverschluss.lexiscope.data.MobEntry.Place;
import com.drehverschluss.lexiscope.server.WorldFile;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.level.saveddata.SavedData;

/** What Lexiscope has learned by watching, the same for all players of a world ({@code data/lexiscope_knowledge.dat}). */
public final class WorldKnowledge extends WorldFile {
    private static final String NAME = "lexiscope_knowledge";

    private String fingerprint = "";
    private final Map<ResourceLocation, Place> places = new HashMap<>();
    private final Set<ResourceLocation> bosses = new HashSet<>();
    private final Map<ResourceLocation, Adjustment> adjustments = new HashMap<>();

    public static WorldKnowledge of(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(new SavedData.Factory<>(WorldKnowledge::new, (tag, registries) -> load(tag), DataFixTypes.SAVED_DATA_COMMAND_STORAGE), NAME);
    }

    public static WorldKnowledge load(CompoundTag tag) {
        WorldKnowledge knowledge = new WorldKnowledge();
        knowledge.load(tag, NAME);
        return knowledge;
    }

    /** With other mods or data packs the mobs can be stronger or weaker, so the values are learned again. Places and bosses stay true. */
    public void playedWith(String fingerprint) {
        if (fingerprint.equals(this.fingerprint)) return;
        if (!this.fingerprint.isEmpty()) adjustments.clear();
        this.fingerprint = fingerprint;
        setDirty();
    }

    public Map<ResourceLocation, Place> places() {
        return Collections.unmodifiableMap(places);
    }

    public void learnPlace(ResourceLocation boss, Place place) {
        places.put(boss, place);
        setDirty();
    }

    /** Mobs whose boss bar was seen in a fight. */
    public Set<ResourceLocation> bosses() {
        return Collections.unmodifiableSet(bosses);
    }

    public void learnBoss(ResourceLocation mob) {
        if (bosses.add(mob)) setDirty();
    }

    public Adjustment adjustment(ResourceLocation mob) {
        return adjustments.getOrDefault(mob, Adjustment.NONE);
    }

    public void adjust(ResourceLocation mob, Adjustment adjustment) {
        if (adjustment.equals(adjustment(mob))) return;
        if (adjustment.equals(Adjustment.NONE)) adjustments.remove(mob);
        else adjustments.put(mob, adjustment);
        setDirty();
    }

    @Override
    protected void read(CompoundTag tag) {
        fingerprint = tag.getString("fingerprint");
        each(tag.getCompound("places"), (id, all, key) -> Place.CODEC.parse(NbtOps.INSTANCE, all.get(key)).result().ifPresent(place -> places.put(id, place)));
        for (Tag one : tag.getList("bosses", Tag.TAG_STRING)) Optional.ofNullable(ResourceLocation.tryParse(one.getAsString())).ifPresent(bosses::add);
        each(tag.getCompound("adjustments"), (id, all, key) -> Adjustment.read(all, key).ifPresent(adjustment -> adjustments.put(id, adjustment)));
    }

    private interface Entry {
        void read(ResourceLocation id, CompoundTag all, String key);
    }

    private static void each(CompoundTag all, Entry entry) {
        for (String key : all.getAllKeys()) {
            ResourceLocation id = ResourceLocation.tryParse(key);
            if (id != null) entry.read(id, all, key);
        }
    }

    @Override
    protected void write(CompoundTag tag) {
        tag.putString("fingerprint", fingerprint);
        CompoundTag allPlaces = new CompoundTag(), allAdjustments = new CompoundTag();
        places.forEach((id, place) -> Place.CODEC.encodeStart(NbtOps.INSTANCE, place).ifSuccess(one -> allPlaces.put(id.toString(), one)));
        adjustments.forEach((id, adjustment) -> allAdjustments.put(id.toString(), adjustment.write()));
        ListTag allBosses = new ListTag();
        bosses.forEach(id -> allBosses.add(StringTag.valueOf(id.toString())));
        tag.put("places", allPlaces);
        tag.put("bosses", allBosses);
        tag.put("adjustments", allAdjustments);
    }
}
