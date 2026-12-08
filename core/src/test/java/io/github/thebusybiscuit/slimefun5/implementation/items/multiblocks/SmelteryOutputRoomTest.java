package io.github.thebusybiscuit.slimefun5.implementation.items.multiblocks;

import java.util.Arrays;

import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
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

class SmelteryOutputRoomTest {

    private static final Material[] NINE_INPUTS = {Material.IRON_INGOT, Material.GOLD_INGOT, Material.COAL, Material.REDSTONE, Material.EMERALD, Material.FLINT, Material.STRING, Material.FEATHER, Material.STICK};

    private AbstractSmeltery smeltery;
    private PlayerMock player;
    private Block clicked;
    private Inventory dispenser;

    @BeforeEach
    void setUp() {
        ServerMock server = MockBukkit.mock();
        MockBukkit.load(Slimefun.class);
        ItemGroup itemGroup = new ItemGroup(new NamespacedKey(Slimefun.instance(), "smeltery_output_room"), new ItemStack(Material.STONE));
        ItemStack[] structure = {null, null, null, null, new ItemStack(Material.DISPENSER), null, null, null, null};
        smeltery = new AbstractSmeltery(itemGroup, new SlimefunItemStack("TEST_SMELTERY", Material.NETHER_BRICKS), structure, BlockFace.DOWN) {};
        smeltery.register(Slimefun.instance());
        WorldMock world = server.addSimpleWorld("smeltery-" + System.nanoTime());
        player = server.addPlayer();
        clicked = world.getBlockAt(0, 65, 0);
        clicked.setType(Material.NETHER_BRICKS);
        Block below = clicked.getRelative(BlockFace.DOWN);
        below.setType(Material.DISPENSER);
        dispenser = ((Dispenser) below.getState()).getInventory();
    }

    @AfterEach
    void tearDown() {
        MockBukkit.unmock();
    }

    @Test
    void aRecipeFillingEverySlotHasTheRoomItsInputsLeave() {
        ItemStack[] recipe = new ItemStack[9];
        for (int index = 0; index < recipe.length; index++) {
            recipe[index] = new ItemStack(NINE_INPUTS[index]);
            dispenser.setItem(index, new ItemStack(NINE_INPUTS[index]));
        }
        smeltery.addRecipe(recipe, new ItemStack(Material.DIAMOND));

        smeltery.onInteract(player, clicked);

        Assertions.assertTrue(dispenser.contains(Material.DIAMOND), () -> Arrays.toString(dispenser.getContents()));
        Assertions.assertFalse(dispenser.contains(Material.IRON_INGOT), () -> Arrays.toString(dispenser.getContents()));
    }
}
