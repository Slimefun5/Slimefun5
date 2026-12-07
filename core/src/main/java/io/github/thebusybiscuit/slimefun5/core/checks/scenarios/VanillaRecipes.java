package io.github.thebusybiscuit.slimefun5.core.checks.scenarios;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.inventory.FurnaceRecipe;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.Recipe;
import org.bukkit.inventory.ShapedRecipe;
import org.bukkit.inventory.ShapelessRecipe;

import io.github.thebusybiscuit.slimefun5.api.MinecraftVersion;
import io.github.thebusybiscuit.slimefun5.api.items.SlimefunItem;
import io.github.thebusybiscuit.slimefun5.api.recipes.RecipeType;
import io.github.thebusybiscuit.slimefun5.core.checks.CheckStep;
import io.github.thebusybiscuit.slimefun5.core.checks.sandbox.Sandbox;
import io.github.thebusybiscuit.slimefun5.core.checks.sandbox.SandboxPlayer;
import io.github.thebusybiscuit.slimefun5.implementation.Slimefun;
import io.github.thebusybiscuit.slimefun5.utils.SlimefunUtils;

/**
 * Checks every item of a {@code minecraft:} type against the server's own recipe list. A crafting type needs a
 * shaped or shapeless recipe that yields the item's output from its declared ingredients, and the crafting table
 * must keep that result once every listener has prepared the craft. A furnace type needs a furnace recipe; a furnace
 * has no prepare event, so the list is the whole check for it.
 */
final class VanillaRecipes {

    private static final Set<String> CRAFTING_KEYS = new HashSet<>(Arrays.asList("shaped", "shapeless", "crafting"));
    private static final String FURNACE_KEY = "furnace";
    private static final int GRID_WIDTH = 3;

    private final Sandbox sandbox;
    private final CraftFindings findings;
    private final List<Recipe> serverRecipes = new ArrayList<>();
    private final boolean legacy = Slimefun.getMinecraftVersion().isBefore(MinecraftVersion.MINECRAFT_1_13);
    private SandboxPlayer crafter;
    private int crafted;

    VanillaRecipes(@Nonnull Sandbox sandbox, @Nonnull CraftFindings findings) {
        this.sandbox = sandbox;
        this.findings = findings;
    }

    /** How many items a server recipe yields, kept by the crafting table where there is one. */
    int crafted() {
        return crafted;
    }

    @Nonnull
    List<CheckStep> plan(@Nonnull Map<RecipeType, List<SlimefunItem>> types) {
        if (types.isEmpty()) {
            return Collections.emptyList();
        }
        List<CheckStep> planned = new ArrayList<>();
        planned.add(() -> {
            Bukkit.recipeIterator().forEachRemaining(serverRecipes::add);
            crafter = sandbox.join("vanilla_crafter", "en_us");
            return 0;
        });
        for (Map.Entry<RecipeType, List<SlimefunItem>> type : types.entrySet()) {
            planned.add(() -> {
                check(type.getKey(), type.getValue());
                return 0;
            });
        }
        planned.add(() -> {
            sandbox.quit(crafter);
            return 0;
        });
        return planned;
    }

    /**
     * @implNote On legacy versions {@code RecipeType(MinecraftRecipe)} turns a missing blasting, smoking, campfire or
     *           stonecutting constant into {@code minecraft:crafting}, so such an item is checked as a crafting
     *           recipe. Only SensibleToolbox uses {@code MinecraftRecipe} today, with shaped, shapeless and furnace.
     */
    private void check(RecipeType type, List<SlimefunItem> items) {
        String typeKey = type.getKey().toString();
        findings.describe(typeKey + ": matching the server's recipes");
        String key = type.getKey().getKey();
        if (CRAFTING_KEYS.contains(key)) {
            items.forEach(item -> checkCrafting(type, item));
        } else if (FURNACE_KEY.equals(key)) {
            items.forEach(item -> checkFurnace(type, item));
        } else {
            findings.report(typeKey, typeKey, items.size() + " items use this type, whose server recipes this check does not read");
        }
    }

    private void checkCrafting(RecipeType type, SlimefunItem item) {
        ItemStack[] matrix = matrixOf(item.getRecipe());
        ItemStack output = item.getRecipeOutput();
        Recipe recipe = findCraftingRecipe(matrix, output);
        if (recipe == null) {
            reportMissing(type, item, output);
            return;
        }
        ItemStack result = crafter.prepareCraft(matrix, recipe);
        if (result != null && isSameStack(result, output)) {
            crafted++;
        } else {
            findings.report(type.getKey().toString(), RecipeCraftCheck.subject(item, type), "the crafting table refuses it, leaving " + (result == null ? "nothing" : result.getAmount() + " " + CraftOutcome.itemName(result)));
        }
    }

    private void checkFurnace(RecipeType type, SlimefunItem item) {
        ItemStack[] ingredients = presentCells(item.getRecipe());
        ItemStack output = item.getRecipeOutput();
        for (Recipe recipe : serverRecipes) {
            if (recipe instanceof FurnaceRecipe && isSameStack(recipe.getResult(), output) && ingredients.length == 1 && isSameIngredient(ingredients[0], ((FurnaceRecipe) recipe).getInput(), legacy)) {
                crafted++;
                return;
            }
        }
        reportMissing(type, item, output);
    }

    private void reportMissing(RecipeType type, SlimefunItem item, ItemStack output) {
        findings.report(type.getKey().toString(), RecipeCraftCheck.subject(item, type), "no server recipe yields " + output.getAmount() + " " + CraftOutcome.itemName(output) + " from its declared ingredients");
    }

    @Nullable
    private Recipe findCraftingRecipe(ItemStack[] matrix, ItemStack output) {
        for (Recipe recipe : serverRecipes) {
            if (!isSameStack(recipe.getResult(), output)) {
                continue;
            }
            if (recipe instanceof ShapedRecipe && matchesShape(matrix, (ShapedRecipe) recipe)) {
                return recipe;
            }
            if (recipe instanceof ShapelessRecipe && matchesIngredients(presentCells(matrix), ((ShapelessRecipe) recipe).getIngredientList())) {
                return recipe;
            }
        }
        return null;
    }

    /**
     * Whether the declared grid holds the recipe's shape, wherever it sits in the grid and mirrored or not, as a
     * crafting table accepts it.
     */
    private boolean matchesShape(ItemStack[] matrix, ShapedRecipe recipe) {
        ItemStack[][] declared = trimmed(rowsOf(matrix));
        ItemStack[][] shape = trimmed(rowsOf(recipe));
        return sameCells(declared, shape, false) || sameCells(declared, shape, true);
    }

    private boolean sameCells(ItemStack[][] declared, ItemStack[][] shape, boolean mirrored) {
        if (declared.length != shape.length) {
            return false;
        }
        for (int row = 0; row < declared.length; row++) {
            int width = shape[row].length;
            if (declared[row].length != width) {
                return false;
            }
            for (int column = 0; column < width; column++) {
                ItemStack cell = shape[row][mirrored ? width - 1 - column : column];
                if (isPresent(declared[row][column]) != isPresent(cell) || (isPresent(cell) && !isSameIngredient(declared[row][column], cell, legacy))) {
                    return false;
                }
            }
        }
        return true;
    }

    /**
     * Whether both hold the same ingredients in any order.
     *
     * @implNote A wildcard is tried last, so it never takes a declared ingredient that an exact one would match.
     */
    private boolean matchesIngredients(ItemStack[] declared, List<ItemStack> ingredients) {
        List<ItemStack> unmatched = new ArrayList<>(Arrays.asList(presentCells(ingredients.toArray(new ItemStack[0]))));
        if (unmatched.size() != declared.length) {
            return false;
        }
        unmatched.sort(Comparator.comparing(VanillaRecipes::isWildcard));
        for (ItemStack ingredient : declared) {
            if (!removeMatching(unmatched, ingredient)) {
                return false;
            }
        }
        return true;
    }

    private boolean removeMatching(List<ItemStack> ingredients, ItemStack wanted) {
        for (Iterator<ItemStack> iterator = ingredients.iterator(); iterator.hasNext();) {
            if (isSameIngredient(wanted, iterator.next(), legacy)) {
                iterator.remove();
                return true;
            }
        }
        return false;
    }

    /**
     * Whether {@code declared} fits a recipe slot holding {@code ingredient}: the same material and, below 1.13, the
     * same durability, unless either side is the wildcard.
     */
    @SuppressWarnings("deprecation")
    static boolean isSameIngredient(@Nonnull ItemStack declared, @Nonnull ItemStack ingredient, boolean legacy) {
        if (declared.getType() != ingredient.getType()) {
            return false;
        }
        return !legacy || isWildcard(declared) || isWildcard(ingredient) || declared.getDurability() == ingredient.getDurability();
    }

    /** 1.8's recipes mark "any durability" with 32767, some later legacy versions with -1. */
    @SuppressWarnings("deprecation")
    private static boolean isWildcard(ItemStack ingredient) {
        return ingredient.getDurability() == Short.MAX_VALUE || ingredient.getDurability() == -1;
    }

    private static boolean isSameStack(@Nullable ItemStack stack, ItemStack output) {
        return stack != null && stack.getAmount() == output.getAmount() && SlimefunUtils.isItemSimilar(stack, output, true, false);
    }

    private static ItemStack[] matrixOf(ItemStack[] recipe) {
        ItemStack[] matrix = new ItemStack[GRID_WIDTH * GRID_WIDTH];
        for (int index = 0; index < matrix.length && index < recipe.length; index++) {
            matrix[index] = isPresent(recipe[index]) ? recipe[index].clone() : null;
        }
        return matrix;
    }

    private static ItemStack[][] rowsOf(ItemStack[] matrix) {
        ItemStack[][] rows = new ItemStack[GRID_WIDTH][GRID_WIDTH];
        for (int index = 0; index < matrix.length; index++) {
            rows[index / GRID_WIDTH][index % GRID_WIDTH] = matrix[index];
        }
        return rows;
    }

    private static ItemStack[][] rowsOf(ShapedRecipe recipe) {
        Map<Character, ItemStack> ingredients = recipe.getIngredientMap();
        String[] shape = recipe.getShape();
        ItemStack[][] rows = new ItemStack[GRID_WIDTH][GRID_WIDTH];
        for (int row = 0; row < shape.length && row < GRID_WIDTH; row++) {
            for (int column = 0; column < shape[row].length() && column < GRID_WIDTH; column++) {
                rows[row][column] = ingredients.get(shape[row].charAt(column));
            }
        }
        return rows;
    }

    /** The smallest block of rows and columns that holds every present cell. */
    private static ItemStack[][] trimmed(ItemStack[][] rows) {
        int top = GRID_WIDTH;
        int bottom = -1;
        int left = GRID_WIDTH;
        int right = -1;
        for (int row = 0; row < GRID_WIDTH; row++) {
            for (int column = 0; column < GRID_WIDTH; column++) {
                if (isPresent(rows[row][column])) {
                    top = Math.min(top, row);
                    bottom = Math.max(bottom, row);
                    left = Math.min(left, column);
                    right = Math.max(right, column);
                }
            }
        }
        ItemStack[][] trimmed = new ItemStack[Math.max(0, bottom - top + 1)][];
        for (int row = 0; row < trimmed.length; row++) {
            trimmed[row] = Arrays.copyOfRange(rows[top + row], left, right + 1);
        }
        return trimmed;
    }

    private static ItemStack[] presentCells(ItemStack[] cells) {
        List<ItemStack> present = new ArrayList<>();
        for (ItemStack cell : cells) {
            if (isPresent(cell)) {
                present.add(cell);
            }
        }
        return present.toArray(new ItemStack[0]);
    }

    private static boolean isPresent(@Nullable ItemStack stack) {
        return stack != null && stack.getType() != Material.AIR;
    }
}
