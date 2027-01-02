package com.drehverschluss.lexiscope.strength;

import com.drehverschluss.lexiscope.Constants;
import com.drehverschluss.lexiscope.codex.Codex;
import com.drehverschluss.lexiscope.codex.CodexMob;
import com.drehverschluss.lexiscope.data.AttackKind;
import com.drehverschluss.lexiscope.data.MobEntry;
import com.drehverschluss.lexiscope.data.Range;
import com.drehverschluss.lexiscope.drops.Equipment;
import com.drehverschluss.lexiscope.learn.Adjustment;
import com.drehverschluss.lexiscope.places.Spot;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;
import javax.annotation.Nullable;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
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
 * the sword of every tenth zombie) is not in such a mob, those values come from the files as ranges. A weapon all of them have counts.
 */
public final class StrengthCalculator {
    private static final ResourceLocation ATTACK = BuiltInRegistries.ATTRIBUTE.getKey(Attributes.ATTACK_DAMAGE.value());

    private static final Range ZERO = Range.of(0);
    private static final String BASE = "base";

    private StrengthCalculator() {}

    /**
     * @param spots the values are true for all of them, as ranges if they differ
     * @param player who is asking, null for values that are the same for everybody
     * @param learned how much real mobs differed from the calculation
     * @return empty if the mob can't be created or read, that is in the log
     */
    public static Optional<Strength> calculate(CodexMob mob, List<Spot> spots, @Nullable ServerPlayer player, Adjustment learned) {
        return calculate(mob, spots, player, learned, StrengthSources.all());
    }

    /**
     * Without everything that can be recognized on a real mob. This is what a real mob is compared with: it may have appeared at another place, for another player or
     * with another level than it would now.
     */
    public static Optional<Strength> plain(CodexMob mob, Spot spot, @Nullable ServerPlayer player) {
        return calculate(mob, List.of(spot), player, Adjustment.NONE, StrengthSources.all().stream()
                .filter(source -> StrengthSources.ask(source, one -> Optional.of(one.modifiers().isEmpty())).orElse(false)).toList());
    }

    private static Optional<Strength> calculate(CodexMob mob, List<Spot> spots, @Nullable ServerPlayer player, Adjustment learned, List<StrengthSource> sources) {
        List<StrengthSource> now = List.copyOf(sources);
        boolean isRolled = ranges(mob).anyMatch(range -> !range.isFixed());
        Reading all = null;
        for (Spot spot : spots) {
            // Once with the smallest numbers, and only if something varies once more with the largest.
            Reading one = read(mob, spot, player, learned, now, false);
            if (one != null && (isRolled || one.varies)) {
                Reading high = read(mob, spot, player, learned, now, true);
                one = high == null ? null : one.with(high);
            }
            if (one == null) return Optional.empty();
            all = all == null ? one : all.with(one);
        }
        // A source that has just failed may have left half of its bonuses.
        List<StrengthSource> left = now.stream().filter(StrengthSources.all()::contains).toList();
        if (left.size() < now.size()) return calculate(mob, spots, player, learned, left);
        return Optional.ofNullable(all).map(reading -> reading.result(!learned.equals(Adjustment.NONE)));
    }

    private static Stream<Range> ranges(CodexMob mob) {
        return mob.files().stream().flatMap(files -> files.entry().baseAttributes().values().stream());
    }

    /** The four numbers, always as ranges. */
    private record Values(Range health, Range armor, Range toughness, Optional<Range> attack) {
        Values with(Values other) {
            return new Values(health.with(other.health), armor.with(other.armor), toughness.with(other.toughness), attack.flatMap(one -> other.attack.map(one::with)));
        }

        /** From these to the other ones. */
        private Values to(Values after) {
            return new Values(change(health, after.health), change(armor, after.armor), change(toughness, after.toughness), Optional.of(attack.flatMap(one -> after.attack.map(two -> change(one, two))).orElse(ZERO)));
        }

        private static Range change(Range before, Range after) {
            double low = clean(after.min() - before.min()), high = clean(after.max() - before.max());
            return new Range(Math.min(low, high), Math.max(low, high));
        }

        /** Without the dust of calculating with floats. */
        private static double clean(double value) {
            return Math.abs(value) < 0.005 ? 0 : value;
        }

        private boolean isNothing() {
            return health.equals(ZERO) && armor.equals(ZERO) && toughness.equals(ZERO) && attack.orElse(ZERO).equals(ZERO);
        }
    }

    /** @param source null for the own values of the mob and what was learned */
    private record Added(Component name, Component general, Values values, @Nullable String source) {
        Added with(Added other) {
            return new Added(name.equals(other.name) ? name : general, general, values.with(other.values), source);
        }
    }

    private record Players(int now, int most, Range health, double attack) {}

    private record Reading(Values values, List<AttackKind> kinds, Optional<Range> levels, Map<String, Added> parts, Optional<Players> players, Set<StrengthSource.Note> notes, boolean varies) {
        Reading with(Reading other) {
            Map<String, Added> all = new LinkedHashMap<>();
            Values nothing = new Values(ZERO, ZERO, ZERO, Optional.of(ZERO));
            // Whatever is not there adds nothing there.
            parts.forEach((key, part) -> all.put(key, part.with(other.parts.getOrDefault(key, new Added(part.name, part.general, nothing, part.source)))));
            other.parts.forEach((key, part) -> all.computeIfAbsent(key, id -> part.with(new Added(part.name, part.general, nothing, part.source))));
            Set<StrengthSource.Note> both = new LinkedHashSet<>(notes);
            both.addAll(other.notes);
            return new Reading(values.with(other.values), other.kinds, levels.flatMap(one -> other.levels.map(one::with)).or(() -> levels).or(() -> other.levels), all,
                    players.flatMap(one -> other.players.map(two -> new Players(one.now, one.most, one.health.with(two.health), strongest(other) > strongest(this) ? two.attack : one.attack))).or(() -> other.players), both, varies || other.varies);
        }

        private static double strongest(Reading reading) {
            return reading.values.attack.map(Range::max).orElse(0.0);
        }

        Strength result(boolean isAdjusted) {
            List<Strength.Part> shown = new ArrayList<>();
            List<String> sources = new ArrayList<>();
            parts.forEach((key, part) -> {
                Values add = part.values;
                if (!key.equals(BASE) && add.isNothing()) return;
                shown.add(new Strength.Part(part.name, add.health, add.armor, add.toughness, add.attack.orElse(ZERO)));
                if (part.source != null && !sources.contains(part.source)) sources.add(part.source);
            });
            return new Strength(values.health, values.armor, values.toughness, kinds, values.attack, levels,
                    players.map(one -> new Strength.PerPlayer(one.now, one.health, one.attack, one.most)), List.copyOf(shown), List.copyOf(sources), List.copyOf(notes), isAdjusted);
        }
    }

    @Nullable
    private static Reading read(CodexMob entry, Spot spot, @Nullable ServerPlayer player, Adjustment learned, List<StrengthSource> sources, boolean isHigh) {
        Mob mob = Codex.create(entry.type(), spot.level());
        if (mob == null) return null;
        try {
            mob.moveTo(spot.place(), 0, 0);
            Map<ResourceLocation, Range> base = entry.files().map(files -> files.entry().baseAttributes()).orElse(Map.of());
            List<MobEntry.Hit> hits = entry.files().flatMap(files -> files.entry().hits()).orElse(List.of());
            List<AttackKind> kinds = entry.files().flatMap(files -> files.entry().attack()).orElseGet(() -> attackKinds(mob, base.containsKey(ATTACK) || !hits.isEmpty()));
            base.forEach((id, range) -> set(mob, id, isHigh ? range.max() : range.min()));
            entry.files().map(files -> files.entry().byDifficulty().get(spot.level().getDifficulty())).ifPresent(factors -> factors.forEach((id, factor) ->
                    BuiltInRegistries.ATTRIBUTE.getHolder(id).filter(mob.getAttributes()::hasAttribute).map(mob::getAttribute).ifPresent(own -> own.setBaseValue(own.getBaseValue() * factor))));
            // A number in a file is the whole damage, with the weapon.
            Optional<Equipment.Weapon> weapon = base.containsKey(ATTACK) || !hits.isEmpty() ? Optional.empty() : Equipment.weapon(mob);
            weapon.ifPresent(one -> (isHigh ? one.most() : one.least()).forEachModifier(EquipmentSlot.MAINHAND, (attribute, modifier) ->
                    Optional.ofNullable(mob.getAttribute(attribute)).ifPresent(own -> own.addOrUpdateTransientModifier(modifier))));
            Attack attack = new Attack(kinds, hits, base.get(ATTACK), isHigh);

            Map<String, Added> parts = new LinkedHashMap<>();
            Values before = values(mob, attack);
            parts.put(BASE, new Added(Component.translatable("lexiscope.part.base"), Component.translatable("lexiscope.part.base"), before, null));
            if (!learned.equals(Adjustment.NONE)) {
                learned.apply(mob);
                Values after = values(mob, attack);
                parts.put("learned", new Added(Component.translatable("lexiscope.part.learned"), Component.translatable("lexiscope.part.learned"), before.to(after), null));
                before = after;
            }

            Optional<Range> levels = StrengthSources.levels(mob, spot, player);
            int level = levels.map(range -> (int) Math.round(isHigh ? range.max() : range.min())).orElse(0);
            StrengthSource.Situation now = new StrengthSource.Situation(entry, spot, levels, level, isHigh, player);
            boolean varies = levels.isPresent() && !levels.get().isFixed() || weapon.filter(one -> one.least() != one.most()).isPresent();
            Set<StrengthSource.Note> notes = new LinkedHashSet<>();
            for (StrengthSource source : sources) {
                if (!StrengthSources.all().contains(source)) continue; // has just failed
                for (StrengthSource.Bonus bonus : StrengthSources.ask(source, one -> Optional.of(one.bonuses(mob, now))).orElse(List.of())) {
                    if (StrengthSources.ask(source, one -> {
                        bonus.add().accept(mob);
                        return Optional.of(true);
                    }).isEmpty()) break;
                    Values after = values(mob, attack);
                    parts.put(bonus.key(), new Added(bonus.name(), bonus.general(), before.to(after), source.name()));
                    before = after;
                    varies |= bonus.varies();
                }
                notes.addAll(StrengthSources.ask(source, one -> Optional.of(one.notes(mob, now))).orElse(List.of()));
            }
            return new Reading(before, kinds, levels, parts, players(mob, attack, before, sources, now), notes, varies);
        } catch (RuntimeException | LinkageError e) {
            Constants.LOG.warn("Lexiscope: no values for {}, its mod throws an error: {}", entry.id(), e.toString());
            return null;
        } finally {
            Codex.discard(mob);
        }
    }

    /** Lets all sources count one more player and looks what it changes. */
    private static Optional<Players> players(Mob mob, Attack attack, Values before, List<StrengthSource> sources, StrengthSource.Situation now) {
        int count = 0, most = 0;
        for (StrengthSource source : sources) {
            if (!StrengthSources.all().contains(source)) continue;
            Optional<StrengthSource.Crowd> crowd = StrengthSources.ask(source, one -> one.crowd(mob, now));
            if (crowd.isEmpty()) continue;
            count = Math.max(count, crowd.get().players());
            most = Math.max(most, crowd.get().mostPlayers());
            StrengthSources.ask(source, one -> {
                crowd.get().oneMore().accept(mob);
                return Optional.empty();
            });
        }
        if (most < 2) return Optional.empty();
        Values more = before.to(values(mob, attack));
        double strongest = before.attack.map(Range::max).orElse(0.0);
        double share = strongest > 0 ? more.attack.orElse(ZERO).max() / strongest : 0;
        boolean isFull = count >= most;
        return !isFull && more.health.equals(ZERO) && share == 0 ? Optional.empty() : Optional.of(new Players(count, most, more.health, share));
    }

    private static Values values(Mob mob, Attack attack) {
        return new Values(Range.of(mob.getMaxHealth()), Range.of(mob.getAttributeValue(Attributes.ARMOR)), Range.of(mob.getAttributeValue(Attributes.ARMOR_TOUGHNESS)), attack.of(mob));
    }

    private static void set(Mob mob, ResourceLocation id, double value) {
        Optional<Holder.Reference<Attribute>> attribute = BuiltInRegistries.ATTRIBUTE.getHolder(id);
        AttributeInstance instance = attribute.isEmpty() ? null : mob.getAttribute(attribute.get());
        if (instance != null) instance.setBaseValue(value);
    }

    /**
     * What a hit does. Only a number that is really used: a file that names another kind of attack can still give it, like for the beam of guardians.
     *
     * @param hits for mobs whose hits are not simply their attack damage
     * @param fromFile the attack damage in the file
     */
    private record Attack(List<AttackKind> kinds, List<MobEntry.Hit> hits, @Nullable Range fromFile, boolean isHigh) {
        Optional<Range> of(Mob mob) {
            AttributeInstance damage = mob.getAttributes().hasAttribute(Attributes.ATTACK_DAMAGE) ? mob.getAttribute(Attributes.ATTACK_DAMAGE) : null;
            if (!hits.isEmpty()) {
                Range all = null;
                double own = damage == null ? 0 : damage.getBaseValue();
                for (MobEntry.Hit hit : hits) {
                    if (damage != null) damage.setBaseValue(hit.attackDamage().orElse(own));
                    double value = damage == null ? 0 : hit.whole() ? Math.floor(damage.getValue()) : damage.getValue();
                    Range one = new Range(felt(mob, value * hit.times().min() + hit.plus().min()), felt(mob, value * hit.times().max() + hit.plus().max()));
                    all = all == null ? one : all.with(one);
                }
                if (damage != null) damage.setBaseValue(own);
                return Optional.of(all);
            }
            if (fromFile == null && !kinds.contains(AttackKind.MELEE)) return Optional.empty();
            if (damage != null) return Optional.of(Range.of(felt(mob, damage.getValue())));
            // Damage that is fixed in the code of the mob, like the bite of the ender dragon. No bonus on the attack damage changes it.
            return fromFile == null ? Optional.empty() : Optional.of(Range.of(felt(mob, isHigh ? fromFile.max() : fromFile.min())));
        }

        private static double felt(Mob mob, double damage) {
            if (damage <= 0) return 0;
            for (StrengthSource source : StrengthSources.all()) {
                double before = damage;
                damage = StrengthSources.ask(source, one -> Optional.of(one.hit(mob, before))).orElse(before);
            }
            return damage;
        }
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
