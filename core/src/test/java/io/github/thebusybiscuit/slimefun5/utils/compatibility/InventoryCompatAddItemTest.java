package io.github.thebusybiscuit.slimefun5.utils.compatibility;

import java.util.HashMap;
import java.util.Map;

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

class InventoryCompatAddItemTest {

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
     * An inventory that adds as 1.20.5 and 1.20.6 do: a whole stack goes into the first empty slot, which then cuts
     * it to the item's own stack size.
     */
    private Inventory cuttingOversizedStacks() {
        Inventory cutting = Mockito.mock(Inventory.class);
        Mockito.when(cutting.addItem(Mockito.any(ItemStack[].class))).thenAnswer(call -> {
            Map<Integer, ItemStack> leftovers = new HashMap<>();
            ItemStack[] added = (ItemStack[]) call.getRawArguments()[0];
            for (int index = 0; index < added.length; index++) {
                ItemStack stack = added[index].clone();
                int empty = slots.firstEmpty();
                if (empty == -1) {
                    leftovers.put(index, stack);
                } else {
                    stack.setAmount(Math.min(stack.getAmount(), stack.getMaxStackSize()));
                    slots.setItem(empty, stack);
                }
            }
            return leftovers;
        });
        return cutting;
    }

    @Test
    void anUnstackableItemArrivesWhole() {
        InventoryCompat.addItem(cuttingOversizedStacks(), new ItemStack(Material.POTION, 4));

        Assertions.assertEquals(4, total(Material.POTION));
    }

    @Test
    void whatFindsNoSlotIsReturned() {
        for (int slot = 0; slot < 7; slot++) {
            slots.setItem(slot, new ItemStack(Material.STONE));
        }

        Map<Integer, ItemStack> leftovers = InventoryCompat.addItem(cuttingOversizedStacks(), new ItemStack(Material.POTION, 4));

        Assertions.assertEquals(2, total(Material.POTION));
        Assertions.assertEquals(2, leftovers.values().stream().mapToInt(ItemStack::getAmount).sum());
    }

    private int total(Material material) {
        int total = 0;
        for (ItemStack stack : slots.getContents()) {
            if (stack != null && stack.getType() == material) {
                total += stack.getAmount();
            }
        }
        return total;
    }
}
