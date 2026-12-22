package io.github.thebusybiscuit.slimefun5.core.checks.sandbox;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.block.Hopper;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.InventoryView;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;

import io.github.thebusybiscuit.slimefun5.implementation.Slimefun;

class SandboxContainerTest {

    @BeforeEach
    void setUp() {
        MockBukkit.mock();
        MockBukkit.load(Slimefun.class);
    }

    @AfterEach
    void tearDown() {
        Sandbox.closeOpen();
        MockBukkit.unmock();
    }

    @Test
    void aContainerKeepsOneInventoryAcrossItsStates() {
        try (Sandbox sandbox = Sandbox.open(true)) {
            Block block = sandbox.world().world().getBlockAt(0, 64, 0);
            block.setType(Material.HOPPER);

            BlockState first = block.getState();
            Assertions.assertTrue(first instanceof Hopper, () -> "a hopper's state is the server's hopper state, was " + first);
            Inventory inventory = ((InventoryHolder) first).getInventory();
            inventory.setItem(0, new ItemStack(Material.IRON_INGOT, 3));

            Inventory again = ((InventoryHolder) block.getState()).getInventory();
            Assertions.assertSame(inventory, again);
            Assertions.assertSame(first, inventory.getHolder());
            Assertions.assertEquals(3, again.getItem(0).getAmount());
        }
    }

    @Test
    void aBlockThatStopsBeingAContainerLosesItsInventory() {
        try (Sandbox sandbox = Sandbox.open(true)) {
            Block block = sandbox.world().world().getBlockAt(0, 64, 0);
            block.setType(Material.HOPPER);
            ((InventoryHolder) block.getState()).getInventory().setItem(0, new ItemStack(Material.IRON_INGOT));

            block.setType(Material.STONE);
            Assertions.assertFalse(block.getState() instanceof InventoryHolder);

            block.setType(Material.HOPPER);
            Assertions.assertNull(((InventoryHolder) block.getState()).getInventory().getItem(0));
        }
    }

    @Test
    void aFurnaceOpensUnderItsOwnTitle() {
        try (Sandbox sandbox = Sandbox.open(true)) {
            Block block = sandbox.world().world().getBlockAt(0, 64, 0);
            block.setType(Material.FURNACE);
            Inventory furnace = ((InventoryHolder) block.getState()).getInventory();
            String plainTitle = InventoryTitles.of(Bukkit.createInventory(null, InventoryType.FURNACE));

            InventoryView view = sandbox.join("smelter", "en_us").player().openInventory(furnace);

            Assertions.assertEquals(plainTitle, view.getTitle());
            Assertions.assertSame(furnace, view.getTopInventory());
        }
    }
}
