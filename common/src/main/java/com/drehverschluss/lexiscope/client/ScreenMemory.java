package com.drehverschluss.lexiscope.client;

import com.drehverschluss.lexiscope.Constants;
import com.drehverschluss.lexiscope.client.EntryList.Section;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collection;
import java.util.EnumMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import javax.annotation.Nullable;
import net.minecraft.resources.ResourceLocation;

/**
 * What the screen remembers between two starts of the game: the list that was open last, the entry that was open in each of them, and which bosses this player has already seen in a list. A boss that
 * was in no list before is "new" until it is selected. The very first list makes nothing new. If the file is lost, only that is lost.
 */
public final class ScreenMemory {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    /** In place of a boss while the player has not found a single one: the list was there, so the next one is new. */
    private static final ResourceLocation NOBODY = ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, "nobody");

    private final Path file;
    private final Set<ResourceLocation> known = new TreeSet<>(), fresh = new TreeSet<>();
    private final Map<Section, ResourceLocation> selected = new EnumMap<>(Section.class);
    private Section section = Section.BOSSES;
    private boolean changed;

    public ScreenMemory(Path file) {
        this.file = file;
        if (!Files.exists(file)) return;
        try {
            JsonObject json = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
            read(json.getAsJsonArray("known"), known);
            read(json.getAsJsonArray("new"), fresh);
            for (Section one : Section.values()) {
                ResourceLocation id = json.has(key(one)) ? ResourceLocation.tryParse(json.get(key(one)).getAsString()) : null;
                if (id != null) selected.put(one, id);
                if (json.has("section") && json.get("section").getAsString().equals(one.key())) section = one;
            }
        } catch (IOException | RuntimeException e) {
            known.clear();
            fresh.clear();
            selected.clear();
            Constants.LOG.warn("Lexiscope: can't read {}, starting over: {}", file, e.toString());
        }
    }

    private static String key(Section section) {
        return section == Section.BOSSES ? "selected" : "selected_" + section.key();
    }

    private static void read(@Nullable JsonArray from, Set<ResourceLocation> to) {
        if (from == null) throw new JsonParseException("a list is missing");
        from.forEach(one -> Optional.ofNullable(ResourceLocation.tryParse(one.getAsString())).ifPresent(to::add));
    }

    /** All bosses of a list that has just arrived. */
    public void seen(Collection<ResourceLocation> bosses) {
        boolean first = known.isEmpty();
        if (bosses.isEmpty()) changed |= known.add(NOBODY);
        for (ResourceLocation boss : bosses) {
            if (!known.add(boss)) continue;
            changed = true;
            if (!first) fresh.add(boss);
        }
    }

    public boolean isNew(ResourceLocation boss) {
        return fresh.contains(boss);
    }

    public void select(Section section, ResourceLocation entry) {
        changed |= fresh.remove(entry) | !entry.equals(selected.put(section, entry));
    }

    public Optional<ResourceLocation> selected(Section section) {
        return Optional.ofNullable(selected.get(section));
    }

    public void open(Section section) {
        changed |= this.section != section;
        this.section = section;
    }

    public Section section() {
        return section;
    }

    /** Writes the file if something has changed. */
    public void save() {
        if (!changed) return;
        changed = false;
        JsonObject json = new JsonObject();
        json.addProperty("section", section.key());
        selected.forEach((one, id) -> json.addProperty(key(one), id.toString()));
        json.add("known", list(known));
        json.add("new", list(fresh));
        try {
            Files.createDirectories(file.getParent());
            Files.writeString(file, GSON.toJson(json));
        } catch (IOException e) {
            Constants.LOG.warn("Lexiscope: can't write {}: {}", file, e.toString());
        }
    }

    private static JsonArray list(Set<ResourceLocation> ids) {
        JsonArray array = new JsonArray();
        ids.forEach(id -> array.add(id.toString()));
        return array;
    }
}
