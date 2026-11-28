package io.github.thebusybiscuit.slimefun5.implementation.items.electric.machines;

import java.util.Collections;
import java.util.Iterator;
import java.util.List;

import javax.annotation.Nonnull;
import javax.annotation.ParametersAreNonnullByDefault;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.block.Furnace;
import org.bukkit.inventory.FurnaceRecipe;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.Recipe;
import org.bukkit.inventory.RecipeChoice.MaterialChoice;

import io.github.thebusybiscuit.slimefun5.api.items.ItemGroup;
import io.github.thebusybiscuit.slimefun5.api.items.SlimefunItemStack;
import io.github.thebusybiscuit.slimefun5.api.recipes.RecipeType;
import io.github.thebusybiscuit.slimefun5.core.attributes.NotHopperable;
import io.github.thebusybiscuit.slimefun5.core.services.MinecraftRecipeService;
import io.github.thebusybiscuit.slimefun5.implementation.Slimefun;
import io.github.thebusybiscuit.slimefun5.utils.compatibility.ReflectionCompat;

import me.mrCookieSlime.Slimefun.Objects.SlimefunItem.abstractItems.AContainer;

/**
 * The {@link ElectricFurnace} is an electric version of the {@link Furnace}.
 * As the name would probably suggest.
 * 
 * @author TheBusyBiscuit
 *
 */
public class ElectricFurnace extends AContainer implements NotHopperable {

    @ParametersAreNonnullByDefault
    public ElectricFurnace(ItemGroup itemGroup, SlimefunItemStack item, RecipeType recipeType, ItemStack[] recipe) {
        super(itemGroup, item, recipeType, recipe);
    }

    @Override
    public void registerDefaultRecipes() {
        if (!MinecraftRecipeService.canSnapshot()) {
            Iterator<Recipe> recipes = Bukkit.recipeIterator();
            while (recipes.hasNext()) {
                Recipe recipe = recipes.next();
                if (recipe instanceof FurnaceRecipe) {
                    registerSmelting((FurnaceRecipe) recipe);
                }
            }
            return;
        }

        Slimefun.getMinecraftRecipeService().subscribe(snapshot -> {
            for (FurnaceRecipe recipe : snapshot.getRecipes(FurnaceRecipe.class)) {
                registerSmelting(recipe);
            }
        });
    }

    private void registerSmelting(@Nonnull FurnaceRecipe recipe) {
        for (Material input : inputsOf(recipe)) {
            registerRecipe(4, new ItemStack[] { new ItemStack(input) }, new ItemStack[] { recipe.getResult() });
        }
    }

    /** Recipe choices are 1.13+; before them a furnace recipe has one input, and none were read there at all. */
    @Nonnull
    private static List<Material> inputsOf(@Nonnull FurnaceRecipe recipe) {
        Object choice = ReflectionCompat.invoke(recipe, "getInputChoice");

        if (choice instanceof MaterialChoice) {
            return ((MaterialChoice) choice).getChoices();
        }

        return choice == null && recipe.getInput() != null ? Collections.singletonList(recipe.getInput().getType()) : Collections.<Material>emptyList();
    }

    @Override
    public String getMachineIdentifier() {
        return "ELECTRIC_FURNACE";
    }

    @Override
    public ItemStack getProgressBar() {
        return new ItemStack(Material.FLINT_AND_STEEL);
    }

}

