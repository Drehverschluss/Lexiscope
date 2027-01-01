package com.drehverschluss.lexiscope.compat;

import com.drehverschluss.lexiscope.codex.CodexMob;
import com.drehverschluss.lexiscope.data.DropFiles.Look;
import com.drehverschluss.lexiscope.drops.DropSource;
import com.drehverschluss.lexiscope.drops.Drops;
import com.drehverschluss.lexiscope.drops.LootOrigin;
import com.drehverschluss.lexiscope.places.Here;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import javax.annotation.Nullable;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.common.ModConfigSpec;

/**
 * Renegades, tested with 0.1.0. They drop what they wear, every piece with the chance of the config. What that is depends on the place and on how far away it is, so
 * everything they can have is shown. The mod is in no Maven repository, so the few things are looked up by name, all of them right here.
 */
final class RenegadesLoot implements DropSource {
    private static final String MOD = "renegades", CLASSES = "com.drehverschluss.renegades.";

    private final Method pool, types, entries, equipment, rare, rareItems, options, item, tag;
    private final Class<?> itemOption;
    private final ModConfigSpec.DoubleValue armor, weapon;

    RenegadesLoot() {
        try {
            Class<?> pools = Class.forName(CLASSES + "equipment.EquipmentPools"), config = Class.forName(CLASSES + "config.RenegadesConfig");
            itemOption = Class.forName(CLASSES + "equipment.ItemChoice$ItemOption");
            pool = pools.getMethod("get", EntityType.class);
            types = pools.getMethod("entityTypes");
            entries = Class.forName(CLASSES + "equipment.EquipmentPools$Pool").getMethod("entries");
            equipment = Class.forName(CLASSES + "equipment.EquipmentPoolEntry").getMethod("equipment");
            rare = Class.forName(CLASSES + "equipment.RareItems").getMethod("get", EntityType.class);
            rareItems = Class.forName(CLASSES + "equipment.RareItemEntry").getMethod("items");
            options = Class.forName(CLASSES + "equipment.ItemChoice").getMethod("options");
            item = itemOption.getMethod("item");
            tag = Class.forName(CLASSES + "equipment.ItemChoice$TagOption").getMethod("tag");
            armor = (ModConfigSpec.DoubleValue) config.getField("ARMOR_DROP_CHANCE").get(null);
            weapon = (ModConfigSpec.DoubleValue) config.getField("WEAPON_DROP_CHANCE").get(null);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    @Override
    public void collect(MinecraftServer server, Asked asked, Out out) {}

    @Override
    public void mob(MinecraftServer server, CodexMob mob, Mob body, @Nullable Here here, Out out) {
        if (!BuiltInRegistries.ENTITY_TYPE.getKey(mob.type()).getNamespace().equals(MOD)) return;
        out.dressesItself();
        try {
            // The entry for all of them shows what any of them can have.
            Collection<?> these = mob.special().isPresent() ? (Set<?>) types.invoke(null) : List.of(mob.type());
            Map<Item, Drops.Item> items = new LinkedHashMap<>();
            for (Object type : these) for (Object entry : (List<?>) entries.invoke(pool.invoke(null, type))) for (Object choice : ((Map<?, ?>) equipment.invoke(entry)).values()) for (Object option : (List<?>) options.invoke(choice)) add(option, items);
            // Now and then one of these takes the place of a usual piece.
            for (Object type : these) for (Object entry : (List<?>) rare.invoke(null, type)) for (Object option : (List<?>) options.invoke(rareItems.invoke(entry))) add(option, items);
            long least = Math.round(100 * Math.min(armor.get(), weapon.get())), most = Math.round(100 * Math.max(armor.get(), weapon.get()));
            Look look = new Look("lexiscope.row.worn_gear", Optional.empty(), 66, Optional.of("lexiscope.row.each_piece|" + (least == most ? least : least + "–" + most) + "%"), List.of(), false);
            if (most > 0) out.row(new Roll(look, Optional.empty(), new ArrayList<>(items.values())), null, LootOrigin.EQUIPMENT, MOD);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e.getCause() == null ? e : e.getCause());
        }
    }

    private void add(Object option, Map<Item, Drops.Item> out) throws ReflectiveOperationException {
        List<Item> all = new ArrayList<>();
        if (itemOption.isInstance(option)) all.add((Item) item.invoke(option));
        else {
            @SuppressWarnings("unchecked")
            TagKey<Item> items = (TagKey<Item>) tag.invoke(option);
            BuiltInRegistries.ITEM.getTagOrEmpty(items).forEach(one -> all.add(one.value()));
        }
        all.forEach(one -> out.putIfAbsent(one, new Drops.Item(new ItemStack(one), Optional.empty())));
    }
}
