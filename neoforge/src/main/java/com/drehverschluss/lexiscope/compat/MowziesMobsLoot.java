package com.drehverschluss.lexiscope.compat;

import com.drehverschluss.lexiscope.drops.DropSource;
import com.drehverschluss.lexiscope.drops.Why;
import com.google.gson.JsonObject;
import java.util.List;
import net.minecraft.server.MinecraftServer;

/** A condition of Mowzie's Mobs, tested with 1.8.2: Frostmaw only drops its crystal if nobody has taken it before. The ones about night and moon change all the time. */
final class MowziesMobsLoot implements DropSource {
    @Override
    public void collect(MinecraftServer server, Asked asked, Out out) {}

    @Override
    public Decides decides(JsonObject condition) {
        return condition.get("condition").getAsString().equals("mowziesmobs:has_crystal") ? new Decides(false, false, new Why(Why.Kind.CONDITIONS, List.of())) : null;
    }
}
