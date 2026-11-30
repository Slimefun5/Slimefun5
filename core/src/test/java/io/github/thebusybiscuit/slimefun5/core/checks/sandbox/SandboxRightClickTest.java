package io.github.thebusybiscuit.slimefun5.core.checks.sandbox;

import java.util.ArrayList;
import java.util.List;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;

import io.github.thebusybiscuit.slimefun5.api.events.PlayerRightClickEvent;
import io.github.thebusybiscuit.slimefun5.api.items.ItemGroup;
import io.github.thebusybiscuit.slimefun5.api.items.SlimefunItem;
import io.github.thebusybiscuit.slimefun5.api.items.SlimefunItemStack;
import io.github.thebusybiscuit.slimefun5.api.recipes.RecipeType;
import io.github.thebusybiscuit.slimefun5.implementation.Slimefun;
import io.github.thebusybiscuit.slimefun5.implementation.listeners.SlimefunItemInteractListener;
import io.github.thebusybiscuit.slimefun5.libraries.keys.NamespacedKey;
import io.github.thebusybiscuit.slimefun5.utils.compatibility.HandCompat;

class SandboxRightClickTest {

    private Slimefun plugin;

    @BeforeEach
    void setUp() {
        MockBukkit.mock();
        plugin = MockBukkit.load(Slimefun.class);
    }

    @AfterEach
    void tearDown() {
        Sandbox.closeOpen();
        MockBukkit.unmock();
    }

    @Test
    void aRightClickReachesListenersWithTheMainHand() {
        try (Sandbox sandbox = Sandbox.open(true)) {
            SandboxPlayer clicker = sandbox.join("clicker", "en_us");
            Block target = sandbox.world().world().getBlockAt(0, 64, 0);
            target.setType(Material.STONE);
            ItemStack held = new ItemStack(Material.IRON_INGOT, 3);
            clicker.player().setItemInHand(held);
            List<PlayerInteractEvent> seen = listen(PlayerInteractEvent.class);

            clicker.rightClick(target, BlockFace.UP);

            Assertions.assertEquals(1, seen.size(), "the click reaches a listener once");
            PlayerInteractEvent event = seen.get(0);
            Assertions.assertEquals(Action.RIGHT_CLICK_BLOCK, event.getAction());
            Assertions.assertSame(target, event.getClickedBlock());
            Assertions.assertEquals(BlockFace.UP, event.getBlockFace());
            Assertions.assertEquals(held, event.getItem());
            Assertions.assertEquals(EquipmentSlot.HAND, HandCompat.getHand(event));
        }
    }

    @Test
    void aRightClickWithASlimefunItemRaisesPlayerRightClickEvent() {
        try (Sandbox sandbox = Sandbox.open(true)) {
            new SlimefunItemInteractListener(plugin);
            ItemGroup group = new ItemGroup(new NamespacedKey(plugin, "sandbox_right_click"), new ItemStack(Material.EMERALD));
            SlimefunItem wand = new SlimefunItem(group, new SlimefunItemStack("SANDBOX_RIGHT_CLICK_WAND", Material.STICK), RecipeType.NULL, new ItemStack[9]);
            wand.register(plugin);
            SandboxPlayer clicker = sandbox.join("clicker", "en_us");
            Block target = sandbox.world().world().getBlockAt(0, 64, 0);
            target.setType(Material.STONE);
            clicker.player().setItemInHand(wand.getItem().clone());
            List<PlayerRightClickEvent> seen = listen(PlayerRightClickEvent.class);

            clicker.rightClick(target, BlockFace.UP);

            Assertions.assertEquals(1, seen.size(), "the interact listener raises one PlayerRightClickEvent");
            PlayerRightClickEvent event = seen.get(0);
            Assertions.assertSame(clicker.player(), event.getPlayer());
            Assertions.assertSame(wand, event.getSlimefunItem().orElse(null));
            Assertions.assertSame(target, event.getClickedBlock().orElse(null));
        }
    }

    @Test
    void aCancelledClickIsReturnedCancelled() {
        try (Sandbox sandbox = Sandbox.open(true)) {
            SandboxPlayer clicker = sandbox.join("clicker", "en_us");
            Block target = sandbox.world().world().getBlockAt(0, 64, 0);
            target.setType(Material.STONE);
            Bukkit.getPluginManager().registerEvents(new Listener() {
                @EventHandler
                public void onInteract(PlayerInteractEvent event) {
                    event.setCancelled(true);
                }
            }, plugin);

            PlayerInteractEvent event = clicker.rightClick(target, BlockFace.NORTH);

            Assertions.assertTrue(event.isCancelled());
        }
    }

    private <T extends Event> List<T> listen(Class<T> type) {
        List<T> seen = new ArrayList<>();
        Bukkit.getPluginManager().registerEvent(type, new Listener() {}, EventPriority.MONITOR, (listener, event) -> {
            if (type.isInstance(event)) {
                seen.add(type.cast(event));
            }
        }, plugin);
        return seen;
    }
}
