package io.github.thebusybiscuit.slimefun5.utils.compatibility;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockito.Mockito;

class InventoryCompatRemoveItemTest {

    private Inventory slots;

    @BeforeEach
    void setUp() {
        MockBukkit.mock();
        slots = Bukkit.createInventory(null, 9);
    }

    @AfterEach
    void tearDown() {
        MockBukkit.unmock();
    }

    /**
     * An inventory whose stacks behave like 1.8 to 1.10 mirrors: changing a stack it handed out does not change the
     * slot, only {@code setItem} does.
     */
    private Inventory legacyMirror() {
        Inventory mirror = Mockito.mock(Inventory.class);
        Mockito.when(mirror.getSize()).thenReturn(slots.getSize());
        Mockito.when(mirror.getItem(Mockito.anyInt())).thenAnswer(call -> {
            ItemStack item = slots.getItem(call.getArgument(0));
            return item == null ? null : item.clone();
        });
        Mockito.doAnswer(call -> {
            slots.setItem(call.getArgument(0), call.getArgument(1));
            return null;
        }).when(mirror).setItem(Mockito.anyInt(), Mockito.any());
        return mirror;
    }

    @Test
    void theAmountIsTakenAcrossSlotsAndEmptiedSlotsAreCleared() {
        slots.setItem(0, new ItemStack(Material.IRON_INGOT, 2));
        slots.setItem(1, new ItemStack(Material.GOLD_INGOT, 5));
        slots.setItem(2, new ItemStack(Material.IRON_INGOT, 3));

        boolean removed = InventoryCompat.removeItem(legacyMirror(), 4, true, item -> item.getType() == Material.IRON_INGOT);

        Assertions.assertTrue(removed);
        Assertions.assertNull(slots.getItem(0));
        Assertions.assertEquals(5, slots.getItem(1).getAmount());
        Assertions.assertEquals(1, slots.getItem(2).getAmount());
    }

    @Test
    void tooFewItemsTakesWhatThereIsAndSaysSo() {
        slots.setItem(0, new ItemStack(Material.IRON_INGOT, 2));

        boolean removed = InventoryCompat.removeItem(legacyMirror(), 3, true, item -> item.getType() == Material.IRON_INGOT);

        Assertions.assertFalse(removed);
        Assertions.assertNull(slots.getItem(0));
    }

    @Test
    void aConsumedBucketLeavesItsEmptyBucket() {
        slots.setItem(0, new ItemStack(Material.WATER_BUCKET));

        InventoryCompat.removeItem(legacyMirror(), 1, true, item -> item.getType() == Material.WATER_BUCKET);

        Assertions.assertEquals(Material.BUCKET, slots.getItem(0).getType());
    }
}
