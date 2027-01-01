package com.drehverschluss.lexiscope.compat;

import com.drehverschluss.lexiscope.LootModifiers;
import com.drehverschluss.lexiscope.codex.CodexMob;
import com.drehverschluss.lexiscope.drops.DropSource;
import com.drehverschluss.lexiscope.drops.LootOrigin;
import com.drehverschluss.lexiscope.drops.Why;
import com.drehverschluss.lexiscope.places.Here;
import com.google.gson.JsonObject;
import dev.muon.dynamic_difficulty.api.LevelingAPI;
import dev.muon.dynamic_difficulty.config.Configs;
import dev.muon.dynamic_difficulty.loot.condition.EntityLevelCondition;
import dev.muon.dynamic_difficulty.loot.modifier.InjectLootTableModifier;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.Mob;

/** What mobs drop because of their level, tested with 1.3.8. The table and the levels are in the files of the mod or of the pack. */
final class DynamicDifficultyLoot implements DropSource {
    private static final String INJECT = "dynamic_difficulty:inject_loot_table", LEVEL = "dynamic_difficulty:entity_level";

    DynamicDifficultyLoot() {
        // The settings are only there later.
        List.of(InjectLootTableModifier.class, EntityLevelCondition.class, Configs.class, LevelingAPI.class);
    }

    @Override
    public void collect(MinecraftServer server, Asked asked, Out out) {
        // Only for what has died, and the mod has a switch for it.
        if (asked.isChest() || !Configs.SYNC.enableLevelBasedDrops.get()) return;
        for (LootModifiers.Modifier one : LootModifiers.all(server)) if (one.type().equals(INJECT)) {
            out.table(ResourceLocation.parse(one.json().get("loot_table").getAsString()), one.conditions(), LootOrigin.MODIFIER, one.file());
        }
    }

    /**
     * For every mob with a level the mod rolls one more table ({@code LevelingEvents.dropAdditionalLoot}). Usually there is none with this name, but all loot modifiers also
     * count for that, so they come a second time.
     */
    @Override
    public void mob(MinecraftServer server, CodexMob mob, Mob body, @Nullable Here here, Out out) {
        if (LevelingAPI.canHaveLevel(body)) out.rolledAlone(ResourceLocation.fromNamespaceAndPath("dynamic_difficulty", "gameplay/leveled_mobs"), "dynamic_difficulty");
    }

    @Override
    public boolean knowsModifier(String type) {
        return type.equals(INJECT);
    }

    @Override
    public Decides decides(JsonObject condition) {
        if (!condition.get("condition").getAsString().equals(LEVEL)) return null;
        String from = condition.has("exact") ? "exact" : "min";
        return new Decides(true, false, condition.has(from) ? new Why(Why.Kind.LEVEL, List.of(condition.get(from).getAsString())) : new Why(Why.Kind.CONDITIONS, List.of()));
    }
}
