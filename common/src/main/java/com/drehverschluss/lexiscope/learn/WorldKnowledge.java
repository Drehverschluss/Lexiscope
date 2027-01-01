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

/** What Lexiscope has learned by watching, the same for all players of a world ({@code data/lexiscope_knowledge.dat}). */
public final class WorldKnowledge extends WorldFile {
    private static final String NAME = "lexiscope_knowledge";

    private String fingerprint = "";
    /** What the values were calculated with when they were compared. Empty in worlds that were saved before there were connections to other mods. */
    private String calculation = "";
    private final Map<ResourceLocation, Place> places = new HashMap<>();
    private final Set<ResourceLocation> bosses = new HashSet<>();
    private final Map<ResourceLocation, Adjustment> adjustments = new HashMap<>();

    public static WorldKnowledge of(MinecraftServer server) {
        return open(server, NAME, WorldKnowledge::new, WorldKnowledge::load);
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

    /**
     * As soon as the values are calculated in another way, old differences are wrong: what was unknown then may be part of the calculation now and would count twice.
     *
     * @return something was forgotten
     */
    public boolean calculatedWith(String calculation) {
        if (calculation.equals(this.calculation)) return false;
        boolean had = !adjustments.isEmpty();
        adjustments.clear();
        this.calculation = calculation;
        setDirty();
        return had;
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
        calculation = tag.getString("calculation");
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
        tag.putString("calculation", calculation);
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
