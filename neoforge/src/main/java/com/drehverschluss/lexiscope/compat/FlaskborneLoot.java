package com.drehverschluss.lexiscope.compat;

import com.drehverschluss.lexiscope.data.DropFiles.Look;
import com.drehverschluss.lexiscope.codex.CodexMob;
import com.drehverschluss.lexiscope.drops.DropSource;
import com.drehverschluss.lexiscope.places.Here;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import javax.annotation.Nullable;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.Level;

/**
 * Flaskborne, tested with 0.3.1. Its two loot functions only choose between a few flasks or templates, so the mod itself can list all of them. It also has rules for mobs
 * and for chests. The chest rules only matter for death chests and treasure pools. The mod is in no Maven repository, so the few methods are looked up by name, all of
 * them right here.
 */
final class FlaskborneLoot implements DropSource {
    private static final String MOD = "flaskborne", LOOT = "com.drehverschluss.flaskborne.loot.", FLASK = MOD + ":random_flask", TEMPLATE = MOD + ":random_affix_template";
    private static final Look FLASKS = look("flask", 70), SHARDS = look("flask_shard", 72), TEMPLATES = look("affix_template", 60);

    private final Method ruleOfMob, ruleOfTable, isChest, isNone, isNoneForMobs, rolls, rollsOfMob, flasks, shards, templates, flaskChance, tiers, shardChance, shardMin, shardMax, templateChance, templateMin, templateMax, slot;

    FlaskborneLoot() {
        try {
            Class<?> mobRule = Class.forName(LOOT + "MobDropRule"), chestRule = Class.forName(LOOT + "ChestLootRule"), all = Class.forName(LOOT + "LootRolls"), flask = Class.forName(LOOT + "LootRolls$FlaskRoll"),
                    shard = Class.forName(LOOT + "LootRolls$ShardRoll"), template = Class.forName(LOOT + "LootRolls$TemplateRoll");
            ruleOfMob = Class.forName(LOOT + "MobDropRules").getMethod("select", LivingEntity.class);
            ruleOfTable = Class.forName(LOOT + "ChestLootRules").getMethod("select", ResourceLocation.class, boolean.class, ResourceLocation.class);
            isChest = Class.forName(LOOT + "ChestLoot").getMethod("isChest", net.minecraft.server.level.ServerLevel.class, ResourceLocation.class);
            isNone = chestRule.getMethod("none");
            isNoneForMobs = mobRule.getMethod("none");
            rolls = chestRule.getMethod("rolls");
            rollsOfMob = mobRule.getMethod("rolls");
            flasks = all.getMethod("flasks");
            shards = all.getMethod("shards");
            templates = all.getMethod("templates");
            flaskChance = flask.getMethod("chance");
            tiers = flask.getMethod("tiers");
            shardChance = shard.getMethod("chance");
            shardMin = shard.getMethod("min");
            shardMax = shard.getMethod("max");
            templateChance = template.getMethod("chance");
            templateMin = template.getMethod("min");
            templateMax = template.getMethod("max");
            slot = template.getMethod("slot");
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    private static Look look(String name, int order) {
        return new Look("lexiscope.row." + name, Optional.empty(), order, Optional.empty(), List.of(), false);
    }

    @SuppressWarnings("unchecked")
    private static <T> T call(Method method, @Nullable Object on, Object... with) {
        try {
            return (T) method.invoke(on, with);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e.getCause() == null ? e : e.getCause());
        }
    }

    @Override
    public void collect(MinecraftServer server, Asked asked, Out out) {
        out.asksPlayer();
        Object rule = call(ruleOfTable, null, asked.table(), call(isChest, null, server.overworld(), asked.table()), (asked.here() == null ? Level.OVERWORLD : asked.here().level().dimension()).location());
        if (rule != null && !this.<Boolean>call(isNone, rule)) add(call(rolls, rule), "flaskborne chest_loot", out);
    }

    /** The rule of the mod finds elites and the like by the marks on the mob. */
    @Override
    public void mob(MinecraftServer server, CodexMob mob, Mob body, @Nullable Here here, Out out) {
        Object rule = call(ruleOfMob, null, body);
        if (rule != null && !this.<Boolean>call(isNoneForMobs, rule)) add(call(rollsOfMob, rule), "flaskborne mob_drops", out);
    }

    private void add(Object all, String from, Out out) {
        this.<Optional<?>>call(flasks, all).ifPresent(roll -> {
            JsonArray entries = new JsonArray();
            this.<Map<Integer, Integer>>call(tiers, roll).forEach((tier, weight) -> {
                JsonObject function = function(FLASK), entry = item(MOD + ":flask", function);
                function.addProperty("tier", tier);
                entry.addProperty("weight", weight);
                entries.add(entry);
            });
            out.tableRow(FLASKS, table(entries), this.<Float>call(flaskChance, roll), from);
        });
        this.<Optional<?>>call(templates, all).ifPresent(roll -> {
            JsonObject function = function(TEMPLATE);
            function.addProperty("slot", this.<String>call(slot, roll));
            out.tableRow(TEMPLATES, table(one(item(MOD + ":affix_template", count(call(templateMin, roll), call(templateMax, roll)), function))), this.<Float>call(templateChance, roll), from);
        });
        this.<Optional<?>>call(shards, all).ifPresent(roll -> out.tableRow(SHARDS, table(one(item(MOD + ":flask_shard", count(call(shardMin, roll), call(shardMax, roll))))), this.<Float>call(shardChance, roll), from));
    }

    private static JsonArray one(JsonObject entry) {
        JsonArray entries = new JsonArray();
        entries.add(entry);
        return entries;
    }

    private static JsonObject table(JsonArray entries) {
        JsonObject table = new JsonObject(), pool = new JsonObject();
        pool.addProperty("rolls", 1);
        pool.add("entries", entries);
        table.add("pools", one(pool));
        return table;
    }

    private static JsonObject item(String item, JsonObject... functions) {
        if (!BuiltInRegistries.ITEM.containsKey(ResourceLocation.parse(item))) throw new IllegalStateException("there is no item " + item);
        JsonObject entry = new JsonObject();
        JsonArray all = new JsonArray();
        for (JsonObject function : functions) all.add(function);
        entry.addProperty("type", "minecraft:item");
        entry.addProperty("name", item);
        entry.add("functions", all);
        return entry;
    }

    private static JsonObject function(String id) {
        JsonObject function = new JsonObject();
        function.addProperty("function", id);
        return function;
    }

    private static JsonObject count(int min, int max) {
        JsonObject function = function("minecraft:set_count"), count = new JsonObject();
        count.addProperty("type", "minecraft:uniform");
        count.addProperty("min", min);
        count.addProperty("max", max);
        function.add("count", count);
        return function;
    }

    @Override
    public boolean canBeListed(String function) {
        return Set.of(FLASK, TEMPLATE).contains(function);
    }

    @Override
    public boolean knowsModifier(String type) {
        return type.equals(MOD + ":chest_loot");
    }
}
