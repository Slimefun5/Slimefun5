package io.github.thebusybiscuit.slimefun5.implementation.items.multiblocks;

import org.bukkit.Material;
import org.bukkit.block.BlockFace;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import io.github.thebusybiscuit.slimefun5.implementation.SlimefunItems;

/** The ore washer takes its input only when the dust and the stone chunk it hands out both have room. */
class OreWasherOutputRoomTest extends DispenserMachineTestSetup {

    @Test
    void anOreWasherJudgesTheRoomForTheOutputAnEventNames() {
        OreWasher washer = oreWasher();
        changeOutputTo(new ItemStack(Material.DIAMOND));
        dispenser.setItem(0, new ItemStack(Material.SAND, 4));
        dispenser.setItem(1, SlimefunItems.SALT.item());
        fillFrom(2, new ItemStack(Material.STONE, 64));

        washer.onInteract(player, clicked);

        Assertions.assertEquals(4, inside(Material.SAND), this::shown);
    }

    @Test
    void anOreWasherKeepsTheSiftedOreWhenTheStoneChunkHasNoRoom() {
        OreWasher washer = oreWasher();
        dispenser.setItem(0, SlimefunItems.SIFTED_ORE.item().asQuantity(2));
        fillFrom(2, new ItemStack(Material.STONE, 64));

        washer.onInteract(player, clicked);

        Assertions.assertEquals(2, dispenser.getItem(0).getAmount(), this::shown);
        Assertions.assertNull(dispenser.getItem(1), this::shown);
    }

    @Test
    void anOreWasherWithRoomForTheStoneChunkGivesBoth() {
        OreWasher washer = oreWasher();
        dispenser.setItem(0, SlimefunItems.SIFTED_ORE.item().asQuantity(2));
        dispenser.setItem(1, SlimefunItems.STONE_CHUNK.item());
        fillFrom(3, new ItemStack(Material.STONE, 64));

        washer.onInteract(player, clicked);

        Assertions.assertEquals(1, dispenser.getItem(0).getAmount(), this::shown);
        Assertions.assertEquals(2, dispenser.getItem(1).getAmount(), this::shown);
        Assertions.assertNotNull(dispenser.getItem(2), this::shown);
    }

    private OreWasher oreWasher() {
        dispenserBlock.setType(Material.CAULDRON);
        placeDispenser(BlockFace.UP);
        return registered(new OreWasher(itemGroup, SlimefunItems.ORE_WASHER));
    }
}
