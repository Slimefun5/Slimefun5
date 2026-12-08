package io.github.thebusybiscuit.slimefun5.implementation.items.multiblocks;

import java.util.ArrayList;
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
import io.github.thebusybiscuit.slimefun5.implementation.Slimefun;
import io.github.thebusybiscuit.slimefun5.implementation.SlimefunItems;
import io.github.thebusybiscuit.slimefun5.libraries.keys.NamespacedKey;
import io.github.thebusybiscuit.slimefun5.utils.SlimefunUtils;

class OreWasherCraftEventTest {

    private ServerMock server;
    private OreWasher washer;
    private PlayerMock player;
    private Block fence;
    private Inventory dispenser;
    private final List<MultiBlockCraftEvent> raised = new ArrayList<>();

    /** Records every craft event and cancels it. */
    public final class CraftCanceller implements Listener {

        @EventHandler
        public void onCraft(MultiBlockCraftEvent event) {
            raised.add(event);
            event.setCancelled(true);
        }
    }

    @BeforeEach
    void setUp() {
        server = MockBukkit.mock();
        MockBukkit.load(Slimefun.class);
        ItemGroup itemGroup = new ItemGroup(new NamespacedKey(Slimefun.instance(), "ore_washer_events"), new ItemStack(Material.STONE));
        washer = new OreWasher(itemGroup, SlimefunItems.ORE_WASHER);
        washer.register(Slimefun.instance());
        WorldMock world = server.addSimpleWorld("ore-washer-" + System.nanoTime());
        player = server.addPlayer();
        fence = world.getBlockAt(0, 65, 0);
        fence.setType(Material.OAK_FENCE);
        fence.getRelative(0, -1, 0).setType(Material.CAULDRON);
        Block above = fence.getRelative(0, 1, 0);
        above.setType(Material.DISPENSER);
        dispenser = ((Dispenser) above.getState()).getInventory();
        server.getPluginManager().registerEvents(new CraftCanceller(), Slimefun.instance());
    }

    @AfterEach
    void tearDown() {
        MockBukkit.unmock();
    }

    @Test
    void aCancelledCraftWashesNothing() {
        dispenser.addItem(new ItemStack(Material.SAND, 2));

        washer.onInteract(player, fence);

        Assertions.assertEquals(1, raised.size());
        Assertions.assertTrue(dispenser.containsAtLeast(new ItemStack(Material.SAND), 2));
    }

    @Test
    void theListedSaltRecipeIsWhatTheWasherWashes() {
        washer.load();
        ItemStack[] saltInput = null;
        for (int index = 0; index + 1 < washer.getRecipes().size(); index += 2) {
            if (SlimefunUtils.isItemSimilar(washer.getRecipes().get(index + 1)[0], SlimefunItems.SALT.item(), true)) {
                saltInput = washer.getRecipes().get(index);
            }
        }
        Assertions.assertNotNull(saltInput);
        dispenser.addItem(saltInput[0].clone());

        washer.onInteract(player, fence);

        Assertions.assertEquals(1, raised.size());
        Assertions.assertTrue(SlimefunUtils.isItemSimilar(raised.get(0).getOutput(), SlimefunItems.SALT.item(), true));
    }

    @Test
    void aCancelledSiftedOreCraftWashesNothing() {
        dispenser.addItem(SlimefunItems.SIFTED_ORE.item());

        washer.onInteract(player, fence);

        Assertions.assertEquals(1, raised.size());
        Assertions.assertTrue(dispenser.containsAtLeast(SlimefunItems.SIFTED_ORE.item(), 1));
        Assertions.assertFalse(dispenser.containsAtLeast(SlimefunItems.STONE_CHUNK.item(), 1));
    }
}
