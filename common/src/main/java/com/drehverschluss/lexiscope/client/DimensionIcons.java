package com.drehverschluss.lexiscope.client;

import com.drehverschluss.lexiscope.Constants;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.Reader;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.world.item.ItemStack;

/** An item for every dimension, from {@code assets/<namespace>/lexiscope/dimension_icons.json} of all resource packs: {@code {"minecraft:the_end": "minecraft:end_stone"}}. */
public final class DimensionIcons {
    private static Map<ResourceLocation, ItemStack> icons = Map.of();

    private DimensionIcons() {}

    public static void load(ResourceManager resources) {
        Map<ResourceLocation, ItemStack> found = new HashMap<>();
        for (String namespace : resources.getNamespaces()) {
            // Later packs come later in the stack, so a file only has to contain what is different.
            resources.getResourceStack(ResourceLocation.fromNamespaceAndPath(namespace, Constants.MOD_ID + "/dimension_icons.json")).forEach(resource -> {
                try (Reader reader = resource.openAsReader()) {
                    if (!(JsonParser.parseReader(reader) instanceof JsonObject object)) throw new JsonParseException("not an object");
                    // An item of a mod that is not installed is no mistake.
                    object.entrySet().forEach(entry -> BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse(entry.getValue().getAsString()))
                            .ifPresent(item -> found.put(ResourceLocation.parse(entry.getKey()), new ItemStack(item))));
                } catch (IOException | RuntimeException e) {
                    Constants.LOG.warn("Lexiscope: can't read dimension_icons.json of {} in {}: {}", namespace, resource.sourcePackId(), e.toString());
                }
            });
        }
        icons = Map.copyOf(found);
    }

    /** Empty without an icon. */
    public static ItemStack of(ResourceLocation dimension) {
        return icons.getOrDefault(dimension, ItemStack.EMPTY);
    }
}
