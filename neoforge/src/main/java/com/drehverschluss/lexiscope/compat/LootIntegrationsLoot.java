package com.drehverschluss.lexiscope.compat;

import com.drehverschluss.lexiscope.Constants;
import com.drehverschluss.lexiscope.drops.DropSource;
import com.drehverschluss.lexiscope.drops.Finding;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.Reader;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.FileToIdConverter;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;

/**
 * Loot Integrations, tested with 4.9. Its files name a table and how many items of it are added to which other tables. It first rolls that table and then draws some of
 * the items, so there is no chance for a single one. Only files are read, no class of the mod is touched.
 */
final class LootIntegrationsLoot implements DropSource {
    private static final FileToIdConverter FILES = FileToIdConverter.json("loot");
    /** The mod ignores files in other namespaces. */
    private static final String MOD = "lootintegrations";
    private static final TagKey<Item> IGNORED = TagKey.create(Registries.ITEM, ResourceLocation.fromNamespaceAndPath(MOD, "ignored"));
    /** As in the mod, for files without a number. */
    private static final int MOST = 27;

    /** @param count for every table that gets some */
    private record Pool(ResourceLocation file, ResourceLocation table, int most, Map<ResourceLocation, Integer> count) {}

    private ResourceManager read;
    private List<Pool> pools = List.of();
    private Map<ResourceLocation, List<Pool>> byTable = Map.of();

    private void read(MinecraftServer server) {
        ResourceManager files = server.getResourceManager();
        if (files == read) return;
        List<Pool> all = new ArrayList<>();
        for (Map.Entry<ResourceLocation, Resource> one : FILES.listMatchingResources(files).entrySet()) {
            if (!one.getKey().getNamespace().equals(MOD)) continue;
            try (Reader reader = one.getValue().openAsReader()) {
                JsonObject json = JsonParser.parseReader(reader).getAsJsonObject();
                Map<ResourceLocation, Integer> count = new HashMap<>();
                for (Map.Entry<String, JsonElement> table : json.getAsJsonObject("integrated_loot_tables").entrySet()) {
                    ResourceLocation id = ResourceLocation.tryParse(table.getKey());
                    if (id != null) count.put(id, table.getValue().getAsInt());
                }
                all.add(new Pool(one.getKey(), ResourceLocation.parse(json.get("loot_table").getAsString()), json.has("max_result_itemcount") ? json.get("max_result_itemcount").getAsInt() : MOST, count));
            } catch (Exception e) {
                // The mod can't use it either.
                Constants.LOG.warn("Lexiscope: ignoring the file {} of Loot Integrations: {}", one.getKey(), e.toString());
            }
        }
        Map<ResourceLocation, List<Pool>> tables = new HashMap<>();
        all.forEach(pool -> pool.count.keySet().forEach(table -> tables.computeIfAbsent(table, key -> new ArrayList<>()).add(pool)));
        pools = List.copyOf(all);
        byTable = tables;
        read = files;
    }

    @Override
    public void collect(MinecraftServer server, Asked asked, Out out) {
        read(server);
        for (Pool pool : byTable.getOrDefault(asked.table(), List.of())) out.pool(pool.table, pool.count.get(asked.table()), pool.most, item -> item.is(IGNORED), pool.file.toString());
    }

    /** Files for mods that are not there name many tables that don't exist. Only tables of installed mods are worth a word. */
    @Override
    public void check(MinecraftServer server, Report report) {
        read(server);
        for (Pool pool : pools) {
            if (!server.reloadableRegistries().getKeys(Registries.LOOT_TABLE).contains(pool.table)) report.add(Finding.Kind.MISSING_TABLE, pool.table, pool.file.toString());
            pool.count.keySet().stream().filter(table -> Connections.isInstalled(table.getNamespace())).forEach(table -> report.add(Finding.Kind.LOST_MODIFIER, table, pool.file.toString()));
        }
    }
}
