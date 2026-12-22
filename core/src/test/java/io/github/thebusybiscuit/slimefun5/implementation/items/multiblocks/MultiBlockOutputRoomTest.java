package io.github.thebusybiscuit.slimefun5.implementation.items.multiblocks;

import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import io.github.thebusybiscuit.slimefun5.core.multiblocks.MultiBlockMachine;

/** A machine used by hand takes its inputs only when everything it will hand out has room, and deletes nothing. */
class MultiBlockOutputRoomTest extends DispenserMachineTestSetup {

    @Test
    void aSmelteryJudgesTheRoomForTheOutputAnEventNames() {
        assertJudgesTheChangedOutput(smeltery());
    }

    @Test
    void aGrindStoneJudgesTheRoomForTheOutputAnEventNames() {
        assertJudgesTheChangedOutput(registered(new GrindStone(itemGroup, named("TEST_GRIND_STONE"))));
    }

    @Test
    void anOreCrusherJudgesTheRoomForTheOutputAnEventNames() {
        assertJudgesTheChangedOutput(registered(new OreCrusher(itemGroup, named("TEST_ORE_CRUSHER"))));
    }

    @Test
    void aJuicerJudgesTheRoomForTheOutputAnEventNames() {
        assertJudgesTheChangedOutput(registered(new Juicer(itemGroup, named("TEST_JUICER"))));
    }

    @Test
    void anOutputOfSeveralUnstackableItemsNeedsRoomForEach() {
        AbstractSmeltery smeltery = smeltery();
        smeltery.addRecipe(cells(1, new ItemStack(Material.SUGAR)), new ItemStack(Material.POTION, 4));
        dispenser.setItem(0, new ItemStack(Material.SUGAR, 2));
        fillFrom(2, new ItemStack(Material.STONE, 64));

        smeltery.onInteract(player, clicked);

        Assertions.assertEquals(2, inside(Material.SUGAR), this::shown);
        Assertions.assertEquals(0, inside(Material.POTION), this::shown);

        for (int slot = 2; slot < 5; slot++) {
            dispenser.setItem(slot, null);
        }

        smeltery.onInteract(player, clicked);

        Assertions.assertEquals(1, inside(Material.SUGAR), this::shown);
        Assertions.assertEquals(4, inside(Material.POTION), this::shown);
    }

    private void assertJudgesTheChangedOutput(MultiBlockMachine machine) {
        machine.addRecipe(new ItemStack[] {new ItemStack(Material.SUGAR)}, new ItemStack(Material.EMERALD));
        changeOutputTo(new ItemStack(Material.DIAMOND));
        dispenser.setItem(0, new ItemStack(Material.SUGAR, 2));
        dispenser.setItem(1, new ItemStack(Material.EMERALD));
        fillFrom(2, new ItemStack(Material.STONE, 64));

        machine.onInteract(player, clicked);

        Assertions.assertEquals(2, inside(Material.SUGAR), this::shown);
        Assertions.assertEquals(1, inside(Material.EMERALD), this::shown);

        dispenser.setItem(1, new ItemStack(Material.DIAMOND));

        machine.onInteract(player, clicked);

        Assertions.assertEquals(1, inside(Material.SUGAR), this::shown);
        Assertions.assertEquals(2, inside(Material.DIAMOND), this::shown);
    }
}
