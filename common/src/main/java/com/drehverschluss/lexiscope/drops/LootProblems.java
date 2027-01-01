package com.drehverschluss.lexiscope.drops;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.Reader;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.tags.TagKey;

/** Looks for mistakes in loot tables. */
final class LootProblems {
    private LootProblems() {}

    /** What is wrong with one table itself. Tables it names are only checked for being there. */
    static List<Problem> of(ResourceLocation id, LootTables tables, ResourceManager files) {
        Set<Problem> problems = new LinkedHashSet<>();
        if (!tables.exists(id)) return List.of(missing(id, tables, files));
        JsonObject json = tables.json(id);
        if (LootMath.objects(json.get("pools")).stream().allMatch(pool -> LootMath.objects(pool.get("entries")).isEmpty())) problems.add(new Problem(Problem.Kind.EMPTY_TABLE, id.toString(), ""));
        tables.links(id).stream().filter(other -> !tables.exists(other)).forEach(other -> problems.add(missing(other, tables, files)));
        tags(json, problems);
        return List.copyOf(problems);
    }

    static Problem missing(ResourceLocation id, LootTables tables, ResourceManager files) {
        Optional<Resource> file = files.getResource(id.withPath(path -> Registries.elementsDirPath(Registries.LOOT_TABLE) + "/" + path + ".json"));
        if (file.isPresent()) return new Problem(Problem.Kind.BROKEN_TABLE, id.toString(), String.join(", ", missingItems(file.get())));
        String name = last(id);
        Optional<ResourceLocation> meant = tables.ids().stream().filter(other -> last(other).equals(name))
                .min(Comparator.comparing((ResourceLocation other) -> !other.getNamespace().equals(id.getNamespace())).thenComparing(other -> !other.getPath().startsWith(id.getPath().substring(0, id.getPath().length() - name.length())))
                        .thenComparing(Comparator.naturalOrder()));
        return new Problem(Problem.Kind.MISSING_TABLE, id.toString(), meant.map(ResourceLocation::toString).orElse(""));
    }

    private static String last(ResourceLocation id) {
        return id.getPath().substring(id.getPath().lastIndexOf('/') + 1);
    }

    private static Set<String> missingItems(Resource file) {
        Set<String> missing = new TreeSet<>();
        try (Reader reader = file.openAsReader()) {
            items(JsonParser.parseReader(reader), missing);
        } catch (IOException | RuntimeException e) {
            return Set.of();
        }
        return missing;
    }

    private static void items(JsonElement element, Set<String> missing) {
        if (element instanceof JsonArray array) array.forEach(one -> items(one, missing));
        if (!(element instanceof JsonObject object)) return;
        String name = LootMath.text(object, "name");
        if (LootMath.type(object, "type").equals("item")) {
            ResourceLocation id = ResourceLocation.tryParse(name);
            if (id == null || !BuiltInRegistries.ITEM.containsKey(id)) missing.add(name);
        }
        object.asMap().values().forEach(one -> items(one, missing));
    }

    private static void tags(JsonElement element, Set<Problem> problems) {
        if (element instanceof JsonArray array) array.forEach(one -> tags(one, problems));
        if (!(element instanceof JsonObject object)) return;
        if (LootMath.type(object, "type").equals("tag")) {
            String name = LootMath.text(object, "name");
            if (LootTables.tag(name).isEmpty()) {
                ResourceLocation id = ResourceLocation.tryParse(name);
                boolean exists = id != null && BuiltInRegistries.ITEM.getTag(TagKey.create(Registries.ITEM, id)).isPresent();
                problems.add(new Problem(exists ? Problem.Kind.EMPTY_TAG : Problem.Kind.MISSING_TAG, "#" + name, ""));
            }
        }
        object.asMap().values().forEach(one -> tags(one, problems));
    }
}
