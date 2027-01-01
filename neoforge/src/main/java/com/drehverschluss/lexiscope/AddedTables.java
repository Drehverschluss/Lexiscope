package com.drehverschluss.lexiscope;

import com.drehverschluss.lexiscope.codex.CodexMob;
import com.drehverschluss.lexiscope.drops.DropSource;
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
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.FileToIdConverter;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.packs.resources.Resource;
import net.neoforged.neoforge.common.NeoForgeEventHandler;
import net.neoforged.neoforge.common.loot.AddTableLootModifier;
import net.neoforged.neoforge.common.loot.IGlobalLootModifier;
import net.neoforged.neoforge.common.loot.LootModifierManager;

/** Tables that are added with {@code neoforge:add_table}. What other loot modifiers do, only their mods know. */
final class AddedTables implements DropSource {
    private static final FileToIdConverter FILES = FileToIdConverter.json("loot_modifiers");

    private record Added(ResourceLocation table, JsonElement conditions, String file) {}

    private LootModifierManager read;
    private List<Added> added = List.of();

    @Override
    public void collect(MinecraftServer server, CodexMob mob, Out out) {
        LootModifierManager manager = manager();
        if (manager != read) {
            added = read(server, manager);
            read = manager;
        }
        added.forEach(one -> out.table(one.table, one.conditions, LootOrigin.MODIFIER, one.file));
    }

    /** Also modifiers of other mods, all of them name their table in the same condition. */
    @Override
    public void check(MinecraftServer server, Report report) {
        RegistryOps<JsonElement> ops = server.reloadableRegistries().get().createSerializationContext(JsonOps.INSTANCE);
        Map<ResourceLocation, Resource> files = FILES.listMatchingResources(server.getResourceManager());
        for (IGlobalLootModifier modifier : manager().getAllLootMods()) {
            JsonObject json = IGlobalLootModifier.DIRECT_CODEC.encodeStart(ops, modifier).result().filter(JsonElement::isJsonObject).map(JsonElement::getAsJsonObject).orElse(null);
            if (json == null) continue; // a few mods can't write their own modifiers
            String file = file(files, json);
            targets(json.get("conditions"), table -> report.add(Finding.Kind.LOST_MODIFIER, table, file));
            if (modifier instanceof AddTableLootModifier added && !server.reloadableRegistries().getKeys(Registries.LOOT_TABLE).contains(added.table().location())) report.add(Finding.Kind.MISSING_TABLE, added.table().location(), file);
        }
    }

    private static void targets(JsonElement conditions, Consumer<ResourceLocation> out) {
        if (conditions instanceof JsonArray array) array.forEach(one -> targets(one, out));
        if (!(conditions instanceof JsonObject object)) return;
        if (object.has("loot_table_id") && object.get("loot_table_id").isJsonPrimitive()) out.accept(ResourceLocation.parse(object.get("loot_table_id").getAsString()));
        object.asMap().values().forEach(one -> targets(one, out));
    }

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

    private static List<Added> read(MinecraftServer server, LootModifierManager manager) {
        RegistryOps<JsonElement> ops = server.reloadableRegistries().get().createSerializationContext(JsonOps.INSTANCE);
        List<Added> all = new ArrayList<>();
        Map<ResourceLocation, Resource> files = null;
        for (IGlobalLootModifier modifier : manager.getAllLootMods()) {
            if (!(modifier instanceof AddTableLootModifier table)) continue;
            if (files == null) files = FILES.listMatchingResources(server.getResourceManager());
            JsonObject json = IGlobalLootModifier.DIRECT_CODEC.encodeStart(ops, modifier).getOrThrow().getAsJsonObject();
            all.add(new Added(table.table().location(), json.get("conditions"), file(files, json)));
        }
        return all;
    }

    /** NeoForge does not tell which file a modifier is from, so look for the one that says the same. */
    private static String file(Map<ResourceLocation, Resource> files, JsonObject modifier) {
        for (Map.Entry<ResourceLocation, Resource> one : files.entrySet()) {
            try (Reader reader = one.getValue().openAsReader()) {
                if (JsonParser.parseReader(reader) instanceof JsonObject json && Objects.equals(modifier.get("table"), json.get("table")) && Objects.equals(modifier.get("conditions"), json.get("conditions"))) return one.getKey().toString();
            } catch (Exception e) {
                // Not this one
            }
        }
        return modifier.get("type").getAsString();
    }
}
