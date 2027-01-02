package com.drehverschluss.lexiscope.drops;

import com.drehverschluss.lexiscope.Constants;
import com.drehverschluss.lexiscope.drops.LootMath.Kind;
import com.drehverschluss.lexiscope.mixin.MobAccessor;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.IntConsumer;
import javax.annotation.Nullable;
import net.minecraft.core.registries.Registries;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.PatrollingMonster;
import net.minecraft.world.entity.raid.Raid;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.levelgen.PositionalRandomFactory;

/**
 * What a mob wears or holds when it appears, and can drop. Only asks the one method in which mobs put on their equipment: it knows no world, so nothing can appear in
 * it. {@code finalizeSpawn} would do more, but it also brings riders along. How often something is worn can't be read from that, only whether always or not.
 * A mob that puts something on in another way needs a file.
 */
public final class Equipment {
    /** No zombie wears armor on the first one, every second one does on the other. */
    private static final DifficultyInstance EASIEST = new DifficultyInstance(Difficulty.EASY, 0, 0, 0), HARDEST = new DifficultyInstance(Difficulty.HARD, Long.MAX_VALUE, Long.MAX_VALUE, 1);
    private static final int SCRIPTS = 12, EACH = 8, MIXED = 256;

    private Equipment() {}

    /**
     * @param worn never {@link Drops.Worn#NO} for what is put on
     * @param chance in a kill, empty if only some have it
     * @param why it is only there in a special case
     * @param slot null if it can be in several
     */
    record Piece(Kind kind, Drops.Worn worn, Optional<Double> chance, Optional<Why> why, @Nullable EquipmentSlot slot) {}

    /** What a mob has in its hand without exception. Two different ones if it takes one of several, then those that hit the least and the most. */
    public record Weapon(ItemStack least, ItemStack most) {}

    /** Every try takes a while, and the strength of a mob is asked for again and again. */
    private static final Map<EntityType<?>, Optional<Weapon>> WEAPONS = new HashMap<>();

    private record Place(EquipmentSlot slot, Kind kind) {}

    private static final class Seen {
        private int times;
        private float chance;
        private boolean isSame = true;
    }

    /** @param mob in memory, it looks like before afterwards */
    static List<Piece> of(Mob mob) {
        List<Piece> pieces = new ArrayList<>();
        try {
            if (mob instanceof MobAccessor access && equipsItself(mob.getClass())) pieces.addAll(worn(mob, access));
            if (mob instanceof PatrollingMonster one && one.canBeLeader()) {
                pieces.add(new Piece(Kind.of(Raid.getLeaderBannerInstance(mob.registryAccess().lookupOrThrow(Registries.BANNER_PATTERN))), Drops.Worn.NO, Optional.empty(), Optional.of(Why.CAPTAIN), EquipmentSlot.HEAD));
            }
        } catch (RuntimeException | LinkageError e) {
            Constants.LOG.warn("Lexiscope: nothing about the equipment of {}, its mod throws an error: {}", mob.getType().getDescriptionId(), e.toString());
            Constants.LOG.debug("Lexiscope: details", e);
        }
        return List.copyOf(pieces);
    }

    /** Some of the items know the world they are from. */
    public static void forget() {
        WEAPONS.clear();
    }

    /** Empty if some of them have nothing in their hand, like most zombies. @param mob in memory, it looks like before afterwards */
    public static Optional<Weapon> weapon(Mob mob) {
        return WEAPONS.computeIfAbsent(mob.getType(), type -> {
            List<ItemStack> held = new ArrayList<>();
            try {
                if (!(mob instanceof MobAccessor access) || !equipsItself(mob.getClass())) return Optional.empty();
                equip(mob, access, i -> {
                    ItemStack item = mob.getMainHandItem();
                    if (held.stream().noneMatch(one -> ItemStack.isSameItem(one, item))) held.add(item.copy());
                });
            } catch (RuntimeException | LinkageError e) {
                return Optional.empty(); // it is in the log as soon as somebody asks for its drops
            }
            if (held.stream().anyMatch(ItemStack::isEmpty)) return Optional.empty();
            Comparator<ItemStack> byDamage = Comparator.comparingDouble(Equipment::damage);
            return held.stream().min(byDamage).map(least -> new Weapon(least, held.stream().max(byDamage).orElse(least)));
        });
    }

    private static double damage(ItemStack item) {
        double[] damage = new double[1];
        item.forEachModifier(EquipmentSlot.MAINHAND, (attribute, modifier) -> {
            if (attribute.equals(Attributes.ATTACK_DAMAGE)) damage[0] += modifier.amount();
        });
        return damage[0];
    }

    /** The game has armor ready for every mob, also for cows. Only those with a method of their own ever ask for it. */
    private static boolean equipsItself(Class<?> mob) {
        for (Class<?> one = mob; one != null && one != Mob.class; one = one.getSuperclass()) {
            for (Method method : one.getDeclaredMethods()) if (method.getName().equals("populateDefaultEquipmentSlots")) return true;
        }
        return false;
    }

    private static List<Piece> worn(Mob mob, MobAccessor access) {
        Map<Place, Seen> seen = new LinkedHashMap<>();
        int tries = equip(mob, access, i -> {
            for (EquipmentSlot slot : EquipmentSlot.values()) {
                ItemStack item = mob.getItemBySlot(slot);
                if (item.isEmpty()) continue;
                Seen one = seen.computeIfAbsent(new Place(slot, Kind.of(item)), key -> new Seen());
                float chance = access.lexiscope$dropChance(slot);
                one.isSame &= one.times++ == 0 || one.chance == chance;
                one.chance = chance;
            }
        });
        List<Piece> pieces = new ArrayList<>();
        seen.forEach((place, one) -> {
            if (one.isSame && one.chance <= 0) return; // it keeps that, like the sword of a vex
            boolean isAlways = one.times == tries && one.isSame;
            pieces.add(new Piece(place.kind, isAlways ? Drops.Worn.ALWAYS : Drops.Worn.of(place.slot), isAlways ? Optional.of(Math.min(1.0, one.chance)) : Optional.empty(), Optional.empty(), place.slot));
        });
        return pieces;
    }

    /** Lets the mob put on its equipment again and again. @param look called each time @return how often */
    private static int equip(Mob mob, MobAccessor access, IntConsumer look) {
        Map<EquipmentSlot, ItemStack> before = new EnumMap<>(EquipmentSlot.class);
        for (EquipmentSlot slot : EquipmentSlot.values()) before.put(slot, mob.getItemBySlot(slot).copy());
        int tries = 2 * SCRIPTS * EACH + MIXED;
        try {
            for (int i = 0; i < tries; i++) {
                access.lexiscope$equip(new Choices(i), i % 4 == 3 ? EASIEST : HARDEST);
                look.accept(i);
                for (EquipmentSlot slot : EquipmentSlot.values()) if (!ItemStack.matches(mob.getItemBySlot(slot), before.get(slot))) mob.setItemSlot(slot, before.get(slot).copy());
            }
        } finally {
            before.forEach(mob::setItemSlot);
        }
        return tries;
    }

    /**
     * Not random at all: answers so that a mob goes every way it can, also those it nearly never goes. First some small numbers and then only large ones, then the
     * other way round, and in the end a mix.
     */
    private static final class Choices implements RandomSource {
        private static final float LARGEST = 0x1.fffffep-1F;
        private final int number;
        private final RandomSource random;
        private int asked;

        private Choices(int number) {
            this.number = number;
            random = RandomSource.create(number * 7919L + 17);
        }

        /** Null for anything. */
        @Nullable
        private Float next() {
            if (number >= 2 * SCRIPTS * EACH) return switch (random.nextInt(4)) {
                case 0, 1 -> 0F;
                case 2 -> LARGEST;
                default -> null;
            };
            return asked++ < number / EACH % SCRIPTS == number < SCRIPTS * EACH ? 0F : LARGEST;
        }

        @Override
        public float nextFloat() {
            Float next = next();
            return next == null ? random.nextFloat() : next;
        }

        @Override
        public double nextDouble() {
            Float next = next();
            return next == null ? random.nextDouble() : next;
        }

        @Override
        public RandomSource fork() {
            return random.fork();
        }

        @Override
        public PositionalRandomFactory forkPositional() {
            return random.forkPositional();
        }

        @Override
        public void setSeed(long seed) {}

        @Override
        public int nextInt() {
            return random.nextInt();
        }

        @Override
        public int nextInt(int bound) {
            return random.nextInt(bound);
        }

        @Override
        public long nextLong() {
            return random.nextLong();
        }

        @Override
        public boolean nextBoolean() {
            return random.nextBoolean();
        }

        @Override
        public double nextGaussian() {
            return random.nextGaussian();
        }
    }
}
