package com.drehverschluss.lexiscope.drops;

import com.drehverschluss.lexiscope.Constants;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.item.crafting.SmithingTransformRecipe;
import net.minecraft.world.item.crafting.SmithingTrimRecipe;

/** What can be made of an item. A block that only turns into ingots and back counts like the ingots. */
public final class Recipes {
    /** From a block to ingots to nuggets, and no further. */
    private static final int MOST_STEPS = 2;

    /** @param ingredients what every place of the recipe accepts */
    private record Known(ItemStack result, List<Set<Item>> ingredients) {
        /** The only item it takes, or none if it takes several. */
        Item only() {
            Set<Item> all = ingredients.isEmpty() ? Set.of() : ingredients.getFirst();
            return all.size() == 1 && ingredients.stream().allMatch(all::equals) ? all.iterator().next() : Items.AIR;
        }
    }

    /**
     * @param items what is made of it, every item once
     * @param gives what it can be taken apart into, and put together again from
     * @param trims it is a template that decorates armor
     */
    public record Uses(List<ItemStack> items, List<ItemStack> gives, boolean trims) {
        static final Uses NONE = new Uses(List.of(), List.of(), false);
    }

    private final HolderLookup.Provider registries;
    private final Deque<RecipeHolder<?>> unread;
    private final Map<Item, List<Known>> by = new HashMap<>(), with = new HashMap<>();
    private final Set<Item> trims = new HashSet<>();
    /** The same tag is in many recipes. */
    private final Map<Ingredient, Set<Item>> accepted = new HashMap<>();

    Recipes(RecipeManager recipes, HolderLookup.Provider registries) {
        this.registries = registries;
        unread = new ArrayDeque<>(recipes.getRecipes());
    }

    /** Reads one more recipe. @return false if all are read */
    boolean readNext() {
        RecipeHolder<?> holder = unread.poll();
        if (holder == null) return false;
        try {
            read(holder.value());
        } catch (RuntimeException | LinkageError e) {
            Constants.LOG.debug("Lexiscope: leaving out the recipe {}", holder.id(), e);
        }
        return true;
    }

    private void read(Recipe<?> recipe) {
        if (recipe instanceof SmithingTrimRecipe trim) {
            trims.addAll(items(trim.template));
            return;
        }
        if (recipe.isSpecial()) return;
        ItemStack result = recipe.getResultItem(registries);
        if (result.isEmpty()) return;
        List<Set<Item>> ingredients = new ArrayList<>();
        // The game does not list what smithing recipes take.
        List<Ingredient> places = recipe instanceof SmithingTransformRecipe smithing ? List.of(smithing.template, smithing.base, smithing.addition) : recipe.getIngredients();
        for (Ingredient place : places) if (!place.isEmpty()) ingredients.add(accepted.computeIfAbsent(place, Recipes::items));
        if (ingredients.isEmpty() || ingredients.stream().anyMatch(Set::isEmpty)) return;
        Known known = new Known(result, ingredients);
        by.computeIfAbsent(result.getItem(), key -> new ArrayList<>()).add(known);
        Set<Item> all = new HashSet<>();
        ingredients.forEach(all::addAll);
        all.forEach(item -> with.computeIfAbsent(item, key -> new ArrayList<>()).add(known));
    }

    private static Set<Item> items(Ingredient ingredient) {
        Set<Item> items = new HashSet<>();
        for (ItemStack stack : ingredient.getItems()) items.add(stack.getItem());
        // NeoForge puts a barrier in place of an empty tag, such a recipe can't be used.
        items.remove(Items.BARRIER);
        return items;
    }

    /** What the item can be taken apart into. Only if there is a way back, everything else is something new. */
    private List<ItemStack> parts(Item item) {
        return with.getOrDefault(item, List.of()).stream().filter(recipe -> recipe.only() == item && recipe.result.getItem() != item
                && by.getOrDefault(item, List.of()).stream().anyMatch(back -> back.only() == recipe.result.getItem())).map(Known::result).toList();
    }

    /**
     * Can it be made of things that don't already need this item.
     *
     * @param elsewhere can an item be found in another place
     */
    boolean canBeMade(Item item, Predicate<Item> elsewhere) {
        Set<Item> own = new HashSet<>(Set.of(item));
        parts(item).forEach(part -> own.add(part.getItem()));
        // Ingots somebody can find or make otherwise are also a way to the block.
        own.removeIf(part -> part != item && (elsewhere.test(part) || isMadeWithout(part, own)));
        return isMadeWithout(item, own);
    }

    private boolean isMadeWithout(Item item, Set<Item> own) {
        return by.getOrDefault(item, List.of()).stream().anyMatch(way -> way.ingredients.stream().noneMatch(own::containsAll));
    }

    Uses of(Item item) {
        Map<Item, ItemStack> made = new HashMap<>(), gives = new HashMap<>();
        Set<Item> seen = new HashSet<>(Set.of(item));
        List<Item> now = List.of(item);
        for (int step = 0; step <= MOST_STEPS && !now.isEmpty(); step++) {
            List<Item> next = new ArrayList<>();
            for (Item one : now) {
                // Only what the boss gives is taken apart. Nobody needs to know that an ingot also fits back into the block.
                for (ItemStack part : parts(one)) if (seen.add(part.getItem())) {
                    next.add(part.getItem());
                    if (one == item) gives.put(part.getItem(), part);
                }
                for (Known recipe : with.getOrDefault(one, List.of())) made.putIfAbsent(recipe.result.getItem(), recipe.result);
            }
            now = next;
        }
        seen.forEach(made::remove);
        if (made.isEmpty() && gives.isEmpty() && !trims.contains(item)) return Uses.NONE;
        return new Uses(sorted(made), sorted(gives), trims.contains(item));
    }

    private static List<ItemStack> sorted(Map<Item, ItemStack> items) {
        return items.values().stream().sorted(Comparator.comparing(stack -> BuiltInRegistries.ITEM.getKey(stack.getItem()))).map(ItemStack::copy).toList();
    }
}
