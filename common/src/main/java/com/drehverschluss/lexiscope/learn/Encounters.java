package com.drehverschluss.lexiscope.learn;

import com.drehverschluss.lexiscope.codex.CodexMob;
import com.drehverschluss.lexiscope.data.MobEntry.Place;
import com.drehverschluss.lexiscope.strength.Strength;
import com.drehverschluss.lexiscope.strength.StrengthSources;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.level.levelgen.structure.Structure;

/**
 * Compares a real mob with the calculation when a player fights it. Mods nobody knows can make mobs stronger only when they appear, this is how Lexiscope notices.
 */
public final class Encounters {
    private static final ResourceLocation ATTACK = BuiltInRegistries.ATTRIBUTE.getKey(Attributes.ATTACK_DAMAGE.value());
    private static final int REMEMBERED = 512;
    /** A normal mob can be an exception (the leader of a group of zombies has up to 100 health), so several have to agree. */
    static final int AGREEING = 3;

    private final WorldKnowledge knowledge;
    private final Map<ResourceLocation, Guess> guesses = new HashMap<>();
    private final Set<UUID> seen = Collections.newSetFromMap(new LinkedHashMap<>() {
        @Override
        protected boolean removeEldestEntry(Map.Entry<UUID, Boolean> eldest) {
            return size() > REMEMBERED;
        }
    });

    private record Guess(Adjustment adjustment, int times) {}

    public Encounters(WorldKnowledge knowledge) {
        this.knowledge = knowledge;
    }

    /** Every single mob is only looked at once. */
    public boolean isNew(Mob mob) {
        return seen.add(mob.getUUID());
    }

    /** @param calculated from {@link com.drehverschluss.lexiscope.strength.StrengthCalculator#plain}: without anything learned, and without what can be recognized on the mob */
    public void compare(CodexMob entry, Mob mob, Strength calculated) {
        // Damage that a file gives is often not the attribute of the mob (hits that are rolled, damage fixed in the code), so there is nothing to compare.
        boolean attackInFile = entry.files().map(files -> files.entry().baseAttributes().containsKey(ATTACK) || files.entry().hits().isPresent()).orElse(false);
        boolean armed = !entry.isBoss() && !mob.getMainHandItem().isEmpty(); // maybe with the sword of a player
        Adjustment now = new Adjustment(change(mob, Attributes.MAX_HEALTH, calculated.health()), change(mob, Attributes.ARMOR, calculated.armor()),
                change(mob, Attributes.ARMOR_TOUGHNESS, calculated.toughness()),
                attackInFile || armed || calculated.attack().isEmpty() ? Adjustment.Change.NONE : change(mob, Attributes.ATTACK_DAMAGE, calculated.attack().get()));
        if (entry.isBoss()) {
            knowledge.adjust(entry.id(), now);
            return;
        }
        if (now.isLike(knowledge.adjustment(entry.id()))) {
            guesses.remove(entry.id());
            return;
        }
        Guess before = guesses.get(entry.id());
        Guess guess = before != null && before.adjustment.isLike(now) ? new Guess(now, before.times + 1) : new Guess(now, 1);
        if (guess.times < AGREEING) guesses.put(entry.id(), guess);
        else {
            guesses.remove(entry.id());
            knowledge.adjust(entry.id(), now);
        }
    }

    private static Adjustment.Change change(Mob mob, Holder<Attribute> attribute, com.drehverschluss.lexiscope.data.Range calculated) {
        OptionalDouble real = usual(mob, attribute);
        return real.isEmpty() ? Adjustment.Change.NONE : Adjustment.Change.between(calculated, real.getAsDouble(), 0.5);
    }

    /** The value without potion effects, enchantments, worn armor and all known bonuses. Only the weapon itself stays, the mob is made to hold it. */
    static OptionalDouble usual(Mob mob, Holder<Attribute> attribute) {
        AttributeInstance real = mob.getAttribute(attribute);
        if (real == null) return OptionalDouble.empty();
        AttributeInstance copy = new AttributeInstance(attribute, changed -> {});
        copy.replaceFrom(real);
        for (MobEffectInstance effect : mob.getActiveEffects()) effect.getEffect().value().createModifiers(effect.getAmplifier(), (of, modifier) -> remove(copy, of, modifier.id()));
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            ItemStack item = mob.getItemBySlot(slot);
            if (item.isEmpty()) continue;
            if (slot == EquipmentSlot.MAINHAND) EnchantmentHelper.forEachModifier(item, slot, (of, modifier) -> remove(copy, of, modifier.id()));
            else item.forEachModifier(slot, (of, modifier) -> remove(copy, of, modifier.id()));
        }
        for (AttributeModifier modifier : List.copyOf(copy.getModifiers())) if (StrengthSources.isKnown(modifier.id())) copy.removeModifier(modifier.id());
        return OptionalDouble.of(copy.getValue());
    }

    private static void remove(AttributeInstance from, Holder<Attribute> attribute, ResourceLocation modifier) {
        if (attribute.equals(from.getAttribute())) from.removeModifier(modifier);
    }

    /** The structure a mob stands in. The smallest one if there are several, a boss room can be inside something large. */
    public static Optional<Place> structureAt(Mob mob) {
        return mob.level() instanceof ServerLevel level ? structureAt(level, mob.blockPosition()) : Optional.empty();
    }

    public static Optional<Place> structureAt(ServerLevel level, BlockPos at) {
        var registry = level.registryAccess().registryOrThrow(Registries.STRUCTURE);
        return level.structureManager().getAllStructuresAt(at).keySet().stream()
                .map(structure -> Map.entry(structure, level.structureManager().getStructureWithPieceAt(at, structure)))
                .filter(entry -> entry.getValue().isValid())
                .min(Comparator.comparingLong((Map.Entry<Structure, net.minecraft.world.level.levelgen.structure.StructureStart> entry) -> {
                    var box = entry.getValue().getBoundingBox();
                    return (long) box.getXSpan() * box.getYSpan() * box.getZSpan();
                }))
                .map(entry -> new Place(Place.Kind.STRUCTURE, Optional.ofNullable(registry.getKey(entry.getKey())), Optional.of(level.dimension().location())))
                .filter(place -> place.id().isPresent());
    }
}
