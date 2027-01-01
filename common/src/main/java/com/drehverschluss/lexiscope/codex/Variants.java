package com.drehverschluss.lexiscope.codex;

import java.util.List;
import java.util.stream.Stream;
import javax.annotation.Nullable;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.Sheep;
import net.minecraft.world.entity.monster.Slime;
import net.minecraft.world.item.DyeColor;

/**
 * The same kind of mob in the sizes or colors in which it appears by itself, for everything that is not the same for all of them. Mobs of other mods that extend
 * one of these work as well. Every other mob has exactly one.
 *
 * @param label a translation key, empty if there is only this one
 */
public record Variants(String label, Mob mob) {
    private static final List<DyeColor> COLORS = List.of(DyeColor.WHITE, DyeColor.BLACK, DyeColor.GRAY, DyeColor.LIGHT_GRAY, DyeColor.BROWN, DyeColor.PINK);

    private record Size(int size, String label) {}

    private static final List<Size> SIZES = List.of(new Size(1, "lexiscope.size.small"), new Size(2, "lexiscope.size.medium"), new Size(4, "lexiscope.size.large"));

    /** Only in memory, call {@link Codex#discard} for all of them. Empty if the mob can't be created. */
    public static List<Variants> of(EntityType<?> type, ServerLevel level) {
        Mob first = Codex.create(type, level);
        return switch (first) {
            case null -> List.of();
            case Slime slime -> made(SIZES.stream().map(size -> {
                Slime one = size == SIZES.getFirst() ? slime : (Slime) Codex.create(type, level);
                if (one != null) one.setSize(size.size, true);
                return variant(size.label, one);
            }));
            case Sheep sheep -> made(COLORS.stream().map(color -> {
                Sheep one = color == COLORS.getFirst() ? sheep : (Sheep) Codex.create(type, level);
                if (one != null) one.setColor(color);
                return variant("color.minecraft." + color.getName(), one);
            }));
            default -> List.of(new Variants("", first));
        };
    }

    @Nullable
    private static Variants variant(String label, @Nullable Mob mob) {
        return mob == null ? null : new Variants(label, mob);
    }

    private static List<Variants> made(Stream<Variants> all) {
        return all.filter(one -> one != null).toList();
    }
}
