package io.github.thebusybiscuit.slimefun5.implementation.listeners;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Consumer;

import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;
import org.mockbukkit.mockbukkit.world.WorldMock;

import io.github.thebusybiscuit.slimefun5.api.items.ItemGroup;
import io.github.thebusybiscuit.slimefun5.api.items.SlimefunItem;
import io.github.thebusybiscuit.slimefun5.api.items.SlimefunItemStack;
import io.github.thebusybiscuit.slimefun5.api.recipes.RecipeType;
import io.github.thebusybiscuit.slimefun5.core.handlers.BlockBreakHandler;
import io.github.thebusybiscuit.slimefun5.implementation.Slimefun;
import io.github.thebusybiscuit.slimefun5.libraries.keys.NamespacedKey;

import me.mrCookieSlime.Slimefun.api.BlockStorage;
import me.mrCookieSlime.Slimefun.api.inventory.BlockMenuPreset;
import me.mrCookieSlime.Slimefun.api.item_transport.ItemTransportFlow;

/** A break handler that throws costs the player nothing and gives them nothing, however far it came. */
class BlockBreakFaultTest {

    private static final String ID = "BREAK_FAULT";

    private ServerMock server;
    private WorldMock world;
    private Block machine;
    private Consumer<Block> onBreak;

    @BeforeEach
    void setUp() {
        server = MockBukkit.mock();
        world = server.addSimpleWorld("break-fault");
        MockBukkit.load(Slimefun.class);
        new BlockStorage(world);
        new BlockListener(Slimefun.instance());
        new ExplosionsListener(Slimefun.instance());

        ItemGroup itemGroup = new ItemGroup(new NamespacedKey(Slimefun.instance(), "break_fault"), new ItemStack(Material.STONE));
        SlimefunItem item = new SlimefunItem(itemGroup, new SlimefunItemStack(ID, Material.FURNACE), RecipeType.NULL, new ItemStack[9]);
        item.addItemHandler(new FaultyHandler());
        item.register(Slimefun.instance());
        new MachineMenu();

        machine = world.getBlockAt(1, 64, 1);
        machine.setType(Material.FURNACE);
        machine.getChunk().load();
        BlockStorage.addBlockInfo(machine, "id", ID, true);
        BlockStorage.addBlockInfo(machine, "stored", "12");
        BlockStorage.getInventory(machine).replaceExistingItem(3, new ItemStack(Material.DIAMOND, 7));
        BlockStorage.getInventory(machine).replaceExistingItem(4, new ItemStack(Material.EMERALD, 5));
    }

    @AfterEach
    void tearDown() {
        MockBukkit.unmock();
    }

    @Test
    void aMachineWhoseHandlerFailsAtOnceStays() {
        onBreak = block -> {};

        Assertions.assertTrue(breakMachine().isCancelled());
        assertUntouched();
    }

    @Test
    void whatTheHandlerDidBeforeItFailedIsUndone() {
        onBreak = block -> {
            BlockStorage.getInventory(block).dropItems(block.getLocation(), 3);
            BlockStorage.addBlockInfo(block, "stored", null);
            BlockStorage.addBlockInfo(block, "broken", "true");
            BlockStorage.clearBlockInfo(block);
            block.setType(Material.AIR);
        };

        breakMachine();

        assertUntouched();
        Assertions.assertNull(BlockStorage.getLocationInfo(machine.getLocation(), "broken"));
    }

    @Test
    void aHandlerThatOnlyCopiesItsContentsGivesNothingAway() {
        onBreak = block -> block.getWorld().dropItemNaturally(block.getLocation(), BlockStorage.getInventory(block).getItemInSlot(3).clone());

        breakMachine();
        breakMachine();

        assertUntouched();
    }

    @Test
    void itemsThatLayThereBeforeStay() {
        onBreak = block -> {};
        world.dropItem(machine.getLocation(), new ItemStack(Material.STICK));

        breakMachine();

        Assertions.assertEquals(1, world.getEntitiesByClass(Item.class).size());
    }

    @Test
    void anExplosionLeavesTheMachineToo() {
        onBreak = block -> BlockStorage.getInventory(block).dropItems(block.getLocation(), 3);
        List<Block> blocks = new ArrayList<>(Collections.singletonList(machine));

        server.getPluginManager().callEvent(new BlockExplodeEvent(world.getBlockAt(2, 64, 1), world.getBlockAt(2, 64, 1).getState(), blocks, 1F, org.bukkit.ExplosionResult.DESTROY));

        Assertions.assertTrue(blocks.isEmpty());
        assertUntouched();
    }

    @Test
    void aWorkingHandlerStillBreaksTheMachine() {
        onBreak = null;

        Assertions.assertFalse(breakMachine().isCancelled());

        Slimefun.getTickerTask().run();
        Assertions.assertFalse(BlockStorage.hasBlockInfo(machine));
        Assertions.assertEquals(7, onTheGround(Material.DIAMOND));
    }

    private BlockBreakEvent breakMachine() {
        BlockBreakEvent event = new BlockBreakEvent(machine, server.addPlayer());
        server.getPluginManager().callEvent(event);
        return event;
    }

    private void assertUntouched() {
        Slimefun.getTickerTask().run();
        Assertions.assertEquals(Material.FURNACE, machine.getType());
        Assertions.assertEquals(ID, BlockStorage.checkID(machine));
        Assertions.assertEquals("12", BlockStorage.getLocationInfo(machine.getLocation(), "stored"));
        Assertions.assertEquals(new ItemStack(Material.DIAMOND, 7), BlockStorage.getInventory(machine).getItemInSlot(3));
        Assertions.assertEquals(new ItemStack(Material.EMERALD, 5), BlockStorage.getInventory(machine).getItemInSlot(4));
        Assertions.assertEquals(0, onTheGround(Material.DIAMOND));
    }

    private int onTheGround(Material type) {
        return world.getEntitiesByClass(Item.class).stream().map(Item::getItemStack).filter(stack -> stack.getType() == type).mapToInt(ItemStack::getAmount).sum();
    }

    private final class FaultyHandler extends BlockBreakHandler {

        private FaultyHandler() {
            super(false, true);
        }

        @Override
        public void onPlayerBreak(BlockBreakEvent event, ItemStack item, List<ItemStack> drops) {
            handle(event.getBlock(), drops);
        }

        @Override
        public void onExplode(Block block, List<ItemStack> drops) {
            handle(block, drops);
        }

        private void handle(Block block, List<ItemStack> drops) {
            if (onBreak == null) {
                BlockStorage.getInventory(block).dropItems(block.getLocation(), 3, 4);
                return;
            }

            drops.add(new ItemStack(Material.DIAMOND));
            onBreak.accept(block);
            throw new NoSuchMethodError("NewCore.something");
        }
    }

    private static final class MachineMenu extends BlockMenuPreset {

        private MachineMenu() {
            super(ID, ID);
        }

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
            return new int[] { 3, 4 };
        }
    }
}
