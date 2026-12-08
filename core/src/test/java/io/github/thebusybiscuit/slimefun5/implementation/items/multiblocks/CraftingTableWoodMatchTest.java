package io.github.thebusybiscuit.slimefun5.implementation.items.multiblocks;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.Dispenser;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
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

import io.github.thebusybiscuit.slimefun5.api.events.MultiBlockCraftEvent;
import io.github.thebusybiscuit.slimefun5.api.items.ItemGroup;
import io.github.thebusybiscuit.slimefun5.api.items.SlimefunItemStack;
import io.github.thebusybiscuit.slimefun5.implementation.Slimefun;
import io.github.thebusybiscuit.slimefun5.libraries.keys.NamespacedKey;

/**
 * @implNote Every craft is cancelled once its event names the output, which is all these tests judge, so the
 *           craft's sounds and guide settings never run.
 */
class CraftingTableWoodMatchTest {

    private EnhancedCraftingTable table;
    private PlayerMock player;
    private Block craftingTable;
    private Inventory dispenser;
    private final List<Material> crafted = new ArrayList<>();

    /** Records the output of every craft and cancels it. */
    public final class CraftCanceller implements Listener {

        @EventHandler
        public void onCraft(MultiBlockCraftEvent event) {
            crafted.add(event.getOutput().getType());
            event.setCancelled(true);
        }
    }

    @BeforeEach
    void setUp() {
        ServerMock server = MockBukkit.mock();
        MockBukkit.load(Slimefun.class);
        ItemGroup itemGroup = new ItemGroup(new NamespacedKey(Slimefun.instance(), "wood_match"), new ItemStack(Material.STONE));
        table = new EnhancedCraftingTable(itemGroup, new SlimefunItemStack("WOOD_MATCH_TABLE", Material.CRAFTING_TABLE));
        table.register(Slimefun.instance());
        WorldMock world = server.addSimpleWorld("wood-match-" + System.nanoTime());
        player = server.addPlayer();
        craftingTable = world.getBlockAt(0, 65, 0);
        craftingTable.setType(Material.CRAFTING_TABLE);
        Block below = craftingTable.getRelative(0, -1, 0);
        below.setType(Material.DISPENSER);
        dispenser = ((Dispenser) below.getState()).getInventory();
        server.getPluginManager().registerEvents(new CraftCanceller(), Slimefun.instance());
    }

    @AfterEach
    void tearDown() {
        MockBukkit.unmock();
    }

    @Test
    void eachWoodCraftsTheRecipeWrittenForIt() {
        table.addRecipe(planks(Material.OAK_PLANKS), new ItemStack(Material.OAK_SIGN));
        table.addRecipe(planks(Material.BIRCH_PLANKS), new ItemStack(Material.BIRCH_SIGN));
        dispenser.setItem(0, new ItemStack(Material.BIRCH_PLANKS));

        table.onInteract(player, craftingTable);

        Assertions.assertEquals(Arrays.asList(Material.BIRCH_SIGN), crafted);
    }

    @Test
    void anotherWoodStillCraftsARecipeNoWoodOfItsOwnMatches() {
        table.addRecipe(planks(Material.OAK_PLANKS), new ItemStack(Material.OAK_SIGN));
        dispenser.setItem(0, new ItemStack(Material.BIRCH_PLANKS));

        table.onInteract(player, craftingTable);

        Assertions.assertEquals(Arrays.asList(Material.OAK_SIGN), crafted);
    }

    private static ItemStack[] planks(Material wood) {
        return Arrays.copyOf(new ItemStack[] {new ItemStack(wood)}, 9);
    }
}
