package me.mrCookieSlime.Slimefun.Objects.SlimefunItem.abstractItems;

import java.lang.ref.WeakReference;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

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
import io.github.thebusybiscuit.slimefun5.implementation.items.electric.machines.ElectricSmeltery;
import io.github.thebusybiscuit.slimefun5.libraries.keys.NamespacedKey;

import me.mrCookieSlime.Slimefun.api.inventory.BlockMenu;
import me.mrCookieSlime.Slimefun.api.inventory.BlockMenuPreset;

class ElectricSmelteryIngredientTotalsTest {

    private static final int FIRST_INPUT = 10;
    private static final int SECOND_INPUT = 11;
    private static final int THIRD_INPUT = 19;

    private World world;

    @BeforeEach
    void setUp() {
        ServerMock server = MockBukkit.mock();
        MockBukkit.load(Slimefun.class);
        Slimefun.getRegistry().getMenuPresets().clear();
        world = server.addSimpleWorld("smeltery");
    }

    @AfterEach
    void tearDown() {
        MockBukkit.unmock();
    }

    @Test
    void twoSugarStackedInOneSlotRunAndAreBothConsumed() {
        AContainer smeltery = smelteryWithCaramel("TOTALS_STACKED");
        BlockMenu menu = menu(smeltery);
        menu.replaceExistingItem(FIRST_INPUT, new ItemStack(Material.SUGAR, 2));

        Assertions.assertEquals(Material.BRICK, outputOf(smeltery.findNextRecipe(menu)));
        Assertions.assertNull(menu.getItemInSlot(FIRST_INPUT));
    }

    @Test
    void sugarSplitAcrossTwoSlotsRunsAndEmptiesBoth() {
        AContainer smeltery = smelteryWithCaramel("TOTALS_SPLIT");
        BlockMenu menu = menu(smeltery);
        menu.replaceExistingItem(FIRST_INPUT, new ItemStack(Material.SUGAR));
        menu.replaceExistingItem(SECOND_INPUT, new ItemStack(Material.SUGAR));

        Assertions.assertEquals(Material.BRICK, outputOf(smeltery.findNextRecipe(menu)));
        Assertions.assertNull(menu.getItemInSlot(FIRST_INPUT));
        Assertions.assertNull(menu.getItemInSlot(SECOND_INPUT));
    }

    @Test
    void onlyTheRecipeTotalIsTakenFromASurplus() {
        AContainer smeltery = smelteryWithCaramel("TOTALS_SURPLUS");
        BlockMenu menu = menu(smeltery);
        menu.replaceExistingItem(FIRST_INPUT, new ItemStack(Material.SUGAR, 5));

        Assertions.assertEquals(Material.BRICK, outputOf(smeltery.findNextRecipe(menu)));
        Assertions.assertEquals(3, menu.getItemInSlot(FIRST_INPUT).getAmount());
    }

    @Test
    void theTotalIsTakenAcrossSlotsWithoutOverConsuming() {
        AContainer smeltery = smelteryWithCaramel("TOTALS_ACROSS");
        BlockMenu menu = menu(smeltery);
        menu.replaceExistingItem(FIRST_INPUT, new ItemStack(Material.SUGAR, 1));
        menu.replaceExistingItem(SECOND_INPUT, new ItemStack(Material.SUGAR, 3));

        Assertions.assertEquals(Material.BRICK, outputOf(smeltery.findNextRecipe(menu)));
        Assertions.assertEquals(2, totalOf(menu, Material.SUGAR));
    }

    @Test
    void tooFewInTotalStartsNothingAndTakesNothing() {
        AContainer smeltery = smelteryWithCaramel("TOTALS_SHORT");
        BlockMenu menu = menu(smeltery);
        menu.replaceExistingItem(FIRST_INPUT, new ItemStack(Material.SUGAR));

        Assertions.assertNull(smeltery.findNextRecipe(menu));
        Assertions.assertEquals(1, menu.getItemInSlot(FIRST_INPUT).getAmount());
    }

    @Test
    void aRecipeOfSeveralIngredientsTakesEachTotal() {
        AContainer smeltery = smeltery("TOTALS_MIXED");
        smeltery.registerRecipe(1, new ItemStack[] {
                new ItemStack(Material.IRON_INGOT), new ItemStack(Material.GOLD_INGOT), new ItemStack(Material.IRON_INGOT),
                new ItemStack(Material.REDSTONE), new ItemStack(Material.GOLD_INGOT), new ItemStack(Material.IRON_INGOT)
        }, new ItemStack[] { new ItemStack(Material.DIAMOND) });
        BlockMenu menu = menu(smeltery);
        menu.replaceExistingItem(FIRST_INPUT, new ItemStack(Material.IRON_INGOT, 4));
        menu.replaceExistingItem(SECOND_INPUT, new ItemStack(Material.GOLD_INGOT, 2));
        menu.replaceExistingItem(THIRD_INPUT, new ItemStack(Material.REDSTONE, 1));

        Assertions.assertEquals(Material.DIAMOND, outputOf(smeltery.findNextRecipe(menu)));
        Assertions.assertEquals(1, totalOf(menu, Material.IRON_INGOT));
        Assertions.assertEquals(0, totalOf(menu, Material.GOLD_INGOT));
        Assertions.assertEquals(0, totalOf(menu, Material.REDSTONE));
    }

    @Test
    void theRecipeNeedingMoreOfASharedIngredientInTotalWins() {
        AContainer smeltery = smeltery("TOTALS_PRECEDENCE");
        smeltery.registerRecipe(1, new ItemStack(Material.SUGAR), new ItemStack(Material.PAPER));
        smeltery.registerRecipe(1, new ItemStack[] { new ItemStack(Material.SUGAR), new ItemStack(Material.SUGAR) }, new ItemStack[] { new ItemStack(Material.BRICK) });
        BlockMenu menu = menu(smeltery);
        menu.replaceExistingItem(FIRST_INPUT, new ItemStack(Material.SUGAR, 2));

        Assertions.assertEquals(Material.BRICK, outputOf(smeltery.findNextRecipe(menu)));
        Assertions.assertNull(menu.getItemInSlot(FIRST_INPUT));
    }

    @Test
    void aRecipeWithMoreDistinctIngredientsThanInputSlotsIsNotRegistered() {
        AContainer smeltery = smeltery("TOTALS_TOO_MANY");
        smeltery.registerRecipe(1, distinct(7), new ItemStack[] { new ItemStack(Material.DIAMOND) });

        Assertions.assertTrue(smeltery.getMachineRecipes().isEmpty());
        Assertions.assertTrue(smeltery.getDisplayRecipes().isEmpty());
    }

    @Test
    void aRecipeWithAsManyDistinctIngredientsAsInputSlotsIsRegistered() {
        AContainer smeltery = smeltery("TOTALS_EXACT");
        smeltery.registerRecipe(1, distinct(6), new ItemStack[] { new ItemStack(Material.DIAMOND) });

        Assertions.assertEquals(1, smeltery.getMachineRecipes().size());
    }

    @Test
    void aNineCellRecipeOfFourDistinctIngredientsIsRegistered() {
        AContainer smeltery = smeltery("TOTALS_NINE_CELLS");
        ItemStack stone = new ItemStack(Material.STONE);
        ItemStack iron = new ItemStack(Material.IRON_INGOT);
        ItemStack bars = new ItemStack(Material.OBSIDIAN);
        ItemStack core = new ItemStack(Material.DIAMOND_BLOCK);
        smeltery.registerRecipe(1, new ItemStack[] { stone, iron, stone, bars, core, bars, stone, iron, stone }, new ItemStack[] { new ItemStack(Material.DIAMOND) });

        Assertions.assertEquals(1, smeltery.getMachineRecipes().size());
    }

    @Test
    void aRecipesTotalsAreComputedOnce() {
        AContainer smeltery = smelteryWithCaramel("TOTALS_CACHED");
        MachineRecipe caramel = smeltery.getMachineRecipes().get(0);

        Assertions.assertSame(smeltery.getIngredients(caramel), smeltery.getIngredients(caramel));
    }

    @Test
    void aRecipeWhoseInputIsEditedInPlaceIsTotalledAfresh() {
        AContainer smeltery = smelteryWithCaramel("TOTALS_EDITED");
        MachineRecipe caramel = smeltery.getMachineRecipes().get(0);
        smeltery.getIngredients(caramel);

        caramel.getInput()[1] = new ItemStack(Material.REDSTONE);
        List<ItemStack> totals = smeltery.getIngredients(caramel);

        Assertions.assertEquals(2, totals.size());
        Assertions.assertEquals(1, totals.get(0).getAmount());
        Assertions.assertEquals(Material.REDSTONE, totals.get(1).getType());
    }

    @Test
    void aRemovedRecipeIsNotKeptByTheTotals() throws InterruptedException {
        AContainer smeltery = smelteryWithCaramel("TOTALS_REMOVED");
        WeakReference<MachineRecipe> removed = new WeakReference<>(smeltery.getMachineRecipes().get(0));
        smeltery.getIngredients(removed.get());

        smeltery.getMachineRecipes().clear();

        for (int attempt = 0; attempt < 50 && removed.get() != null; attempt++) {
            System.gc();
            Thread.sleep(20);
        }

        Assertions.assertNull(removed.get(), "the totals cache still holds a removed recipe");
    }

    @Test
    void aRecipeAddedStraightToTheListIsTotalledAndRuns() {
        AContainer smeltery = smeltery("TOTALS_ADDED_DIRECTLY");
        smeltery.getMachineRecipes().add(new MachineRecipe(1, new ItemStack[] { new ItemStack(Material.SUGAR), new ItemStack(Material.SUGAR) }, new ItemStack[] { new ItemStack(Material.BRICK) }));
        BlockMenu menu = menu(smeltery);
        menu.replaceExistingItem(FIRST_INPUT, new ItemStack(Material.SUGAR, 2));

        Assertions.assertEquals(Material.BRICK, outputOf(smeltery.findNextRecipe(menu)));
        Assertions.assertNull(menu.getItemInSlot(FIRST_INPUT));
    }

    @Test
    void emptyInputSlotsSearchNoRecipe() {
        AtomicInteger searches = new AtomicInteger();
        AContainer smeltery = register(new ElectricSmeltery(itemGroup("TOTALS_IDLE"), new SlimefunItemStack("TOTALS_IDLE", Material.FURNACE), RecipeType.NULL, new ItemStack[9]) {

            @Override
            protected Map<Integer, Integer> findConsumption(Map<Integer, ItemStack> inventory, MachineRecipe recipe) {
                searches.incrementAndGet();
                return super.findConsumption(inventory, recipe);
            }
        });
        smeltery.registerRecipe(1, new ItemStack(Material.SUGAR), new ItemStack(Material.PAPER));

        Assertions.assertNull(smeltery.findNextRecipe(menu(smeltery)));
        Assertions.assertEquals(0, searches.get());
    }

    private static ItemStack[] distinct(int count) {
        Material[] materials = { Material.IRON_INGOT, Material.GOLD_INGOT, Material.REDSTONE, Material.COAL, Material.SAND, Material.GRAVEL, Material.CLAY_BALL };
        ItemStack[] inputs = new ItemStack[count];

        for (int index = 0; index < count; index++) {
            inputs[index] = new ItemStack(materials[index]);
        }

        return inputs;
    }

    private static int totalOf(BlockMenu menu, Material material) {
        int total = 0;

        for (int slot : new int[] { 10, 11, 19, 20, 28, 29 }) {
            ItemStack stack = menu.getItemInSlot(slot);

            if (stack != null && stack.getType() == material) {
                total += stack.getAmount();
            }
        }

        return total;
    }

    private BlockMenu menu(AContainer machine) {
        return new BlockMenu(BlockMenuPreset.getPreset(machine.getId()), new Location(world, 0, 64, 0));
    }

    private static Material outputOf(MachineRecipe recipe) {
        Assertions.assertNotNull(recipe, "no recipe was chosen");
        return recipe.getOutput()[0].getType();
    }

    private static AContainer smelteryWithCaramel(String id) {
        AContainer smeltery = smeltery(id);
        smeltery.registerRecipe(1, new ItemStack[] { new ItemStack(Material.SUGAR), new ItemStack(Material.SUGAR) }, new ItemStack[] { new ItemStack(Material.BRICK) });
        return smeltery;
    }

    private static AContainer smeltery(String id) {
        return register(new ElectricSmeltery(itemGroup(id), new SlimefunItemStack(id, Material.FURNACE), RecipeType.NULL, new ItemStack[9]));
    }

    private static ItemGroup itemGroup(String id) {
        return new ItemGroup(new NamespacedKey(Slimefun.instance(), id.toLowerCase(Locale.ROOT)), new ItemStack(Material.FURNACE));
    }

    private static AContainer register(AContainer smeltery) {
        smeltery.setCapacity(100).setEnergyConsumption(1).setProcessingSpeed(1);
        smeltery.register(Slimefun.instance());
        return smeltery;
    }
}
