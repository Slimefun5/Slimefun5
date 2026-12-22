package io.github.thebusybiscuit.slimefun5.utils.compatibility;

import java.util.Arrays;

import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.Dispenser;
import org.bukkit.block.DoubleChest;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;
import org.mockbukkit.mockbukkit.entity.PlayerMock;
import org.mockbukkit.mockbukkit.world.WorldMock;
import org.mockito.Mockito;

import io.github.thebusybiscuit.slimefun5.implementation.Slimefun;

import me.mrCookieSlime.Slimefun.api.inventory.BlockMenu;
import me.mrCookieSlime.Slimefun.api.inventory.BlockMenuPreset;
import me.mrCookieSlime.Slimefun.api.item_transport.ItemTransportFlow;

class InventoryCompatConsumeSlotTest {

    private ServerMock server;
    private WorldMock world;
    private Inventory dispenser;

    @BeforeEach
    void setUp() {
        server = MockBukkit.mock();
        world = server.addSimpleWorld("consume-slot");
        MockBukkit.load(Slimefun.class);
        Block block = world.getBlockAt(0, 65, 0);
        block.setType(Material.DISPENSER);
        dispenser = ((Dispenser) block.getState()).getInventory();
    }

    @AfterEach
    void tearDown() {
        MockBukkit.unmock();
    }

    @Test
    void oneOfAStackOfBottlesLeavesTheOthersAndOneEmptyBottle() {
        dispenser.setItem(0, new ItemStack(Material.HONEY_BOTTLE, 16));

        InventoryCompat.consumeSlot(dispenser, 0, 1, true);

        assertInside(15, Material.HONEY_BOTTLE);
        assertInside(1, Material.GLASS_BOTTLE);
    }

    @Test
    void everyBottleOfAStackUsedUpLeavesAnEmptyOne() {
        dispenser.setItem(0, new ItemStack(Material.HONEY_BOTTLE, 3));

        InventoryCompat.consumeSlot(dispenser, 0, 3, true);

        Assertions.assertEquals(new ItemStack(Material.GLASS_BOTTLE, 3), dispenser.getItem(0));
    }

    @Test
    void anEmptyBottleWithoutRoomIsDropped() {
        for (int slot = 0; slot < dispenser.getSize(); slot++) {
            dispenser.setItem(slot, new ItemStack(Material.HONEY_BOTTLE, 16));
        }

        InventoryCompat.consumeSlot(dispenser, 0, 1, true);

        assertInside(16 * 9 - 1, Material.HONEY_BOTTLE);
        Assertions.assertEquals(1, world.getEntitiesByClass(Item.class).stream().filter(item -> item.getItemStack().getType() == Material.GLASS_BOTTLE).count());
    }

    @Test
    void aHeldStackKeepsTheBottlesNotUsed() {
        PlayerMock player = server.addPlayer();
        player.getInventory().setItemInMainHand(new ItemStack(Material.HONEY_BOTTLE, 16));

        InventoryCompat.consumeHeldItem(player, EquipmentSlot.HAND, 1, true);

        Assertions.assertEquals(new ItemStack(Material.HONEY_BOTTLE, 15), player.getInventory().getItemInMainHand());
        Assertions.assertTrue(player.getInventory().contains(Material.GLASS_BOTTLE));
    }

    @Test
    void anEmptyBottleWithoutRoomInADoubleChestIsDropped() {
        for (int slot = 0; slot < dispenser.getSize(); slot++) {
            dispenser.setItem(slot, new ItemStack(Material.HONEY_BOTTLE, 16));
        }
        DoubleChest holder = Mockito.mock(DoubleChest.class);
        Mockito.when(holder.getLocation()).thenReturn(world.getBlockAt(5, 65, 5).getLocation());
        Inventory doubleChest = Mockito.mock(Inventory.class, call -> call.getMethod().invoke(dispenser, call.getRawArguments()));
        Mockito.doReturn(holder).when(doubleChest).getHolder();

        InventoryCompat.consumeSlot(doubleChest, 0, 1, true);

        assertInside(16 * 9 - 1, Material.HONEY_BOTTLE);
        assertBottleDropped();
    }

    @Test
    void anEmptyBottleOfAMenuSlotStillInUseIsDroppedAtItsBlock() {
        BlockMenuPreset preset = new BlockMenuPreset("CONSUME_SLOT_MENU", "Consume slot") {

            @Override
            public void init() {
                setSize(9);
            }

            @Override
            public boolean canOpen(Block block, Player player) {
                return true;
            }

            @Override
            public int[] getSlotsAccessedByItemTransport(ItemTransportFlow flow) {
                return new int[0];
            }
        };
        BlockMenu menu = new BlockMenu(preset, world.getBlockAt(5, 65, 5).getLocation());
        menu.replaceExistingItem(0, new ItemStack(Material.HONEY_BOTTLE, 16));

        menu.consumeItem(0, 1, true);

        Assertions.assertEquals(15, menu.getItemInSlot(0).getAmount());
        assertBottleDropped();
    }

    private void assertBottleDropped() {
        Assertions.assertEquals(1, world.getEntitiesByClass(Item.class).stream().filter(item -> item.getItemStack().getType() == Material.GLASS_BOTTLE).count());
    }

    private void assertInside(int expected, Material material) {
        int inside = Arrays.stream(dispenser.getContents()).filter(item -> item != null && item.getType() == material).mapToInt(ItemStack::getAmount).sum();
        Assertions.assertEquals(expected, inside, () -> Arrays.toString(dispenser.getContents()));
    }
}
