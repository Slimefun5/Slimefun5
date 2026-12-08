package io.github.thebusybiscuit.slimefun5.implementation.items.geo;

import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;

import io.github.thebusybiscuit.slimefun5.api.items.ItemGroup;
import io.github.thebusybiscuit.slimefun5.api.items.SlimefunItemStack;
import io.github.thebusybiscuit.slimefun5.api.recipes.RecipeType;
import io.github.thebusybiscuit.slimefun5.implementation.Slimefun;
import io.github.thebusybiscuit.slimefun5.implementation.SlimefunItems;
import io.github.thebusybiscuit.slimefun5.libraries.keys.NamespacedKey;
import io.github.thebusybiscuit.slimefun5.utils.SlimefunUtils;

import me.mrCookieSlime.Slimefun.Objects.SlimefunItem.abstractItems.MachineRecipe;

class OilPumpRecipeTest {

    @BeforeEach
    void setUp() {
        MockBukkit.mock();
        MockBukkit.load(Slimefun.class);
    }

    @AfterEach
    void tearDown() {
        MockBukkit.unmock();
    }

    @Test
    void thePumpListsTheRecipeItPumpsBy() {
        ItemGroup itemGroup = new ItemGroup(new NamespacedKey(Slimefun.instance(), "oil_pump_recipe"), new ItemStack(Material.STONE));
        OilPump pump = new OilPump(itemGroup, new SlimefunItemStack("TEST_OIL_PUMP", Material.FURNACE), RecipeType.NULL, new ItemStack[9]);
        pump.setCapacity(256).setEnergyConsumption(15).setProcessingSpeed(1).register(Slimefun.instance());

        Assertions.assertTrue(pump.getMachineRecipes().stream().anyMatch(OilPumpRecipeTest::pumpsABucket), () -> pump.getMachineRecipes().toString());
    }

    private static boolean pumpsABucket(MachineRecipe recipe) {
        return recipe.getInput().length == 1 && recipe.getInput()[0].getType() == Material.BUCKET && recipe.getOutput().length == 1 && SlimefunUtils.isItemSimilar(recipe.getOutput()[0], SlimefunItems.OIL_BUCKET.item(), true);
    }
}
