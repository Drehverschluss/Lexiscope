package com.drehverschluss.lexiscope.client;

import com.drehverschluss.lexiscope.Constants;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipProvider;

/**
 * Names for lists. Every armor trim is called "Smithing Template", every record "Music Disc": where several items share a name, the first line the item itself puts
 * into its hover text says which one it is. That is only used if it really tells them apart. Lines other mods add to the hover text don't count.
 */
public final class ItemNames {
    private record Known(Item item, DataComponentPatch components) {}

    private static final Map<Known, String> NAMES = new HashMap<>();
    /** All items by the name they share. Empty until somebody asks. */
    private static final Map<String, List<Item>> SHARED = new HashMap<>();

    private ItemNames() {}

    /** The language or the texts can be others now. */
    public static void forget() {
        NAMES.clear();
        SHARED.clear();
    }

    public static String of(ItemStack stack, Item.TooltipContext context) {
        return NAMES.computeIfAbsent(new Known(stack.getItem(), stack.getComponentsPatch()), key -> name(stack, context));
    }

    private static String name(ItemStack stack, Item.TooltipContext context) {
        String name = stack.getHoverName().getString();
        // A name somebody gave it is already its own.
        if (stack.has(DataComponents.CUSTOM_NAME)) return name;
        if (SHARED.isEmpty()) for (Item item : BuiltInRegistries.ITEM) SHARED.computeIfAbsent(item.getDefaultInstance().getHoverName().getString(), key -> new ArrayList<>()).add(item);
        List<Item> others = SHARED.getOrDefault(name, List.of());
        if (others.size() < 2) return name;
        String own = line(stack, context);
        if (own.isEmpty() || own.equals(name)) return name;
        return others.stream().filter(item -> item != stack.getItem()).anyMatch(item -> line(item.getDefaultInstance(), context).equals(own)) ? name : own;
    }

    /** In the order of {@link ItemStack#getTooltipLines}, without what other mods add. */
    private static String line(ItemStack stack, Item.TooltipContext context) {
        List<Component> lines = new ArrayList<>();
        try {
            stack.getItem().appendHoverText(stack, context, lines, TooltipFlag.NORMAL);
            for (var type : List.of(DataComponents.JUKEBOX_PLAYABLE, DataComponents.STORED_ENCHANTMENTS)) {
                if (stack.get(type) instanceof TooltipProvider provider) provider.addToTooltip(context, lines::add, TooltipFlag.NORMAL);
            }
        } catch (RuntimeException | LinkageError e) {
            Constants.LOG.debug("Lexiscope: no hover text of {}", stack, e);
            return "";
        }
        return lines.isEmpty() ? "" : lines.getFirst().getString().strip();
    }
}
