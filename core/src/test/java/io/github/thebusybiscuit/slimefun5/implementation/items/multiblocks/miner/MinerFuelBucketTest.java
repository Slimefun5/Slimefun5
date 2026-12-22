package io.github.thebusybiscuit.slimefun5.implementation.items.multiblocks.miner;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.UUID;

import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.Chest;
import org.bukkit.entity.Item;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.world.WorldMock;

import io.github.thebusybiscuit.slimefun5.api.items.ItemGroup;
import io.github.thebusybiscuit.slimefun5.api.items.SlimefunItemStack;
import io.github.thebusybiscuit.slimefun5.implementation.Slimefun;
import io.github.thebusybiscuit.slimefun5.implementation.SlimefunItems;
import io.github.thebusybiscuit.slimefun5.libraries.keys.NamespacedKey;

class MinerFuelBucketTest {

    private WorldMock world;
    private Block chest;
    private Inventory chestInventory;
    private MiningTask task;

    @BeforeEach
    void setUp() throws ReflectiveOperationException {
        world = MockBukkit.mock().addSimpleWorld("miner-fuel");
        MockBukkit.load(Slimefun.class);
        ItemGroup itemGroup = new ItemGroup(new NamespacedKey(Slimefun.instance(), "miner_fuel"), new ItemStack(Material.STONE));
        AdvancedIndustrialMiner miner = new AdvancedIndustrialMiner(itemGroup, new SlimefunItemStack("TEST_ADVANCED_MINER", Material.DIAMOND_PICKAXE));
        miner.register(Slimefun.instance());
        chest = world.getBlockAt(0, 65, 0);
        chest.setType(Material.CHEST);
        chestInventory = ((Chest) chest.getState()).getInventory();
        task = new MiningTask(miner, UUID.randomUUID(), chest, new Block[2], world.getBlockAt(-1, 64, -1), world.getBlockAt(1, 64, 1));
        Field running = MiningTask.class.getDeclaredField("running");
        running.setAccessible(true);
        running.set(task, true);
    }

    @AfterEach
    void tearDown() {
        MockBukkit.unmock();
    }

    @Test
    void theBucketOfAFuelTakenFromAStackInAFullChestIsDropped() throws ReflectiveOperationException {
        chestInventory.setItem(0, new SlimefunItemStack(SlimefunItems.OIL_BUCKET, 2).item());
        for (int slot = 1; slot < chestInventory.getSize(); slot++) {
            chestInventory.setItem(slot, new ItemStack(Material.STONE, 64));
        }

        Method consumeFuel = MiningTask.class.getDeclaredMethod("consumeFuel");
        consumeFuel.setAccessible(true);
        consumeFuel.invoke(task);

        Assertions.assertEquals(1, chestInventory.getItem(0).getAmount(), () -> Arrays.toString(chestInventory.getContents()));
        Assertions.assertEquals(1, world.getEntitiesByClass(Item.class).stream().filter(item -> item.getItemStack().getType() == Material.BUCKET).count());
    }

    /** @implNote The fit test compares what a player sees, the chest every hidden tag another plugin left. */
    @Test
    void anOreTheChestRefusesAfterAllIsDroppedAndStopsTheMiner() throws ReflectiveOperationException {
        ItemStack marked = new ItemStack(Material.DIAMOND);
        ItemMeta meta = marked.getItemMeta();
        meta.setDisplayName("Gem");
        ItemStack ore = marked.clone();
        ore.setItemMeta(meta);
        meta.getPersistentDataContainer().set(new org.bukkit.NamespacedKey("other", "tag"), PersistentDataType.INTEGER, 1);
        marked.setItemMeta(meta);
        for (int slot = 0; slot < chestInventory.getSize(); slot++) {
            chestInventory.setItem(slot, new ItemStack(Material.STONE, 64));
        }
        chestInventory.setItem(0, marked);
        Field fuelLevel = MiningTask.class.getDeclaredField("fuelLevel");
        fuelLevel.setAccessible(true);
        fuelLevel.set(task, 5);

        Method push = MiningTask.class.getDeclaredMethod("push", ItemStack.class);
        push.setAccessible(true);

        Assertions.assertEquals(true, push.invoke(task, ore));
        Assertions.assertEquals(1, world.getEntitiesByClass(Item.class).stream().filter(item -> item.getItemStack().getType() == Material.DIAMOND).count());
        Assertions.assertFalse(isRunning());
    }

    @Test
    void anOreTheChestTakesKeepsTheMinerRunning() throws ReflectiveOperationException {
        Field fuelLevel = MiningTask.class.getDeclaredField("fuelLevel");
        fuelLevel.setAccessible(true);
        fuelLevel.set(task, 5);
        Method push = MiningTask.class.getDeclaredMethod("push", ItemStack.class);
        push.setAccessible(true);

        Assertions.assertEquals(true, push.invoke(task, new ItemStack(Material.DIAMOND)));
        Assertions.assertTrue(isRunning());
    }

    private boolean isRunning() throws ReflectiveOperationException {
        Field running = MiningTask.class.getDeclaredField("running");
        running.setAccessible(true);
        return running.getBoolean(task);
    }
}
