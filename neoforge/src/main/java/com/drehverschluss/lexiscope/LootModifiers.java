package com.drehverschluss.lexiscope;

import com.drehverschluss.lexiscope.drops.DropSource;
import com.drehverschluss.lexiscope.drops.DropSources;
import com.drehverschluss.lexiscope.drops.Finding;
import com.drehverschluss.lexiscope.drops.LootOrigin;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import java.io.Reader;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.FileToIdConverter;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.packs.resources.Resource;
import net.neoforged.neoforge.common.NeoForgeEventHandler;
import net.neoforged.neoforge.common.loot.IGlobalLootModifier;
import net.neoforged.neoforge.common.loot.LootModifierManager;

/**
 * The loot modifiers of NeoForge. Reads {@code neoforge:add_table}. Of the kinds other mods bring along it only shows the table or item they name, without a number:
 * what else they want only their mods know. A mod Lexiscope is connected with reads its own ones, see {@link DropSource#knowsModifier}.
 */
public final class LootModifiers implements DropSource {
    private static final FileToIdConverter FILES = FileToIdConverter.json("loot_modifiers");
    private static final String ADD_TABLE = "neoforge:add_table";
    /** What the field with the table or the item is usually called. */
    private static final List<String> TABLES = List.of("table", "loot_table", "lootTable"), ITEMS = List.of("item", "added_item", "new_item", "stack", "result");
    /** With one of these conditions it is about blocks and tools. */
    private static final Set<String> NOT_FOR_MOBS = Set.of("minecraft:block_state_property", "minecraft:match_tool", "minecraft:table_bonus");

    /** @param json as in its file */
    public record Modifier(String type, IGlobalLootModifier modifier, JsonObject json, String file) {
        public JsonElement conditions() {
            return json.get("conditions");
        }
    }

    private static LootModifierManager read;
    private static List<Modifier> all = List.of();
    /** Mods that can't even write down their own modifiers. */
    private static List<String> unreadable = List.of();

    /** All that are loaded. A new list comes with every {@code /reload}. */
    public static List<Modifier> all(MinecraftServer server) {
        LootModifierManager manager = manager();
        if (manager == read) return all;
        RegistryOps<JsonElement> ops = server.reloadableRegistries().get().createSerializationContext(JsonOps.INSTANCE);
        Map<ResourceLocation, JsonObject> files = files(server);
        List<Modifier> found = new ArrayList<>();
        List<IGlobalLootModifier> failed = new ArrayList<>();
        for (IGlobalLootModifier modifier : manager.getAllLootMods()) {
            Optional<JsonObject> json = Optional.empty();
            try {
                json = IGlobalLootModifier.DIRECT_CODEC.encodeStart(ops, modifier).result().filter(JsonElement::isJsonObject).map(JsonElement::getAsJsonObject);
            } catch (RuntimeException | LinkageError e) {
                Constants.LOG.debug("Lexiscope: details", e);
            }
            if (json.isEmpty() || !json.get().has("type")) failed.add(modifier);
            else found.add(new Modifier(json.get().get("type").getAsString(), modifier, json.get(), file(files, json.get())));
        }
        // What is left then are the files of kinds nobody has written down. Which of them is which does not matter, as long as there are as many.
        Set<String> types = found.stream().map(Modifier::type).collect(Collectors.toSet());
        List<Map.Entry<ResourceLocation, JsonObject>> left = files.entrySet().stream().filter(file -> file.getValue().has("type") && !types.contains(file.getValue().get("type").getAsString())).toList();
        if (left.size() == failed.size()) {
            for (int i = 0; i < left.size(); i++) found.add(new Modifier(left.get(i).getValue().get("type").getAsString(), failed.get(i), left.get(i).getValue(), left.get(i).getKey().toString()));
            failed.clear();
        }
        all = List.copyOf(found);
        unreadable = failed.stream().map(one -> one.getClass().getName()).toList();
        read = manager;
        return all;
    }

    @Override
    public void collect(MinecraftServer server, Asked asked, Out out) {
        for (Modifier one : all(server)) {
            if (one.type.equals(ADD_TABLE)) out.table(ResourceLocation.parse(one.json.get("table").getAsString()), one.conditions(), LootOrigin.MODIFIER, one.file);
            else if (!DropSources.knowsModifier(one.type)) {
                table(server, one.json).ifPresentOrElse(table -> out.maybeTable(table, one.conditions(), LootOrigin.MODIFIER, one.file), () -> item(one.json).ifPresent(item -> out.maybeItem(item, one.conditions(), one.file)));
            }
        }
    }

    /** The table a modifier of an unknown kind names. */
    private static Optional<ResourceLocation> table(MinecraftServer server, JsonObject json) {
        return TABLES.stream().filter(key -> json.has(key) && json.get(key).isJsonPrimitive()).map(key -> ResourceLocation.tryParse(json.get(key).getAsString())).filter(Objects::nonNull)
                .filter(id -> exists(server, id)).findFirst();
    }

    private static Optional<ResourceLocation> item(JsonObject json) {
        for (String key : ITEMS) {
            JsonElement value = json.get(key);
            if (value instanceof JsonObject stack) value = stack.get("id");
            ResourceLocation id = value != null && value.isJsonPrimitive() ? ResourceLocation.tryParse(value.getAsString()) : null;
            if (id != null && BuiltInRegistries.ITEM.containsKey(id)) return Optional.of(id);
        }
        return Optional.empty();
    }

    private static boolean exists(MinecraftServer server, ResourceLocation table) {
        return server.reloadableRegistries().getKeys(Registries.LOOT_TABLE).contains(table);
    }

    // ------------------------------------------------------------ for /lexiscope check

    /** Also modifiers of other mods, all of them name their table in the same condition. */
    @Override
    public void check(MinecraftServer server, Report report) {
        for (Modifier one : all(server)) {
            Set<ResourceLocation> targets = new HashSet<>();
            targets(one.conditions(), targets::add);
            targets.forEach(table -> report.add(Finding.Kind.LOST_MODIFIER, table, one.file));
            if (one.type.equals(ADD_TABLE)) {
                ResourceLocation table = ResourceLocation.parse(one.json.get("table").getAsString());
                if (!exists(server, table)) report.add(Finding.Kind.MISSING_TABLE, table, one.file);
            } else if (!DropSources.knowsModifier(one.type) && table(server, one.json).isEmpty() && item(one.json).isEmpty() && canBeForMobs(one.conditions(), targets)) {
                report.add(Finding.Kind.UNKNOWN_MODIFIER, ResourceLocation.parse(one.type), one.file);
            }
        }
        unreadable.forEach(name -> report.add(Finding.Kind.UNKNOWN_MODIFIER, ResourceLocation.fromNamespaceAndPath("java", name.toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z0-9._-]", "_")), name));
    }

    private static boolean canBeForMobs(JsonElement conditions, Set<ResourceLocation> tables) {
        if (!tables.isEmpty() && tables.stream().noneMatch(table -> table.getPath().startsWith("entities/"))) return false;
        return !(conditions instanceof JsonArray array) || array.asList().stream().noneMatch(one -> one instanceof JsonObject condition && condition.has("condition") && NOT_FOR_MOBS.contains(condition.get("condition").getAsString()));
    }

    private static void targets(JsonElement conditions, Consumer<ResourceLocation> out) {
        if (conditions instanceof JsonArray array) array.forEach(one -> targets(one, out));
        if (!(conditions instanceof JsonObject object)) return;
        // "Not for this table" is right, whether there is one or not.
        if (object.has("condition") && object.get("condition").getAsString().equals("minecraft:inverted")) return;
        if (object.has("loot_table_id") && object.get("loot_table_id").isJsonPrimitive()) out.accept(ResourceLocation.parse(object.get("loot_table_id").getAsString()));
        object.asMap().values().forEach(one -> targets(one, out));
    }

    // ------------------------------------------------------------ reading

    /** NeoForge keeps it for itself. A new one comes with every {@code /reload}. */
    private static LootModifierManager manager() {
        try {
            Method method = NeoForgeEventHandler.class.getDeclaredMethod("getLootModifierManager");
            method.setAccessible(true);
            return (LootModifierManager) method.invoke(null);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("NeoForge has changed", e);
        }
    }

    private static Map<ResourceLocation, JsonObject> files(MinecraftServer server) {
        Map<ResourceLocation, JsonObject> files = new java.util.TreeMap<>();
        for (Map.Entry<ResourceLocation, Resource> one : FILES.listMatchingResources(server.getResourceManager()).entrySet()) {
            try (Reader reader = one.getValue().openAsReader()) {
                if (JsonParser.parseReader(reader) instanceof JsonObject json) files.put(one.getKey(), json);
            } catch (Exception e) {
                // NeoForge has already said what is wrong with it.
            }
        }
        return files;
    }

    /** Mods write numbers in another way than people do, and they leave out what is usual. So the texts are compared that both have. */
    private static boolean isSame(JsonElement a, JsonElement b) {
        if (a instanceof JsonObject one && b instanceof JsonObject other) return one.keySet().stream().filter(other::has).allMatch(key -> key.equals("type") || isSame(one.get(key), other.get(key)));
        if (a instanceof JsonArray one && b instanceof JsonArray other) {
            if (one.size() != other.size()) return false;
            for (int i = 0; i < one.size(); i++) if (!isSame(one.get(i), other.get(i))) return false;
            return true;
        }
        if (a.isJsonPrimitive() && b.isJsonPrimitive() && a.getAsJsonPrimitive().isNumber() && b.getAsJsonPrimitive().isNumber()) return Math.abs(a.getAsDouble() - b.getAsDouble()) < 1e-6;
        return a.equals(b) || a.isJsonPrimitive() && b.isJsonPrimitive() && a.getAsString().replace("minecraft:", "").equals(b.getAsString().replace("minecraft:", ""));
    }

    /** NeoForge does not tell which file a modifier is from, so look for the one that says the same. */
    private static String file(Map<ResourceLocation, JsonObject> files, JsonObject modifier) {
        for (Map.Entry<ResourceLocation, JsonObject> one : files.entrySet()) {
            JsonObject json = one.getValue();
            if (json.has("type") && json.get("type").equals(modifier.get("type")) && isSame(modifier, json)) return one.getKey().toString();
        }
        return modifier.get("type").getAsString();
    }
}
