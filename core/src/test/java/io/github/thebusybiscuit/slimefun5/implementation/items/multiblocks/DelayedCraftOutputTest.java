package io.github.thebusybiscuit.slimefun5.implementation.items.multiblocks;

import org.bukkit.Material;
import org.bukkit.block.Dispenser;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import io.github.thebusybiscuit.slimefun5.api.MinecraftVersion;
import io.github.thebusybiscuit.slimefun5.utils.compatibility.SimulatedVersion;

/** A machine that hands out its output three seconds after it took the inputs, whatever became of its dispenser. */
class DelayedCraftOutputTest extends DispenserMachineTestSetup {

    @Test
    void aDelayedCraftDropsItsOutputWhenTheDispenserIsGone() throws ReflectiveOperationException {
        startCompressing();
        dispenserBlock.setType(Material.AIR);

        server.getScheduler().performTicks(70);

        Assertions.assertEquals(2, dropped(Material.DIAMOND), this::shown);
    }

    @Test
    void aDelayedCraftGivesItsOutputToTheDispenserNowStandingThere() throws ReflectiveOperationException {
        startCompressing();
        dispenserBlock.setType(Material.AIR);
        dispenserBlock.setType(Material.DISPENSER);

        server.getScheduler().performTicks(70);

        Inventory replacement = ((Dispenser) dispenserBlock.getState()).getInventory();
        Assertions.assertTrue(replacement.containsAtLeast(new ItemStack(Material.DIAMOND), 2), this::shown);
        Assertions.assertEquals(0, dropped(Material.DIAMOND), this::shown);
    }

    @Test
    void aDelayedCraftGoesIntoNoOtherContainerNowStandingThere() throws ReflectiveOperationException {
        startCompressing();
        dispenserBlock.setType(Material.FURNACE);

        server.getScheduler().performTicks(70);

        Assertions.assertEquals(2, dropped(Material.DIAMOND), this::shown);
    }

    /** @implNote On its unit test version the plugin runs a delayed task at once. */
    private void startCompressing() throws ReflectiveOperationException {
        SimulatedVersion.set(MinecraftVersion.MINECRAFT_1_21);
        Compressor compressor = registered(new Compressor(itemGroup, named("TEST_COMPRESSOR")));
        compressor.addRecipe(new ItemStack[] {new ItemStack(Material.COAL_BLOCK)}, new ItemStack(Material.DIAMOND, 2));
        dispenser.setItem(0, new ItemStack(Material.COAL_BLOCK));
        compressor.onInteract(player, clicked);
        Assertions.assertEquals(0, inside(Material.COAL_BLOCK), this::shown);
    }
}
