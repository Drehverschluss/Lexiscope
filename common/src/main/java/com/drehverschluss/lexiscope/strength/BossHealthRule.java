package com.drehverschluss.lexiscope.strength;

import com.drehverschluss.lexiscope.Constants;
import com.drehverschluss.lexiscope.data.RuleFiles;
import com.drehverschluss.lexiscope.data.RuleFiles.BossHealth;
import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;

/** More health for bosses in groups, as a file in {@code drop_rules} says it. Without such a file it does nothing. Comes last, it counts from the health with all other bonuses. */
public final class BossHealthRule implements StrengthSource {
    private static final ResourceLocation ID = ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, "boss_health");

    @Override
    public String name() {
        return "boss_health";
    }

    @Override
    public String state() {
        return RuleFiles.bossHealth().map(BossHealth::toString).orElse("");
    }

    @Override
    public List<Bonus> bonuses(Mob mob, Situation now) {
        Optional<BossHealth> rule = RuleFiles.bossHealth();
        int players = now.spot().level().getServer().getPlayerCount();
        if (rule.isEmpty() || !now.entry().isBoss() || players < 2) return List.of();
        return List.of(new Bonus("boss_health", Component.translatable("lexiscope.part.players", players), Component.translatable("lexiscope.part.players", players), false, boss -> put(boss, rule.get(), players)));
    }

    @Override
    public Optional<Crowd> crowd(Mob mob, Situation now) {
        int players = Math.max(1, now.spot().level().getServer().getPlayerCount());
        return RuleFiles.bossHealth().filter(rule -> now.entry().isBoss()).map(rule -> new Crowd(players, rule.mostPlayers(), boss -> put(boss, rule, players + 1)));
    }

    private static void put(Mob boss, BossHealth rule, int players) {
        AttributeInstance health = boss.getAttribute(Attributes.MAX_HEALTH);
        if (health != null) health.addOrUpdateTransientModifier(new AttributeModifier(ID, rule.perPlayer() * (Math.min(players, rule.mostPlayers()) - 1), AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
    }

    /** If the file does not say how to recognize it, real bosses are compared with the calculation for the players of this moment. */
    @Override
    public Optional<Predicate<ResourceLocation>> modifiers() {
        Optional<BossHealth> rule = RuleFiles.bossHealth();
        return rule.isPresent() && rule.get().modifier().isEmpty() ? Optional.empty() : Optional.of(id -> rule.flatMap(BossHealth::modifier).filter(id::equals).isPresent());
    }
}
