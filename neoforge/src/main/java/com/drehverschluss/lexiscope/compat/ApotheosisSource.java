package com.drehverschluss.lexiscope.compat;

import com.drehverschluss.lexiscope.data.Range;
import com.drehverschluss.lexiscope.strength.StrengthSource;
import dev.shadowsoffire.apotheosis.mobs.registries.EliteRegistry;
import dev.shadowsoffire.apotheosis.mobs.registries.InvaderRegistry;
import dev.shadowsoffire.apotheosis.mobs.types.Elite;
import dev.shadowsoffire.apotheosis.mobs.types.Invader;
import dev.shadowsoffire.apotheosis.mobs.util.BossStats;
import dev.shadowsoffire.apotheosis.tiers.Constraints;
import dev.shadowsoffire.apotheosis.tiers.WorldTier;
import dev.shadowsoffire.apotheosis.tiers.augments.AttributeAugment;
import dev.shadowsoffire.apotheosis.tiers.augments.DamageReductionAugment;
import dev.shadowsoffire.apotheosis.tiers.augments.TierAugment;
import dev.shadowsoffire.apotheosis.tiers.augments.TierAugmentRegistry;
import dev.shadowsoffire.apothic_attributes.ALConfig;
import dev.shadowsoffire.apothic_attributes.api.ALObjects;
import dev.shadowsoffire.placebo.json.RandomAttributeModifier;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.function.Predicate;
import java.util.stream.Stream;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.TooltipFlag;
import net.neoforged.neoforge.common.util.AttributeTooltipContext;

/**
 * The World Tier of Apotheosis, tested with 8.9.1. Every mob gets the bonuses of the nearest player when it appears ({@code AdventureEvents.applyMissedTierAugments}), so
 * here it is the player who asks.
 */
final class ApotheosisSource implements StrengthSource {
    private static final String MOD = "apotheosis";
    /** What is shown, in this order. */
    private static final Map<String, Holder<Attribute>> STATS = new LinkedHashMap<>();

    static {
        STATS.put("health", Attributes.MAX_HEALTH);
        STATS.put("armor", Attributes.ARMOR);
        STATS.put("toughness", Attributes.ARMOR_TOUGHNESS);
        STATS.put("attack", Attributes.ATTACK_DAMAGE);
    }

    ApotheosisSource() {
        List.of(WorldTier.values(), TierAugment.Target.MONSTERS, TierAugmentRegistry.INSTANCE, AttributeAugment.class, DamageReductionAugment.class, EliteRegistry.INSTANCE, InvaderRegistry.INSTANCE, BossStats.class,
                RandomAttributeModifier.class);
    }

    @Override
    public String name() {
        return "Apotheosis";
    }

    @Override
    public String state() {
        return Connections.version(MOD);
    }

    /** 1 is the first one, 0 would be none. */
    @Override
    public OptionalInt worldTier(ServerPlayer player) {
        return OptionalInt.of(WorldTier.getTier(player).ordinal() + 1);
    }

    @Override
    public Optional<Component> worldTierName(int tier) {
        return tier < 1 || tier > WorldTier.values().length ? Optional.empty() : Optional.of(WorldTier.values()[tier - 1].toComponent());
    }

    private static List<TierAugment> augments(Situation now) {
        return now.player() == null ? List.of() : TierAugmentRegistry.getAugments(WorldTier.getTier(now.player()), TierAugment.Target.MONSTERS);
    }

    @Override
    public List<Bonus> bonuses(Mob mob, Situation now) {
        List<TierAugment> augments = augments(now);
        if (augments.isEmpty()) return List.of();
        Component name = Component.translatable("lexiscope.part.world_tier", WorldTier.getTier(now.player()).toComponent());
        return List.of(new Bonus("world_tier", name, name, false, one -> augments.forEach(augment -> augment.apply(now.spot().level(), one))));
    }

    /** What the World Tier gives besides the values that are shown, in the words of Apotheosis: "+15 Armor Pierce", "-10% Magic Damage Taken". */
    @Override
    public List<Note> notes(Mob mob, Situation now) {
        List<Note> notes = new ArrayList<>();
        for (TierAugment augment : augments(now)) {
            if (augment instanceof AttributeAugment one && (STATS.containsValue(one.modifier().attribute()) || !mob.getAttributes().hasAttribute(one.modifier().attribute()))) continue;
            notes.add(new Note(augment instanceof DamageReductionAugment ? "armor" : "attack", augment.getDescription(AttributeTooltipContext.of(now.player(), Item.TooltipContext.EMPTY, TooltipFlag.NORMAL))));
        }
        // Armor below 0 makes a hit stronger with Apothic Attributes.
        double pierce = mob.getAttributes().hasAttribute(ALObjects.Attributes.ARMOR_PIERCE) ? mob.getAttributeValue(ALObjects.Attributes.ARMOR_PIERCE) : 0;
        if (pierce > 0 && ALConfig.negativeArmorFactor > 0) notes.add(new Note("attack", Component.translatable("lexiscope.part.pierce", Math.round(pierce * ALConfig.negativeArmorFactor * 1000) / 10.0)));
        return notes;
    }

    @Override
    public Optional<Predicate<ResourceLocation>> modifiers() {
        return Optional.of(id -> TierAugmentRegistry.INSTANCE.getValues().stream().anyMatch(augment -> augment instanceof AttributeAugment one && one.target() == TierAugment.Target.MONSTERS && one.id().equals(id)));
    }

    // ------------------------------------------------------------ elites and invaders

    /** What all elites or invaders have that can appear for this player in this dimension. */
    @Override
    public List<Extra> extras(String marker, ServerPlayer player) {
        WorldTier tier = WorldTier.getTier(player);
        List<BossStats> all = switch (marker) {
            case Elite.MINIBOSS_KEY -> EliteRegistry.INSTANCE.getValues().stream().filter(elite -> elite.weights().getWeight(tier, 0) > 0 && fits(elite.constraints(), tier, player)).map(Elite::stats).toList();
            case Invader.BOSS_KEY -> InvaderRegistry.INSTANCE.getValues().stream().filter(invader -> invader.weights().getWeight(tier, 0) > 0 && fits(invader.constraints(), tier, player)).flatMap(invader -> stats(invader, tier)).toList();
            default -> List.of();
        };
        List<Extra> extras = new ArrayList<>();
        if (all.isEmpty()) return extras;
        STATS.forEach((stat, attribute) -> {
            for (AttributeModifier.Operation operation : AttributeModifier.Operation.values()) {
                double least = Double.MAX_VALUE, most = 0;
                for (BossStats one : all) {
                    double low = 0, high = 0;
                    for (RandomAttributeModifier modifier : one.modifiers()) {
                        if (!modifier.attribute().equals(attribute) || modifier.operation() != operation) continue;
                        low += modifier.value().min();
                        high += modifier.value().max();
                    }
                    least = Math.min(least, low);
                    most = Math.max(most, high);
                }
                // Only what every single one of them has is sure.
                if (least > 0) extras.add(new Extra(stat, operation != AttributeModifier.Operation.ADD_VALUE, new Range(least, most)));
            }
        });
        return extras;
    }

    /** The rarities this World Tier can give, or all if it can give none of them. */
    private static Stream<BossStats> stats(Invader invader, WorldTier tier) {
        List<BossStats> possible = invader.stats().entrySet().stream().filter(one -> one.getKey().weights().getWeight(tier, 0) > 0).map(Map.Entry::getValue).toList();
        return possible.isEmpty() ? invader.stats().values().stream() : possible.stream();
    }

    private static boolean fits(Constraints constraints, WorldTier tier, ServerPlayer player) {
        return (constraints.tiers().isEmpty() || constraints.tiers().contains(tier)) && (constraints.dimensions().isEmpty() || constraints.dimensions().contains(player.level().dimension()));
    }
}
