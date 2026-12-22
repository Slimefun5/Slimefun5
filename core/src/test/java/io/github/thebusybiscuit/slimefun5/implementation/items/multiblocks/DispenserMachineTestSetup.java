package io.github.thebusybiscuit.slimefun5.implementation.items.multiblocks;

import java.util.Arrays;

import org.bukkit.Effect;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.Dispenser;
import org.bukkit.entity.Item;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;
import org.mockbukkit.mockbukkit.entity.PlayerMock;
import org.mockbukkit.mockbukkit.world.WorldMock;

import io.github.thebusybiscuit.slimefun5.api.events.MultiBlockCraftEvent;
import io.github.thebusybiscuit.slimefun5.api.items.ItemGroup;
import io.github.thebusybiscuit.slimefun5.api.items.SlimefunItemStack;
import io.github.thebusybiscuit.slimefun5.core.multiblocks.MultiBlockMachine;
import io.github.thebusybiscuit.slimefun5.implementation.Slimefun;
import io.github.thebusybiscuit.slimefun5.libraries.keys.NamespacedKey;

/** A block to click with a dispenser on the side the tested machine keeps it, and counts of what is in and around it. */
abstract class DispenserMachineTestSetup {

    /** The mock world refuses the block effects machines play, whose data the plugin gives as 1.8 to 26.x take it. */
    private static final class EffectlessWorld extends WorldMock {

        @Override
        public <T> void playEffect(Location location, Effect effect, T data) {}
    }

    /** Replaces the output of every craft. */
    public static final class OutputChanger implements Listener {

        private final ItemStack output;

        OutputChanger(ItemStack output) {
            this.output = output;
        }

        @EventHandler
        public void onCraft(MultiBlockCraftEvent event) {
            event.setOutput(output);
        }
    }

    ServerMock server;
    ItemGroup itemGroup;
    WorldMock world;
    PlayerMock player;
    Block clicked;
    Block dispenserBlock;
    Inventory dispenser;

    @BeforeEach
    void setUpDispenser() {
        server = MockBukkit.mock();
        MockBukkit.load(Slimefun.class);
        itemGroup = new ItemGroup(new NamespacedKey(Slimefun.instance(), "dispenser_machine"), new ItemStack(Material.STONE));
        world = new EffectlessWorld();
        server.addWorld(world);
        player = server.addPlayer();
        clicked = world.getBlockAt(0, 65, 0);
        placeDispenser(BlockFace.DOWN);
    }

    @AfterEach
    void tearDownDispenser() {
        MockBukkit.unmock();
    }

    void placeDispenser(BlockFace side) {
        dispenserBlock = clicked.getRelative(side);
        dispenserBlock.setType(Material.DISPENSER);
        dispenser = ((Dispenser) dispenserBlock.getState()).getInventory();
    }

    <T extends MultiBlockMachine> T registered(T machine) {
        machine.register(Slimefun.instance());
        return machine;
    }

    SlimefunItemStack named(String id) {
        return new SlimefunItemStack(id, Material.STONE);
    }

    AbstractSmeltery smeltery() {
        ItemStack[] structure = {null, null, null, null, new ItemStack(Material.DISPENSER), null, null, null, null};
        return registered(new AbstractSmeltery(itemGroup, named("TEST_SMELTERY"), structure, BlockFace.DOWN) {});
    }

    void fillFrom(int firstSlot, ItemStack item) {
        for (int slot = firstSlot; slot < dispenser.getSize(); slot++) {
            dispenser.setItem(slot, item.clone());
        }
    }

    static ItemStack[] cells(int count, ItemStack item) {
        ItemStack[] recipe = new ItemStack[9];
        Arrays.fill(recipe, 0, count, item);
        return recipe;
    }

    int inside(Material material) {
        return Arrays.stream(dispenser.getContents()).filter(item -> item != null && item.getType() == material).mapToInt(ItemStack::getAmount).sum();
    }

    int dropped(Material material) {
        return world.getEntitiesByClass(Item.class).stream().map(Item::getItemStack).filter(item -> item.getType() == material).mapToInt(ItemStack::getAmount).sum();
    }

    String shown() {
        return "dispenser " + Arrays.toString(dispenser.getContents()) + ", dropped " + world.getEntitiesByClass(Item.class);
    }

    void changeOutputTo(ItemStack output) {
        server.getPluginManager().registerEvents(new OutputChanger(output), Slimefun.instance());
    }
}
