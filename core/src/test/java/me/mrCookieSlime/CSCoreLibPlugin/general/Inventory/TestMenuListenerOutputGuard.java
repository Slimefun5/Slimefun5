package me.mrCookieSlime.CSCoreLibPlugin.general.Inventory;

import java.util.Arrays;

import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;

import io.github.thebusybiscuit.slimefun5.implementation.Slimefun;
import me.mrCookieSlime.Slimefun.api.inventory.BlockMenuPreset;
import me.mrCookieSlime.Slimefun.api.inventory.DirtyChestMenu;
import me.mrCookieSlime.Slimefun.api.item_transport.ItemTransportFlow;

/**
 * @implNote The click paths of the guard read the event's view, which MockBukkit cannot answer against core's
 *           1.8 API; the version harness's {@code output-slot} check covers them on every version.
 */
class TestMenuListenerOutputGuard {

    private static final int[] INPUTS = {1, 2};
    private static final int[] OUTPUTS = {6, 7};

    @BeforeAll
    public static void load() {
        MockBukkit.mock();
        MockBukkit.load(Slimefun.class);
    }

    @AfterAll
    public static void unload() {
        MockBukkit.unmock();
    }

    /** A machine whose cargo inserts into 1 and 2 and withdraws from 1, 2, 6 and 7, as an input slot may be emptied too. */
    private static DirtyChestMenu machine(String id) {
        BlockMenuPreset preset = new BlockMenuPreset(id, "Output guard test", false) {

            @Override
            public void init() {
                addItem(0, new ItemStack(Material.STONE), (player, slot, item, action) -> false);
            }

            @Override
            public boolean canOpen(Block block, Player player) {
                return true;
            }

            @Override
            public int[] getSlotsAccessedByItemTransport(ItemTransportFlow flow) {
                return flow == ItemTransportFlow.INSERT ? INPUTS : new int[] {1, 2, 6, 7};
            }
        };
        return new DirtyChestMenu(preset);
    }

    @Test
    void outputOnlySlotsAreTheWithdrawSlotsCargoNeverInsertsInto() {
        DirtyChestMenu menu = machine("OUTPUT_GUARD_SLOTS");

        Assertions.assertArrayEquals(OUTPUTS, menu.getOutputOnlySlots(new ItemStack(Material.IRON_INGOT)));
        Assertions.assertArrayEquals(INPUTS, menu.getInputSlots(new ItemStack(Material.IRON_INGOT)));
    }

    @Test
    void aDragOntoAnOutputSlotIsRefusedAndOneOntoInputsIsNot() {
        DirtyChestMenu menu = machine("OUTPUT_GUARD_DRAG");
        int topSize = 9;
        ItemStack dragged = new ItemStack(Material.IRON_INGOT, 4);

        Assertions.assertTrue(MenuListener.dragTouchesOutputSlot(Arrays.asList(2, 7), topSize, menu, dragged));
        Assertions.assertFalse(MenuListener.dragTouchesOutputSlot(Arrays.asList(1, 2, topSize + 3), topSize, menu, dragged));
        Assertions.assertFalse(MenuListener.dragTouchesOutputSlot(Arrays.asList(7), topSize, menu, null));
    }
}
