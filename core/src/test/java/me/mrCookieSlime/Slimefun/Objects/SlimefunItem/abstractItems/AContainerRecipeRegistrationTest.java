package me.mrCookieSlime.Slimefun.Objects.SlimefunItem.abstractItems;

import java.util.Locale;
import java.util.Map;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;

import io.github.thebusybiscuit.slimefun5.api.items.ItemGroup;
import io.github.thebusybiscuit.slimefun5.api.items.SlimefunItemStack;
import io.github.thebusybiscuit.slimefun5.api.recipes.RecipeType;
import io.github.thebusybiscuit.slimefun5.implementation.Slimefun;
import io.github.thebusybiscuit.slimefun5.libraries.keys.NamespacedKey;

import me.mrCookieSlime.Slimefun.api.inventory.BlockMenu;
import me.mrCookieSlime.Slimefun.api.inventory.BlockMenuPreset;

class AContainerRecipeRegistrationTest {

    private static final int FIRST_INPUT = 19;

    private World world;

    @BeforeEach
    void setUp() {
        ServerMock server = MockBukkit.mock();
        MockBukkit.load(Slimefun.class);
        Slimefun.getRegistry().getMenuPresets().clear();
        world = server.addSimpleWorld("registration");
    }

    @AfterEach
    void tearDown() {
        MockBukkit.unmock();
    }

    @Test
    void aRecipeRegisteredWhileTheTickerSearchesDoesNotBreakTheSearch() {
        AContainer machine = registeringDuringSearch("REGISTER_DURING_SEARCH");
        machine.registerRecipe(1, new ItemStack(Material.COBBLESTONE), new ItemStack(Material.GRAVEL));
        machine.registerRecipe(1, new ItemStack(Material.SAND), new ItemStack(Material.GLASS));
        BlockMenu menu = menu(machine);
        menu.replaceExistingItem(FIRST_INPUT, new ItemStack(Material.SAND));

        MachineRecipe chosen = Assertions.assertDoesNotThrow(() -> machine.findNextRecipe(menu));

        Assertions.assertEquals(Material.GLASS, chosen.getOutput()[0].getType());
        Assertions.assertTrue(machine.getMachineRecipes().size() > 2);
    }

    @Test
    void aRecipeRegisteredWhileTheRecipesAreIteratedDoesNotThrow() {
        AContainer machine = machine("REGISTER_DURING_ITERATION");
        machine.registerRecipe(1, new ItemStack(Material.COBBLESTONE), new ItemStack(Material.GRAVEL));
        machine.registerRecipe(1, new ItemStack(Material.SAND), new ItemStack(Material.GLASS));

        Assertions.assertDoesNotThrow(() -> {
            for (MachineRecipe recipe : machine.getMachineRecipes()) {
                machine.registerRecipe(1, new ItemStack(Material.CLAY_BALL), new ItemStack(Material.BRICK));
            }
        });
        Assertions.assertEquals(4, machine.getMachineRecipes().size());
    }

    private BlockMenu menu(AContainer machine) {
        return new BlockMenu(BlockMenuPreset.getPreset(machine.getId()), new Location(world, 0, 64, 0));
    }

    private static AContainer registeringDuringSearch(String id) {
        return register(new TestMachine(id) {

            @Override
            protected Map<Integer, Integer> findConsumption(Map<Integer, ItemStack> inventory, MachineRecipe recipe) {
                registerRecipe(1, new ItemStack(Material.CLAY_BALL), new ItemStack(Material.BRICK));
                return super.findConsumption(inventory, recipe);
            }
        });
    }

    private static AContainer machine(String id) {
        return register(new TestMachine(id));
    }

    private static AContainer register(AContainer machine) {
        machine.setCapacity(100).setEnergyConsumption(1).setProcessingSpeed(1);
        machine.register(Slimefun.instance());
        return machine;
    }

    private static class TestMachine extends AContainer {

        private final String id;

        TestMachine(String id) {
            super(new ItemGroup(new NamespacedKey(Slimefun.instance(), id.toLowerCase(Locale.ROOT)), new ItemStack(Material.IRON_BLOCK)), new SlimefunItemStack(id, Material.IRON_BLOCK), RecipeType.NULL, new ItemStack[9]);
            this.id = id;
        }

        @Override
        public ItemStack getProgressBar() {
            return new ItemStack(Material.FLINT_AND_STEEL);
        }

        @Override
        public String getMachineIdentifier() {
            return id;
        }
    }
}
