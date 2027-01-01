package com.drehverschluss.lexiscope.strength;

import com.drehverschluss.lexiscope.Constants;
import com.drehverschluss.lexiscope.codex.Codex;
import com.drehverschluss.lexiscope.codex.CodexMob;
import com.drehverschluss.lexiscope.data.AttackKind;
import com.drehverschluss.lexiscope.data.Range;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.ToDoubleFunction;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.OcelotAttackGoal;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.MemoryStatus;
import net.minecraft.world.entity.monster.RangedAttackMob;
import net.minecraft.world.entity.monster.Slime;

/**
 * Creates a mob in memory, reads its values and throws it away. It never enters the world. What the game only rolls when a mob appears (size, health of horses,
 * weapons) is not in such a mob, those values come from the files as ranges.
 */
public final class StrengthCalculator {
    private static final ResourceLocation ATTACK = BuiltInRegistries.ATTRIBUTE.getKey(Attributes.ATTACK_DAMAGE.value());

    private StrengthCalculator() {}

    /**
     * @param player who is asking, null for values that are the same for everybody
     * @return empty if the mob can't be created or read, that is in the log
     */
    public static Optional<Strength> calculate(CodexMob mob, ServerLevel level, BlockPos place, @Nullable ServerPlayer player) {
        Map<ResourceLocation, Range> base = mob.files().map(files -> files.entry().baseAttributes()).orElse(Map.of());
        Optional<Range> levels = Optional.empty();
        for (StrengthSource source : StrengthSources.all()) {
            Optional<Range> own = StrengthSources.ask(source, one -> one.levels(mob.type(), level, place));
            if (levels.isEmpty()) levels = own;
        }
        // Once with the smallest numbers, and only if something varies once more with the largest.
        Optional<Strength> low = read(mob, base, levels, false, level, place, player);
        if (low.isEmpty() || base.values().stream().allMatch(Range::isFixed) && levels.map(Range::isFixed).orElse(true)) return low;
        Optional<Range> known = levels;
        return read(mob, base, levels, true, level, place, player).map(high -> new Strength(low.get().health().with(high.health()), low.get().armor().with(high.armor()),
                low.get().toughness().with(high.toughness()), high.attackKinds(), low.get().attack().flatMap(one -> high.attack().map(one::with)), known, high.perPlayer(), high.sources(), false));
    }

    private static Optional<Strength> read(CodexMob entry, Map<ResourceLocation, Range> base, Optional<Range> levels, boolean high, ServerLevel level, BlockPos place, @Nullable ServerPlayer player) {
        Mob mob = Codex.create(entry.type(), level);
        if (mob == null) return Optional.empty();
        try {
            mob.moveTo(place, 0, 0);
            List<AttackKind> kinds = entry.files().flatMap(files -> files.entry().attack()).orElseGet(() -> attackKinds(mob, base.containsKey(ATTACK)));
            base.forEach((id, range) -> set(mob, id, high ? range.max() : range.min()));
            int mobLevel = levels.map(range -> (int) Math.round(high ? range.max() : range.min())).orElse(0);
            List<String> sources = new ArrayList<>();
            Optional<StrengthSource.PerPlayer> perPlayer = Optional.empty();
            for (StrengthSource source : StrengthSources.all()) {
                Optional<String> name = StrengthSources.ask(source, one -> {
                    one.apply(mob, mobLevel, level, place, player);
                    return Optional.of(one.name());
                });
                name.ifPresent(sources::add);
                if (name.isPresent() && perPlayer.isEmpty()) perPlayer = StrengthSources.ask(source, one -> one.perExtraPlayer(entry.type()));
            }
            return Optional.of(new Strength(value(mob, Mob::getMaxHealth), value(mob, one -> one.getAttributeValue(Attributes.ARMOR)),
                    value(mob, one -> one.getAttributeValue(Attributes.ARMOR_TOUGHNESS)), kinds, attack(mob, kinds, base.get(ATTACK), high), levels, perPlayer, List.copyOf(sources), false));
        } catch (RuntimeException | LinkageError e) {
            Constants.LOG.warn("Lexiscope: no values for {}, its mod throws an error: {}", entry.id(), e.toString());
            return Optional.empty();
        } finally {
            Codex.discard(mob);
        }
    }

    private static Range value(Mob mob, ToDoubleFunction<Mob> value) {
        return Range.of(value.applyAsDouble(mob));
    }

    private static void set(Mob mob, ResourceLocation id, double value) {
        Optional<Holder.Reference<Attribute>> attribute = BuiltInRegistries.ATTRIBUTE.getHolder(id);
        AttributeInstance instance = attribute.isEmpty() ? null : mob.getAttribute(attribute.get());
        if (instance != null) instance.setBaseValue(value);
    }

    /** Only a number that is really used. A file that names another kind of attack can still give the number, like for the beam of guardians. */
    private static Optional<Range> attack(Mob mob, List<AttackKind> kinds, @Nullable Range fromFile, boolean high) {
        if (fromFile == null && !kinds.contains(AttackKind.MELEE)) return Optional.empty();
        if (mob.getAttributes().hasAttribute(Attributes.ATTACK_DAMAGE)) return Optional.of(Range.of(mob.getAttributeValue(Attributes.ATTACK_DAMAGE)));
        // Damage that is fixed in the code of the mob, like the bite of the ender dragon
        return fromFile == null ? Optional.empty() : Optional.of(Range.of(high ? fromFile.max() : fromFile.min()));
    }

    /**
     * The best guess without a file. Every monster has the attack damage attribute, and with 2 (the default of the game) it usually means that nobody has ever set it.
     * So 2 only counts for a mob that is seen to attack up close. A mob with a number of its own that can do both, does both.
     */
    private static List<AttackKind> attackKinds(Mob mob, boolean numberInFile) {
        boolean shoots = mob instanceof RangedAttackMob;
        // Nobody writes down the damage of a mob that does not attack.
        List<AttackKind> other = List.of(shoots ? AttackKind.RANGED : numberInFile ? AttackKind.MELEE : AttackKind.NONE);
        if (!mob.getAttributes().hasAttribute(Attributes.ATTACK_DAMAGE)) return other;
        boolean ownNumber = mob.getAttributeBaseValue(Attributes.ATTACK_DAMAGE) != Attributes.ATTACK_DAMAGE.value().getDefaultValue();
        boolean closeUp = attacksCloseUp(mob);
        if (ownNumber) return !shoots ? List.of(AttackKind.MELEE) : closeUp ? List.of(AttackKind.MELEE, AttackKind.RANGED) : List.of(AttackKind.RANGED);
        return closeUp && !shoots ? List.of(AttackKind.MELEE) : other;
    }

    private static boolean attacksCloseUp(Mob mob) {
        if (mob instanceof Slime || mob.getBrain().checkMemory(MemoryModuleType.ATTACK_TARGET, MemoryStatus.REGISTERED)) return true;
        boolean[] found = new boolean[1];
        // Only looks at the goals (they are protected), nothing is removed.
        mob.removeAllGoals(goal -> {
            found[0] |= goal instanceof MeleeAttackGoal || goal instanceof OcelotAttackGoal;
            return false;
        });
        return found[0];
    }
}
