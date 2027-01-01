package com.drehverschluss.lexiscope.compat;

import com.drehverschluss.lexiscope.codex.CodexMob;
import com.drehverschluss.lexiscope.data.DropFiles.Look;
import com.drehverschluss.lexiscope.data.GroupFiles;
import com.drehverschluss.lexiscope.drops.DropSource;
import com.drehverschluss.lexiscope.drops.Drops;
import com.drehverschluss.lexiscope.drops.LootOrigin;
import com.drehverschluss.lexiscope.places.Here;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import javax.annotation.Nullable;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/**
 * Brutal Bosses, tested with 8.7. Some of them drop a part of what they wear. They also give items of the chest they guard, but which chest that is is different for each
 * of them, so the entry only says it in words. The mod is in no Maven repository, so the few things are looked up by name, all of them right here.
 */
final class BrutalBossesLoot implements DropSource {
    /** What the mod calls its mark in the saved data of a mob. */
    private static final String MARK = "brutalbosses:bosscap";
    private static final Look WORN = new Look("lexiscope.row.worn_gear", Optional.empty(), 66, Optional.of("lexiscope.row.depends_on_boss"), List.of(), false);

    private final Field manager, bosses, gear;
    private final Method attribute, entity;

    BrutalBossesLoot() {
        try {
            Class<?> all = Class.forName("com.brutalbosses.entity.BossTypeManager"), type = Class.forName("com.brutalbosses.entity.BossType");
            manager = all.getDeclaredField("instance");
            bosses = all.getDeclaredField("bosses");
            gear = type.getDeclaredField("gearMap");
            for (Field one : List.of(manager, bosses, gear)) one.setAccessible(true);
            entity = type.getMethod("getEntityType");
            attribute = type.getMethod("getCustomAttributeValueOrDefault", String.class, float.class);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    private static boolean isGroup(CodexMob mob) {
        return mob.special().flatMap(special -> special.file().content().marker()).flatMap(GroupFiles.Marker::saved).equals(Optional.of(MARK));
    }

    @Override
    public Collection<EntityType<?>> kinds(CodexMob group) {
        if (!isGroup(group)) return List.of();
        try {
            List<EntityType<?>> kinds = new ArrayList<>();
            for (Object type : ((Map<?, ?>) bosses.get(manager.get(null))).values()) kinds.add((EntityType<?>) entity.invoke(type));
            return kinds;
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    @Override
    public void collect(MinecraftServer server, Asked asked, Out out) {}

    @Override
    public void mob(MinecraftServer server, CodexMob mob, Mob body, @Nullable Here here, Out out) {
        if (!isGroup(mob)) return;
        Map<Item, Drops.Item> items = new LinkedHashMap<>();
        try {
            for (Object type : ((Map<?, ?>) bosses.get(manager.get(null))).values()) {
                Map<?, ?> worn = (Map<?, ?>) gear.get(type);
                int count = Math.min(EquipmentSlot.values().length, (int) (float) attribute.invoke(type, "dropgear", 0F));
                for (int i = 0; i < count; i++) if (worn.get(EquipmentSlot.values()[i]) instanceof ItemStack item && !item.isEmpty()) items.putIfAbsent(item.getItem(), new Drops.Item(item.copyWithCount(1), Optional.empty()));
            }
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
        out.row(new Roll(WORN, Optional.empty(), new ArrayList<>(items.values())), null, LootOrigin.EQUIPMENT, "brutalbosses");
    }
}
