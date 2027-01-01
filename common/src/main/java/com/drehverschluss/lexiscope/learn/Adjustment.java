package com.drehverschluss.lexiscope.learn;

import com.drehverschluss.lexiscope.data.Range;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.Holder;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;

/** How much a real mob differs from the calculation. A ratio and not the number, so it still fits at another place or level. */
public record Adjustment(Change health, Change armor, Change toughness, Change attack) {
    public static final Adjustment NONE = new Adjustment(Change.NONE, Change.NONE, Change.NONE, Change.NONE);

    /** Something times 0 stays 0, so there the difference is added. */
    public record Change(double factor, double plus) {
        static final Change NONE = new Change(1, 0);

        /** @param least smaller differences are not worth it */
        static Change between(Range calculated, double real, double least) {
            double nearest = Math.clamp(real, calculated.min(), calculated.max());
            double off = Math.abs(real - nearest);
            if (off <= least || off <= nearest * 0.1) return NONE;
            return nearest > 0 ? new Change(real / nearest, 0) : new Change(1, real);
        }

        private boolean isLike(Change other) {
            return Math.abs(factor - other.factor) <= 0.05 * factor && Math.abs(plus - other.plus) <= 0.05 * Math.max(1, plus);
        }
    }

    /**
     * Makes a mob that only exists in memory as strong as the real ones were. Before any bonus is added: what nobody knows usually changes the own values of a mob, and
     * the bonuses then count from there.
     */
    public void apply(Mob mob) {
        apply(mob, Attributes.MAX_HEALTH, health);
        apply(mob, Attributes.ARMOR, armor);
        apply(mob, Attributes.ARMOR_TOUGHNESS, toughness);
        apply(mob, Attributes.ATTACK_DAMAGE, attack);
    }

    private static void apply(Mob mob, Holder<Attribute> attribute, Change change) {
        AttributeInstance instance = mob.getAttributes().hasAttribute(attribute) ? mob.getAttribute(attribute) : null;
        if (instance != null && !change.equals(Change.NONE)) instance.setBaseValue(instance.getBaseValue() * change.factor + change.plus);
    }

    boolean isLike(Adjustment other) {
        return health.isLike(other.health) && armor.isLike(other.armor) && toughness.isLike(other.toughness) && attack.isLike(other.attack);
    }

    ListTag write() {
        ListTag list = new ListTag();
        for (Change change : List.of(health, armor, toughness, attack)) {
            list.add(DoubleTag.valueOf(change.factor));
            list.add(DoubleTag.valueOf(change.plus));
        }
        return list;
    }

    static Optional<Adjustment> read(CompoundTag tag, String key) {
        ListTag list = tag.getList(key, Tag.TAG_DOUBLE);
        if (list.size() != 8) return Optional.empty();
        Change[] changes = new Change[4];
        for (int i = 0; i < 4; i++) {
            double factor = list.getDouble(i * 2), plus = list.getDouble(i * 2 + 1);
            if (!Double.isFinite(factor) || !Double.isFinite(plus) || factor < 0 || plus < 0) return Optional.empty();
            changes[i] = new Change(factor, plus);
        }
        return Optional.of(new Adjustment(changes[0], changes[1], changes[2], changes[3]));
    }
}
