package me.mrCookieSlime.Slimefun.Objects.SlimefunItem.abstractItems;

import java.util.Locale;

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

import io.github.thebusybiscuit.slimefun5.api.MinecraftVersion;
import io.github.thebusybiscuit.slimefun5.api.items.ItemGroup;
import io.github.thebusybiscuit.slimefun5.api.items.SlimefunItemStack;
import io.github.thebusybiscuit.slimefun5.api.recipes.RecipeType;
import io.github.thebusybiscuit.slimefun5.implementation.Slimefun;
import io.github.thebusybiscuit.slimefun5.libraries.keys.NamespacedKey;
import io.github.thebusybiscuit.slimefun5.utils.compatibility.LegacyDataValueStack;
import io.github.thebusybiscuit.slimefun5.utils.compatibility.SimulatedVersion;

import me.mrCookieSlime.Slimefun.api.inventory.BlockMenu;
import me.mrCookieSlime.Slimefun.api.inventory.BlockMenuPreset;

class AContainerRecipePrecedenceTest {

    private static final int FIRST_INPUT = 19;
    private static final int SECOND_INPUT = 20;

    private World world;

    @BeforeEach
    void setUp() {
        ServerMock server = MockBukkit.mock();
        MockBukkit.load(Slimefun.class);
        Slimefun.getRegistry().getMenuPresets().clear();
        world = server.addSimpleWorld("precedence");
    }

    @AfterEach
    void tearDown() {
        MockBukkit.unmock();
    }

    @Test
    void theRecipeNeedingMoreOfASharedInputWinsWhenThereIsEnough() {
        AContainer machine = machine("PRECEDENCE_ENOUGH");
        machine.registerRecipe(1, new ItemStack(Material.COBBLESTONE), new ItemStack(Material.GRAVEL));
        machine.registerRecipe(1, new ItemStack(Material.COBBLESTONE, 8), new ItemStack(Material.SAND));
        BlockMenu menu = menu(machine);
        menu.replaceExistingItem(FIRST_INPUT, new ItemStack(Material.COBBLESTONE, 8));

        Assertions.assertEquals(Material.SAND, outputOf(machine.findNextRecipe(menu)));
        Assertions.assertNull(menu.getItemInSlot(FIRST_INPUT));
    }

    @Test
    void theSmallerRecipeRunsWhenTheLargerOneLacksItems() {
        AContainer machine = machine("PRECEDENCE_SHORT");
        machine.registerRecipe(1, new ItemStack(Material.COBBLESTONE), new ItemStack(Material.GRAVEL));
        machine.registerRecipe(1, new ItemStack(Material.COBBLESTONE, 8), new ItemStack(Material.SAND));
        BlockMenu menu = menu(machine);
        menu.replaceExistingItem(FIRST_INPUT, new ItemStack(Material.COBBLESTONE, 7));

        Assertions.assertEquals(Material.GRAVEL, outputOf(machine.findNextRecipe(menu)));
        Assertions.assertEquals(6, menu.getItemInSlot(FIRST_INPUT).getAmount());
    }

    @Test
    void theLargestOfAChainOfSharedInputsWins() {
        AContainer machine = machine("PRECEDENCE_CHAIN");
        machine.registerRecipe(1, new ItemStack(Material.COBBLESTONE), new ItemStack(Material.GRAVEL));
        machine.registerRecipe(1, new ItemStack(Material.COBBLESTONE, 4), new ItemStack(Material.STONE));
        machine.registerRecipe(1, new ItemStack(Material.COBBLESTONE, 8), new ItemStack(Material.SAND));
        BlockMenu menu = menu(machine);
        menu.replaceExistingItem(FIRST_INPUT, new ItemStack(Material.COBBLESTONE, 8));

        Assertions.assertEquals(Material.SAND, outputOf(machine.findNextRecipe(menu)));
    }

    @Test
    void registrationOrderStillDecidesBetweenRecipesWithoutASharedInput() {
        AContainer machine = machine("PRECEDENCE_UNSHARED");
        machine.registerRecipe(1, new ItemStack(Material.COBBLESTONE), new ItemStack(Material.GRAVEL));
        machine.registerRecipe(1, new ItemStack(Material.IRON_INGOT, 8), new ItemStack(Material.IRON_BLOCK));
        BlockMenu menu = menu(machine);
        menu.replaceExistingItem(FIRST_INPUT, new ItemStack(Material.COBBLESTONE, 8));
        menu.replaceExistingItem(SECOND_INPUT, new ItemStack(Material.IRON_INGOT, 8));

        Assertions.assertEquals(Material.GRAVEL, outputOf(machine.findNextRecipe(menu)));
    }

    @Test
    void registrationOrderStillDecidesBetweenRecipesNeedingEqualAmounts() {
        AContainer machine = machine("PRECEDENCE_EQUAL");
        machine.registerRecipe(1, new ItemStack(Material.COBBLESTONE, 2), new ItemStack(Material.GRAVEL));
        machine.registerRecipe(1, new ItemStack(Material.COBBLESTONE, 2), new ItemStack(Material.SAND));
        BlockMenu menu = menu(machine);
        menu.replaceExistingItem(FIRST_INPUT, new ItemStack(Material.COBBLESTONE, 8));

        Assertions.assertEquals(Material.GRAVEL, outputOf(machine.findNextRecipe(menu)));
    }

    @Test
    void aVariantInputRunsItsOwnRecipeBelow113() throws ReflectiveOperationException {
        SimulatedVersion.set(MinecraftVersion.MINECRAFT_1_8);
        AContainer machine = machine("PRECEDENCE_VARIANT");
        machine.registerRecipe(1, new ItemStack(Material.SAND, 4), new ItemStack(Material.SANDSTONE));
        machine.registerRecipe(1, variant(Material.SAND, 1, 4), new ItemStack(Material.RED_SANDSTONE));
        BlockMenu menu = menu(machine);
        menu.replaceExistingItem(FIRST_INPUT, variant(Material.SAND, 1, 4));

        Assertions.assertEquals(Material.RED_SANDSTONE, outputOf(machine.findNextRecipe(menu)));
    }

    private static ItemStack variant(Material material, int dataValue, int amount) {
        return new LegacyDataValueStack(material, dataValue, amount);
    }

    private BlockMenu menu(AContainer machine) {
        return new BlockMenu(BlockMenuPreset.getPreset(machine.getId()), new Location(world, 0, 64, 0));
    }

    private static Material outputOf(MachineRecipe recipe) {
        Assertions.assertNotNull(recipe, "no recipe was chosen");
        return recipe.getOutput()[0].getType();
    }

    private static AContainer machine(String id) {
        Slimefun plugin = Slimefun.instance();
        ItemGroup itemGroup = new ItemGroup(new NamespacedKey(plugin, id.toLowerCase(Locale.ROOT)), new ItemStack(Material.IRON_BLOCK));
        AContainer machine = new AContainer(itemGroup, new SlimefunItemStack(id, Material.IRON_BLOCK), RecipeType.NULL, new ItemStack[9]) {

            @Override
            public ItemStack getProgressBar() {
                return new ItemStack(Material.FLINT_AND_STEEL);
            }

            @Override
            public String getMachineIdentifier() {
                return id;
            }

            @Override
            protected void registerDefaultRecipes() {}
        };
        machine.setCapacity(100).setEnergyConsumption(1).setProcessingSpeed(1);
        machine.register(plugin);
        return machine;
    }
}
