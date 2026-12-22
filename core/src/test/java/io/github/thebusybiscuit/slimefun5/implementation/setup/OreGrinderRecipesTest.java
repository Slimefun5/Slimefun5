package io.github.thebusybiscuit.slimefun5.implementation.setup;

import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;

import io.github.thebusybiscuit.slimefun5.api.items.ItemGroup;
import io.github.thebusybiscuit.slimefun5.api.recipes.RecipeType;
import io.github.thebusybiscuit.slimefun5.implementation.Slimefun;
import io.github.thebusybiscuit.slimefun5.implementation.SlimefunItems;
import io.github.thebusybiscuit.slimefun5.implementation.items.electric.machines.ElectricOreGrinder;
import io.github.thebusybiscuit.slimefun5.implementation.items.multiblocks.GrindStone;
import io.github.thebusybiscuit.slimefun5.libraries.keys.NamespacedKey;

import me.mrCookieSlime.Slimefun.Objects.SlimefunItem.abstractItems.MachineRecipe;

class OreGrinderRecipesTest {

    @BeforeEach
    void setUp() {
        MockBukkit.mock();
        MockBukkit.load(Slimefun.class);
        Slimefun.getCfg().setValue("URID.enable-tickers", true);
    }

    @AfterEach
    void tearDown() {
        MockBukkit.unmock();
    }

    @Test
    void theElectricGrinderNeedsEveryCellOfAGrindStoneRecipe() throws ReflectiveOperationException {
        ItemGroup itemGroup = new ItemGroup(new NamespacedKey(Slimefun.instance(), "ore_grinder_recipes"), new ItemStack(Material.STONE));
        GrindStone grindStone = new GrindStone(itemGroup, SlimefunItems.GRIND_STONE);
        grindStone.register(Slimefun.instance());
        ItemStack[] nine = new ItemStack[9];
        Arrays.fill(nine, new ItemStack(Material.YELLOW_TERRACOTTA));
        grindStone.addRecipe(nine, new ItemStack(Material.GLOWSTONE_DUST, 9));
        ElectricOreGrinder grinder = new ElectricOreGrinder(itemGroup, SlimefunItems.ELECTRIC_ORE_GRINDER, RecipeType.NULL, new ItemStack[9]);
        grinder.setCapacity(128).setEnergyConsumption(6).setProcessingSpeed(1).register(Slimefun.instance());

        Method load = PostSetup.class.getDeclaredMethod("loadOreGrinderRecipes");
        load.setAccessible(true);
        load.invoke(null);

        List<MachineRecipe> recipes = grinder.getMachineRecipes().stream().filter(recipe -> recipe.getOutput()[0].getType() == Material.GLOWSTONE_DUST).collect(Collectors.toList());
        Assertions.assertEquals(1, recipes.size());
        Assertions.assertArrayEquals(new ItemStack[] {new ItemStack(Material.YELLOW_TERRACOTTA, 9)}, recipes.get(0).getInput());
    }
}
