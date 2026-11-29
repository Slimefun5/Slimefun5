package io.github.thebusybiscuit.slimefun5.core.machines;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import javax.annotation.Nonnull;

import org.bukkit.inventory.ItemStack;

import io.github.thebusybiscuit.slimefun5.api.items.SlimefunItem;
import io.github.thebusybiscuit.slimefun5.api.recipes.RecipeType;

/**
 * The crafted items that cannot be made on the running version, which the guide does not show there.
 */
public final class UncraftableItems {

    private UncraftableItems() {}

    /**
     * Hides from the guide each of {@code items} that cannot be made on this version, and returns them.
     *
     * @implNote Decided on every start rather than written to Items.yml: a persisted {@code hide-in-guide}
     *           outlives the version it was decided on and every later code default.
     */
    @Nonnull
    public static Set<SlimefunItem> hideFromGuide(@Nonnull Collection<SlimefunItem> items) {
        Set<SlimefunItem> uncraftable = find(items);
        uncraftable.forEach(item -> item.setHidden(true));
        return uncraftable;
    }

    /**
     * Those of {@code items} that cannot be made on this version: a crafted item whose recipe holds an item the
     * version lacks, and every crafted item whose recipe holds one of those.
     */
    @Nonnull
    public static Set<SlimefunItem> find(@Nonnull Collection<SlimefunItem> items) {
        Set<SlimefunItem> uncraftable = new LinkedHashSet<>();
        Map<SlimefunItem, List<SlimefunItem>> usedBy = new HashMap<>();

        for (SlimefunItem item : items) {
            ItemStack[] recipe = item.getRecipe();

            if (recipe == null || !isCrafted(item.getRecipeType())) {
                continue;
            }

            if (!VersionItemForms.exists(recipe)) {
                uncraftable.add(item);
                continue;
            }

            for (ItemStack ingredient : recipe) {
                SlimefunItem ingredientItem = SlimefunItem.getByItem(ingredient);

                if (ingredientItem != null && ingredientItem != item) {
                    usedBy.computeIfAbsent(ingredientItem, key -> new ArrayList<>()).add(item);
                }
            }
        }

        Deque<SlimefunItem> pending = new ArrayDeque<>(uncraftable);

        while (!pending.isEmpty()) {
            for (SlimefunItem dependent : usedBy.getOrDefault(pending.poll(), Collections.emptyList())) {
                if (uncraftable.add(dependent)) {
                    pending.add(dependent);
                }
            }
        }

        return uncraftable;
    }

    /**
     * Whether an item of this {@link RecipeType} is made from its recipe, rather than found in the world, where
     * its recipe only describes how.
     *
     * @implNote A {@link RecipeType#MULTIBLOCK} recipe is the structure, which is built from blocks, not items.
     */
    private static boolean isCrafted(@Nonnull RecipeType recipeType) {
        return !recipeType.equals(RecipeType.NULL)
            && !recipeType.equals(RecipeType.MULTIBLOCK)
            && !recipeType.equals(RecipeType.MOB_DROP)
            && !recipeType.equals(RecipeType.BARTER_DROP)
            && !recipeType.equals(RecipeType.INTERACT)
            && !recipeType.equals(RecipeType.GOLD_PAN)
            && !recipeType.equals(RecipeType.GEO_MINER);
    }
}
