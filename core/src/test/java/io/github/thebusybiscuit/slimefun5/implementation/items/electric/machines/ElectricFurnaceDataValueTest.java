package io.github.thebusybiscuit.slimefun5.implementation.items.electric.machines;

import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.FurnaceRecipe;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.RecipeChoice;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;

import io.github.thebusybiscuit.slimefun5.api.MinecraftVersion;
import io.github.thebusybiscuit.slimefun5.api.items.ItemGroup;
import io.github.thebusybiscuit.slimefun5.api.items.SlimefunItemStack;
import io.github.thebusybiscuit.slimefun5.api.recipes.RecipeType;
import io.github.thebusybiscuit.slimefun5.implementation.Slimefun;
import io.github.thebusybiscuit.slimefun5.utils.SlimefunUtils;
import io.github.thebusybiscuit.slimefun5.utils.compatibility.DataValues;
import io.github.thebusybiscuit.slimefun5.utils.compatibility.LegacyDataValueStack;
import io.github.thebusybiscuit.slimefun5.utils.compatibility.SimulatedVersion;

import me.mrCookieSlime.Slimefun.Objects.SlimefunItem.abstractItems.MachineRecipe;

class ElectricFurnaceDataValueTest {

    @BeforeEach
    void setUp() throws ReflectiveOperationException {
        MockBukkit.mock();
        MockBukkit.load(Slimefun.class);
        SimulatedVersion.set(MinecraftVersion.MINECRAFT_1_8);
    }

    @AfterEach
    void tearDown() {
        MockBukkit.unmock();
    }

    @Test
    void salmonSmeltsBySalmonsRecipeBelow113() {
        ElectricFurnace furnace = furnace("FURNACE_FISH");
        furnace.registerSmelting(legacyRecipe("cod", new LegacyDataValueStack(Material.COD, 0, 1), Material.COOKED_COD));
        furnace.registerSmelting(legacyRecipe("salmon", new LegacyDataValueStack(Material.COD, 1, 1), Material.COOKED_SALMON));
        ItemStack salmon = new LegacyDataValueStack(Material.COD, 1, 1);

        Assertions.assertEquals(Material.COOKED_SALMON, outputFor(furnace, salmon));
    }

    @Test
    void aNonOakLogSmeltsByTheWildcardRecipeBelow113() {
        ElectricFurnace furnace = furnace("FURNACE_LOG");
        furnace.registerSmelting(legacyRecipe("log", new LegacyDataValueStack(Material.OAK_LOG, DataValues.ANY, 1), Material.CHARCOAL));

        Assertions.assertEquals(Material.CHARCOAL, outputFor(furnace, new LegacyDataValueStack(Material.OAK_LOG, 2, 1)));
    }

    private static Material outputFor(ElectricFurnace furnace, ItemStack input) {
        for (MachineRecipe recipe : furnace.getMachineRecipes()) {
            if (SlimefunUtils.isItemSimilar(input, recipe.getInput()[0], true)) {
                return recipe.getOutput()[0].getType();
            }
        }

        return null;
    }

    /**
     * A furnace recipe as 1.8 to 1.12 hand it over: no input choice, one input stack carrying its data value.
     */
    private static FurnaceRecipe legacyRecipe(String key, ItemStack input, Material result) {
        return new FurnaceRecipe(new NamespacedKey("test", key), new ItemStack(result), input.getType(), 0, 200) {

            @Override
            public ItemStack getInput() {
                return input;
            }

            @Override
            public RecipeChoice getInputChoice() {
                return null;
            }
        };
    }

    private static ElectricFurnace furnace(String id) {
        ItemGroup itemGroup = new ItemGroup(new io.github.thebusybiscuit.slimefun5.libraries.keys.NamespacedKey(Slimefun.instance(), id.toLowerCase()), new ItemStack(Material.IRON_BLOCK));
        return new ElectricFurnace(itemGroup, new SlimefunItemStack(id, Material.FURNACE), RecipeType.NULL, new ItemStack[9]);
    }
}
