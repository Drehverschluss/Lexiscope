package com.drehverschluss.lexiscope.codex;

import com.drehverschluss.lexiscope.Constants;
import java.util.List;
import java.util.stream.IntStream;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;

/** The entity type tags that decide what is a boss. A tag always wins over a file. */
public final class MobTags {
    /** {@code lexiscope:tier_1} to {@code lexiscope:tier_6}, the first one is tier 1. */
    public static final List<TagKey<EntityType<?>>> TIERS = IntStream.rangeClosed(1, 6).mapToObj(tier -> own("tier_" + tier)).toList();
    public static final TagKey<EntityType<?>> MINIBOSS = own("miniboss");
    public static final TagKey<EntityType<?>> BOSS = own("boss");
    public static final TagKey<EntityType<?>> NOT_BOSS = own("not_boss");
    public static final TagKey<EntityType<?>> HIDDEN = own("hidden");
    /** The common tag many boss mods bring along. */
    public static final TagKey<EntityType<?>> COMMON_BOSSES = TagKey.create(Registries.ENTITY_TYPE, ResourceLocation.fromNamespaceAndPath("c", "bosses"));

    private MobTags() {}

    private static TagKey<EntityType<?>> own(String name) {
        return TagKey.create(Registries.ENTITY_TYPE, ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, name));
    }

    /** The highest tier a tag gives, 0 without one. */
    public static int tier(EntityType<?> type) {
        for (int tier = TIERS.size(); tier > 0; tier--) if (type.is(TIERS.get(tier - 1))) return tier;
        return 0;
    }
}
