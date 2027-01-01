package com.drehverschluss.lexiscope.compat;

import com.drehverschluss.lexiscope.drops.DropSource;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.List;
import java.util.Set;
import net.minecraft.server.MinecraftServer;

/**
 * The loot of the RPG Series, tested with Spell Engine 1.10.9. It adds its pools to the tables while they are loaded, so they are already there. Only its own kinds of
 * entries and functions have to be translated. No class of the mod is touched.
 */
final class SpellEngineLoot implements DropSource {
    /** These only put spells on an item. Scrolls of a pool without spells vanish, but such a pool is a mistake. */
    private static final Set<String> KEEPS = Set.of("spell_engine:spell_bind_randomly", "mrpg_lib:bind_spell_from_pools", "mrpg_lib:specific_spell_scroll_pool");

    @Override
    public void collect(MinecraftServer server, Asked asked, Out out) {}

    /** All of its entries take part. Gear for the class of the player weighs more, so only the whole group has a number. */
    @Override
    public List<JsonObject> entries(JsonObject entry) {
        if (!entry.get("type").getAsString().equals("spell_engine:affiliation_group")) return List.of();
        JsonObject group = new JsonObject();
        JsonArray children = new JsonArray();
        for (JsonElement child : entry.getAsJsonArray("children")) {
            JsonObject one = child.getAsJsonObject().deepCopy();
            one.addProperty(UNSURE, true);
            children.add(one);
        }
        group.addProperty("type", "minecraft:group");
        group.add("children", children);
        if (entry.has("conditions")) group.add("conditions", entry.get("conditions"));
        return List.of(group);
    }

    /** Chooses an item of several tags. If it also enchants some of them, nobody can list what comes. */
    @Override
    public boolean canBeListed(String function) {
        return function.equals("mrpg_lib:item_tag_picker");
    }

    @Override
    public boolean keepsItem(String function) {
        return KEEPS.contains(function);
    }
}
