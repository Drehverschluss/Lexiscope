package com.drehverschluss.lexiscope.test;

import com.drehverschluss.lexiscope.strength.StrengthSource;
import dev.shadowsoffire.apotheosis.mobs.registries.EliteRegistry;
import dev.shadowsoffire.apotheosis.mobs.registries.InvaderRegistry;
import dev.shadowsoffire.apotheosis.mobs.types.Elite;
import dev.shadowsoffire.apotheosis.mobs.types.Invader;
import dev.shadowsoffire.apotheosis.tiers.Constraints;
import dev.shadowsoffire.apotheosis.tiers.GenContext;
import dev.shadowsoffire.apotheosis.tiers.WorldTier;
import java.util.List;
import java.util.Map;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;

/** Only touched with Apotheosis. */
final class CompatWorld {
    private CompatWorld() {}

    /** A hundred real ones of both, each has at least what is promised for all of them. */
    static void check(ServerPlayer player, List<StrengthSource.Extra> invaders, List<StrengthSource.Extra> elites) {
        GenContext context = GenContext.forPlayer(player);
        int seen = 0;
        for (int i = 0; i < 100; i++) {
            Invader invader = InvaderRegistry.INSTANCE.getRandomItem(context, Constraints.eval(context));
            if (invader != null) {
                Mob mob = invader.createBoss(player.serverLevel(), player.blockPosition(), context);
                seen++;
                check("invader " + InvaderRegistry.INSTANCE.getKey(invader), mob, invaders);
                mob.discard();
            }
            Elite elite = EliteRegistry.INSTANCE.getRandomItem(context, Constraints.eval(context));
            if (elite != null && elite.entities().size() > 0) {
                Mob mob = (Mob) elite.entities().get(0).value().create(player.serverLevel());
                elite.transformMiniboss(player.serverLevel(), mob, context);
                check("elite " + EliteRegistry.INSTANCE.getKey(elite), mob, elites);
                mob.discard();
            }
        }
        Check.that(seen == 100, "invaders in this World Tier: " + seen);
    }

    private static void check(String who, Mob mob, List<StrengthSource.Extra> promised) {
        Map<String, Holder<Attribute>> stats = Map.of("health", Attributes.MAX_HEALTH, "armor", Attributes.ARMOR, "toughness", Attributes.ARMOR_TOUGHNESS, "attack", Attributes.ATTACK_DAMAGE);
        for (StrengthSource.Extra extra : promised) {
            if (!mob.getAttributes().hasAttribute(stats.get(extra.stat()))) continue;
            double has = mob.getAttribute(stats.get(extra.stat())).getModifiers().stream().filter(modifier -> (modifier.operation() != AttributeModifier.Operation.ADD_VALUE) == extra.isShare())
                    .filter(modifier -> modifier.id().getPath().startsWith("apothic_invader_") || modifier.id().getPath().startsWith("apothic_elite_")).mapToDouble(AttributeModifier::amount).sum();
            Check.that(has >= extra.amount().min() - 0.001 && has <= extra.amount().max() + 0.001, who + ": " + has + " " + extra + " " + mob.getAttribute(stats.get(extra.stat())).getModifiers());
        }
    }

    static void tier(ServerPlayer player, int tier) {
        WorldTier.setTier(player, WorldTier.values()[tier]);
    }
}
