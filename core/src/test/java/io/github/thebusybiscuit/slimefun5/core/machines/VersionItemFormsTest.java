package io.github.thebusybiscuit.slimefun5.core.machines;

import java.util.Locale;

import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;

import com.cryptomorin.xseries.XMaterial;

import io.github.thebusybiscuit.slimefun5.api.items.ItemGroup;
import io.github.thebusybiscuit.slimefun5.api.items.SlimefunItemStack;
import io.github.thebusybiscuit.slimefun5.api.recipes.RecipeType;
import io.github.thebusybiscuit.slimefun5.implementation.Slimefun;
import io.github.thebusybiscuit.slimefun5.libraries.keys.NamespacedKey;
import io.github.thebusybiscuit.slimefun5.utils.compatibility.MaterialCompat;
import io.github.thebusybiscuit.slimefun5.utils.compatibility.StandIns;

import me.mrCookieSlime.Slimefun.Objects.SlimefunItem.abstractItems.AContainer;
import me.mrCookieSlime.Slimefun.Objects.SlimefunItem.abstractItems.AGenerator;
import me.mrCookieSlime.Slimefun.Objects.SlimefunItem.abstractItems.MachineFuel;

class VersionItemFormsTest {

    @BeforeEach
    void setUp() {
        MockBukkit.mock();
        MockBukkit.load(Slimefun.class);
        Slimefun.getRegistry().getMenuPresets().clear();
    }

    @AfterEach
    void tearDown() {
        MockBukkit.unmock();
    }

    @Test
    void aMaterialTheVersionHasIsNoStandIn() {
        Assertions.assertFalse(MaterialCompat.isStandIn(MaterialCompat.stack(XMaterial.PAPER, 2)));
        Assertions.assertTrue(MaterialCompat.isStandIn(StandIns.of(XMaterial.SWEET_BERRIES, 1)));
    }

    @Test
    void aStandInShowsTheSubstituteOrPaper() {
        Assertions.assertEquals(Material.DIAMOND, StandIns.of(XMaterial.NETHERITE_INGOT, 9).getType());
        Assertions.assertEquals(9, StandIns.of(XMaterial.NETHERITE_INGOT, 9).getAmount());
        Assertions.assertEquals(Material.PAPER, StandIns.of(XMaterial.SWEET_BERRIES, 1).getType());
    }

    @Test
    void aRecipeWithAStandInInputIsNotRegistered() {
        AContainer machine = machine("STAND_IN_INPUT");
        machine.registerRecipe(1, new ItemStack[] { new ItemStack(Material.IRON_INGOT), StandIns.of(XMaterial.SWEET_BERRIES, 1) }, new ItemStack[] { new ItemStack(Material.APPLE) });

        Assertions.assertTrue(machine.getMachineRecipes().isEmpty());
    }

    @Test
    void aRecipeWithAStandInOutputIsNotRegistered() {
        AContainer machine = machine("STAND_IN_OUTPUT");
        machine.registerRecipe(1, StandIns.of(XMaterial.NETHERITE_INGOT, 9), StandIns.of(XMaterial.NETHERITE_BLOCK, 1));
        machine.registerRecipe(1, new ItemStack(Material.POTION), StandIns.of(XMaterial.LINGERING_POTION, 1));

        Assertions.assertTrue(machine.getMachineRecipes().isEmpty());
    }

    @Test
    void aRealPaperRecipeIsRegistered() {
        AContainer machine = machine("REAL_PAPER");
        machine.registerRecipe(1, new ItemStack(Material.PAPER), new ItemStack(Material.BOOK));
        machine.registerRecipe(1, new ItemStack(Material.SUGAR_CANE, 3), MaterialCompat.stack(XMaterial.PAPER, 3));

        Assertions.assertEquals(2, machine.getMachineRecipes().size());
    }

    @Test
    void aStandInFuelIsNotRegistered() {
        AGenerator generator = generator("STAND_IN_FUEL");
        generator.registerFuel(new MachineFuel(2, StandIns.of(XMaterial.DRIED_KELP, 1)));
        generator.registerFuel(new MachineFuel(2, new ItemStack(Material.LAVA_BUCKET), StandIns.of(XMaterial.SWEET_BERRIES, 1)));

        Assertions.assertTrue(generator.getFuelTypes().isEmpty());
    }

    @Test
    void aRealPaperFuelIsRegistered() {
        AGenerator generator = generator("REAL_PAPER_FUEL");
        generator.registerFuel(new MachineFuel(2, new ItemStack(Material.PAPER)));

        Assertions.assertEquals(1, generator.getFuelTypes().size());
    }

    @Test
    void anItemMaterialIsKeptAsItIs() {
        AContainer machine = machine("ITEM_KEPT");
        ItemStack input = new ItemStack(Material.OAK_DOOR, 2);
        machine.registerRecipe(1, input, new ItemStack(Material.STICK));

        Assertions.assertSame(input, machine.getMachineRecipes().get(0).getInput()[0]);
    }

    @Test
    void aSlimefunItemIsKeptAsItIs() {
        AContainer machine = machine("SLIMEFUN_KEPT");
        ItemStack input = new SlimefunItemStack("ITEM_FORM_PROBE", Material.IRON_INGOT).item();
        machine.registerRecipe(1, input, new ItemStack(Material.IRON_BLOCK));

        Assertions.assertSame(input, machine.getMachineRecipes().get(0).getInput()[0]);
    }

    private static ItemGroup itemGroup(String id) {
        return new ItemGroup(new NamespacedKey(Slimefun.instance(), id.toLowerCase(Locale.ROOT)), new ItemStack(Material.IRON_BLOCK));
    }

    private static AContainer machine(String id) {
        AContainer machine = new AContainer(itemGroup(id), new SlimefunItemStack(id, Material.IRON_BLOCK), RecipeType.NULL, new ItemStack[9]) {

            @Override
            public ItemStack getProgressBar() {
                return new ItemStack(Material.FLINT_AND_STEEL);
            }

            @Override
            public String getMachineIdentifier() {
                return id;
            }
        };
        machine.setCapacity(100).setEnergyConsumption(1).setProcessingSpeed(1);
        return machine;
    }

    private static AGenerator generator(String id) {
        return new AGenerator(itemGroup(id), new SlimefunItemStack(id, Material.IRON_BLOCK), RecipeType.NULL, new ItemStack[9]) {

            @Override
            public ItemStack getProgressBar() {
                return new ItemStack(Material.FLINT_AND_STEEL);
            }

            @Override
            protected void registerDefaultFuelTypes() {}
        };
    }
}
