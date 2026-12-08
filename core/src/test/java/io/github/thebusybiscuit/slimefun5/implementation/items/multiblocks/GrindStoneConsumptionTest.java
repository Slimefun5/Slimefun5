package io.github.thebusybiscuit.slimefun5.implementation.items.multiblocks;

import java.util.Arrays;

import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.Dispenser;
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

import io.github.thebusybiscuit.slimefun5.api.items.ItemGroup;
import io.github.thebusybiscuit.slimefun5.api.items.SlimefunItemStack;
import io.github.thebusybiscuit.slimefun5.implementation.Slimefun;
import io.github.thebusybiscuit.slimefun5.libraries.keys.NamespacedKey;

class GrindStoneConsumptionTest {

    private GrindStone grindStone;
    private PlayerMock player;
    private Block fence;
    private Inventory dispenser;

    @BeforeEach
    void setUp() {
        ServerMock server = MockBukkit.mock();
        MockBukkit.load(Slimefun.class);
        ItemGroup itemGroup = new ItemGroup(new NamespacedKey(Slimefun.instance(), "grind_stone_consumption"), new ItemStack(Material.STONE));
        grindStone = new GrindStone(itemGroup, new SlimefunItemStack("TEST_GRIND_STONE", Material.OAK_FENCE));
        grindStone.register(Slimefun.instance());
        grindStone.load();
        WorldMock world = server.addSimpleWorld("grind-stone-" + System.nanoTime());
        player = server.addPlayer();
        fence = world.getBlockAt(0, 65, 0);
        fence.setType(Material.OAK_FENCE);
        Block below = fence.getRelative(0, -1, 0);
        below.setType(Material.DISPENSER);
        dispenser = ((Dispenser) below.getState()).getInventory();
    }

    @AfterEach
    void tearDown() {
        MockBukkit.unmock();
    }

    @Test
    void aRecipeOfTwoInputsTakesBoth() {
        dispenser.setItem(0, new ItemStack(Material.BASALT, 2));

        grindStone.onInteract(player, fence);

        Assertions.assertFalse(dispenser.contains(Material.BASALT), () -> Arrays.toString(dispenser.getContents()));
        Assertions.assertTrue(dispenser.contains(Material.BLACKSTONE), () -> Arrays.toString(dispenser.getContents()));
    }
}
