package com.drehverschluss.lexiscope.compat;

import com.drehverschluss.lexiscope.codex.CodexMob;
import com.drehverschluss.lexiscope.data.MobEntry.ExtraDrop;
import com.drehverschluss.lexiscope.data.Range;
import com.drehverschluss.lexiscope.drops.DropSource;
import com.drehverschluss.lexiscope.places.Here;
import java.lang.reflect.Field;
import java.util.List;
import java.util.Optional;
import javax.annotation.Nullable;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.Mob;

/** Bosses of Mass Destruction, tested with 1.3.3: every so many undead mobs of its config, the last one leaves a Soul Star. That is no chance, so it only says how many. */
final class BossesOfMassDestructionLoot implements DropSource {
    private static final String MOD = "bosses_of_mass_destruction", CLASSES = "com.cerbon.bosses_of_mass_destruction.entity.";
    private static final ResourceLocation SOUL_STAR = ResourceLocation.fromNamespaceAndPath(MOD, "soul_star");

    private final List<?> counted;
    private final int kills;

    BossesOfMassDestructionLoot() {
        try {
            Object counter = Class.forName(CLASSES + "BMDEntities").getField("killCounter").get(null);
            counted = (List<?>) field(counter, "countedEntities");
            kills = ((Number) field(field(counter, "config"), "numEntitiesKilledToDropSoulStar")).intValue();
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    private static Object field(Object of, String name) throws ReflectiveOperationException {
        Field field = of.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field.get(of);
    }

    @Override
    public void collect(MinecraftServer server, Asked asked, Out out) {}

    @Override
    public void mob(MinecraftServer server, CodexMob mob, Mob body, @Nullable Here here, Out out) {
        if (kills > 0 && mob.special().isEmpty() && counted.contains(mob.type())) out.item(new ExtraDrop(SOUL_STAR, 0, Range.of(1), Optional.of("lexiscope.drop.every_kills|" + kills), Optional.empty()), MOD);
    }
}
