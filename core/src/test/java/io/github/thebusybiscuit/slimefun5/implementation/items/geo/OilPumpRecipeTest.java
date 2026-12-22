package io.github.thebusybiscuit.slimefun5.implementation.items.geo;

import java.util.stream.IntStream;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;
import org.mockito.Mockito;

import io.github.thebusybiscuit.slimefun5.api.geo.GEOResource;
import io.github.thebusybiscuit.slimefun5.api.items.ItemGroup;
import io.github.thebusybiscuit.slimefun5.api.items.SlimefunItemStack;
import io.github.thebusybiscuit.slimefun5.api.recipes.RecipeType;
import io.github.thebusybiscuit.slimefun5.implementation.Slimefun;
import io.github.thebusybiscuit.slimefun5.implementation.SlimefunItems;
import io.github.thebusybiscuit.slimefun5.libraries.keys.NamespacedKey;
import io.github.thebusybiscuit.slimefun5.utils.SlimefunUtils;

import me.mrCookieSlime.Slimefun.Objects.SlimefunItem.abstractItems.MachineRecipe;
import me.mrCookieSlime.Slimefun.api.inventory.BlockMenu;
import me.mrCookieSlime.Slimefun.api.inventory.BlockMenuPreset;

class OilPumpRecipeTest {

    private ServerMock server;

    @BeforeEach
    void setUp() {
        server = MockBukkit.mock();
        MockBukkit.load(Slimefun.class);
    }

    @AfterEach
    void tearDown() {
        MockBukkit.unmock();
    }

    @Test
    void bucketsAPumpWithoutOilCannotPassOnStayWhereTheyAre() {
        OilPump pump = pump("DRY_OIL_PUMP");
        BlockMenu menu = menuWith(pump, 16, 16);
        menu.replaceExistingItem(pump.getOutputSlots()[0], new SlimefunItemStack(SlimefunItems.OIL_BUCKET, 3).item());
        menu.replaceExistingItem(pump.getOutputSlots()[1], new ItemStack(Material.BUCKET, 10));

        for (int call = 0; call < 4; call++) {
            Assertions.assertNull(pump.findNextRecipe(menu));
        }

        Assertions.assertEquals(42, bucketsIn(menu, pump));
        Assertions.assertEquals(16, menu.getItemInSlot(pump.getOutputSlots()[1]).getAmount());
    }

    @Test
    void aPumpWithoutOilPassesOnAStackOfBuckets() {
        OilPump pump = pump("EMPTY_OIL_PUMP");
        BlockMenu menu = menuWith(pump, 16);

        Assertions.assertNull(pump.findNextRecipe(menu));

        Assertions.assertNull(menu.getItemInSlot(pump.getInputSlots()[0]));
        Assertions.assertEquals(16, menu.getItemInSlot(pump.getOutputSlots()[0]).getAmount());
    }

    /** @implNote The real resource reads its biome file, which the test classpath cannot load. */
    private static void registerOil() {
        GEOResource oil = Mockito.mock(GEOResource.class);
        Mockito.when(oil.getKey()).thenReturn(new NamespacedKey(Slimefun.instance(), "oil"));
        Slimefun.getRegistry().getGEOResources().put(oil.getKey(), oil);
    }

    private OilPump pump(String id) {
        registerOil();
        ItemGroup itemGroup = new ItemGroup(new NamespacedKey(Slimefun.instance(), "oil_pump_buckets"), new ItemStack(Material.STONE));
        OilPump pump = new OilPump(itemGroup, new SlimefunItemStack(id, Material.FURNACE), RecipeType.NULL, new ItemStack[9]);
        pump.setCapacity(256).setEnergyConsumption(15).setProcessingSpeed(1).register(Slimefun.instance());
        return pump;
    }

    private BlockMenu menuWith(OilPump pump, int... bucketStacks) {
        BlockMenu menu = new BlockMenu(BlockMenuPreset.getPreset(pump.getId()), new Location(server.addSimpleWorld("oil-pump"), 0, 65, 0));
        for (int index = 0; index < bucketStacks.length; index++) {
            menu.replaceExistingItem(pump.getInputSlots()[index], new ItemStack(Material.BUCKET, bucketStacks[index]));
        }
        return menu;
    }

    private static int bucketsIn(BlockMenu menu, OilPump pump) {
        return IntStream.concat(IntStream.of(pump.getInputSlots()), IntStream.of(pump.getOutputSlots())).mapToObj(menu::getItemInSlot).filter(item -> item != null && item.getType() == Material.BUCKET).mapToInt(ItemStack::getAmount).sum();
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
