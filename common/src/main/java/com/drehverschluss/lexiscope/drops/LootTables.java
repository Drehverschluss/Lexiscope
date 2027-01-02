package com.drehverschluss.lexiscope.drops;

import com.drehverschluss.lexiscope.Constants;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.serialization.Codec;
import com.mojang.serialization.JsonOps;
import java.util.ArrayDeque;
import java.util.Collection;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import javax.annotation.Nullable;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.storage.loot.LootTable;

/**
 * The loaded loot tables of the server as JSON, and which item is in which of them. The codec of the game writes the JSON, so pools other mods have added while loading
 * and kinds of entries of other mods are in there as well.
 */
final class LootTables {
    private final MinecraftServer server;
    private final Registry<LootTable> registry;
    private final RegistryOps<JsonElement> ops;
    private final Map<ResourceLocation, Optional<JsonObject>> json = new HashMap<>();

    private final Deque<ResourceLocation> unread;
    private final Map<Item, Set<ResourceLocation>> places = new HashMap<>();
    private final Map<ResourceLocation, Set<ResourceLocation>> users = new HashMap<>();
    /** A block drops itself. That is no second place to get it from. */
    private final Map<ResourceLocation, Set<Item>> blocks = new HashMap<>();
    /** Blocks that are no item, like a flower in a pot, give back what somebody has put into them. */
    private final Set<ResourceLocation> filled = new HashSet<>();

    LootTables(MinecraftServer server) {
        this.server = server;
        registry = server.reloadableRegistries().get().registryOrThrow(Registries.LOOT_TABLE);
        ops = server.reloadableRegistries().get().createSerializationContext(JsonOps.INSTANCE);
        unread = new ArrayDeque<>(registry.keySet());
        for (Block block : BuiltInRegistries.BLOCK) {
            ResourceLocation table = block.getLootTable().location();
            if (block.asItem() == Items.AIR) filled.add(table);
            else blocks.computeIfAbsent(table, key -> new HashSet<>()).add(block.asItem());
        }
        filled.removeAll(blocks.keySet());
    }

    RegistryOps<JsonElement> ops() {
        return ops;
    }

    boolean exists(ResourceLocation id) {
        return registry.containsKey(id);
    }

    /** False also for a table that is only there so that it has a name, without anything in it. */
    boolean hasPools(ResourceLocation id) {
        return exists(id) && json(id) != null && json(id).has("pools") && !json(id).getAsJsonArray("pools").isEmpty();
    }

    Collection<ResourceLocation> ids() {
        return registry.keySet();
    }

    /** Null if there is no such table. */
    @Nullable
    JsonObject json(ResourceLocation id) {
        return json.computeIfAbsent(id, this::encode).orElse(null);
    }

    private Optional<JsonObject> encode(ResourceLocation id) {
        LootTable table = registry.get(id);
        if (table == null) return Optional.empty();
        try {
            return Optional.of(LootTable.DIRECT_CODEC.encodeStart(ops, table).getOrThrow().getAsJsonObject());
        } catch (RuntimeException | LinkageError e) {
            Constants.LOG.warn("Lexiscope: can't read the loot table {}: {}", id, e.toString());
            return Optional.of(new JsonObject());
        }
    }

    /** A loot function or condition with a file of its own. */
    <T> Optional<JsonElement> encoded(ResourceKey<Registry<T>> kind, String name, Codec<T> codec) {
        ResourceLocation id = ResourceLocation.tryParse(name);
        return Optional.ofNullable(id).flatMap(one -> server.reloadableRegistries().get().registry(kind)).map(all -> all.get(id)).flatMap(one -> codec.encodeStart(ops, one).result());
    }

    static Optional<Item> item(String name) {
        return Optional.ofNullable(ResourceLocation.tryParse(name)).flatMap(BuiltInRegistries.ITEM::getOptional);
    }

    static List<Item> tag(String name) {
        ResourceLocation id = ResourceLocation.tryParse(name);
        return id == null ? List.of() : BuiltInRegistries.ITEM.getTag(TagKey.create(Registries.ITEM, id)).map(all -> all.stream().map(Holder::value).toList()).orElse(List.of());
    }

    /** The tables this one names, also those that are missing. */
    Set<ResourceLocation> links(ResourceLocation id) {
        Set<ResourceLocation> all = new LinkedHashSet<>();
        links(json(id), all);
        return all;
    }

    private static void links(@Nullable JsonElement element, Set<ResourceLocation> out) {
        if (element instanceof JsonArray array) array.forEach(one -> links(one, out));
        if (!(element instanceof JsonObject object)) return;
        link(object).ifPresent(out::add);
        object.asMap().values().forEach(one -> links(one, out));
    }

    private static Optional<ResourceLocation> link(JsonObject entry) {
        String value = LootMath.type(entry, "type").equals("loot_table") ? LootMath.text(entry, "value") : "";
        return value.isEmpty() ? Optional.empty() : Optional.ofNullable(ResourceLocation.tryParse(value));
    }

    // ------------------------------------------------------------ which item is where

    /** Reads one more table. @return false if all are read */
    boolean readNext() {
        ResourceLocation id = unread.poll();
        if (id == null) return false;
        Optional<JsonObject> known = json.get(id);
        // Not kept: in a large modpack there are thousands, and only a few belong to bosses.
        (known == null ? encode(id) : known).ifPresent(table -> find(id, table));
        return true;
    }

    private void find(ResourceLocation id, JsonElement element) {
        if (element instanceof JsonArray array) array.forEach(one -> find(id, one));
        if (!(element instanceof JsonObject object)) return;
        switch (LootMath.type(object, "type")) {
            case "item" -> item(LootMath.text(object, "name")).ifPresent(item -> found(id, item));
            case "tag" -> tag(LootMath.text(object, "name")).forEach(item -> found(id, item));
            case "loot_table" -> link(object).ifPresent(other -> users.computeIfAbsent(other, key -> new HashSet<>()).add(id));
            default -> {}
        }
        if (LootMath.type(object, "function").equals("set_item")) item(LootMath.text(object, "item")).ifPresent(item -> found(id, item));
        object.asMap().values().forEach(one -> find(id, one));
    }

    private void found(ResourceLocation id, Item item) {
        if (!filled.contains(id) && !blocks.getOrDefault(id, Set.of()).contains(item)) places.computeIfAbsent(item, key -> new HashSet<>()).add(id);
    }

    /** All tables in which the item stands. Complete once {@link #readNext} has nothing left. */
    Set<ResourceLocation> with(Item item) {
        return places.getOrDefault(item, Set.of());
    }

    /** All tables that roll this one. */
    Set<ResourceLocation> users(ResourceLocation id) {
        return users.getOrDefault(id, Set.of());
    }
}
