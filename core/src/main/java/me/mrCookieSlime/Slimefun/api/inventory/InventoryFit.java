package me.mrCookieSlime.Slimefun.api.inventory;

import java.util.HashMap;
import java.util.Map;
import java.util.stream.IntStream;

import javax.annotation.Nonnull;

import org.bukkit.Material;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

import io.github.bakedlibs.dough.inventory.InvUtils;
import io.github.bakedlibs.dough.items.ItemUtils;
import io.github.thebusybiscuit.slimefun5.implementation.Slimefun;

/**
 * Answers "does this output fit" by the same rule {@link DirtyChestMenu#pushItem} merges by.
 *
 * @implNote dough's {@link InvUtils#fits} and {@link InvUtils#fitAll} stack by {@link ItemUtils#canStack}, which
 *           ignores the Slimefun id. A vanilla stack renamed to an id would count as room for the real item, the
 *           guarded merge would then refuse it, and the output would be lost or the machine would stall (see #14).
 */
public final class InventoryFit {

    private InventoryFit() {}

    /**
     * Whether {@code pushed} would be accepted into {@code stack}: they stack, and carry the same Slimefun id.
     */
    static boolean canMerge(@Nonnull ItemStack pushed, @Nonnull ItemStack stack) {
        return ItemUtils.canStack(pushed, stack) && Slimefun.getItemDataService().getItemData(pushed).equals(Slimefun.getItemDataService().getItemData(stack));
    }

    /** As {@link InvUtils#fits}, but a slot only counts when it is empty or holds a stack the merge accepts. */
    public static boolean fits(@Nonnull Inventory inventory, @Nonnull ItemStack item, int... slots) {
        if (!InvUtils.isItemAllowed(item.getType(), inventory.getType())) {
            return false;
        }

        for (int slot : slotsOrAll(inventory, slots)) {
            ItemStack stack = inventory.getItem(slot);

            if (isEmpty(stack) || acceptsMore(inventory, stack, item)) {
                return true;
            }
        }

        return false;
    }

    /** As {@link InvUtils#fitAll}, but with the same slot rule as {@link #fits}. */
    public static boolean fitAll(@Nonnull Inventory inventory, @Nonnull ItemStack[] items, int... slots) {
        int[] candidateSlots = slotsOrAll(inventory, slots);

        if (items.length == 0) {
            return true;
        } else if (items.length == 1) {
            return fits(inventory, items[0], candidateSlots);
        }

        Map<Integer, ItemStack> placed = new HashMap<>();

        for (ItemStack item : items) {
            if (!place(inventory, placed, item, candidateSlots)) {
                return false;
            }
        }

        return true;
    }

    private static boolean place(Inventory inventory, Map<Integer, ItemStack> placed, ItemStack item, int[] slots) {
        for (int slot : slots) {
            ItemStack stack = placed.getOrDefault(slot, inventory.getItem(slot));

            if (isEmpty(stack)) {
                placed.put(slot, item);
                return true;
            } else if (acceptsMore(inventory, stack, item)) {
                ItemStack merged = stack.clone();
                merged.setAmount(stack.getAmount() + item.getAmount());
                placed.put(slot, merged);
                return true;
            }
        }

        return false;
    }

    private static boolean acceptsMore(Inventory inventory, ItemStack stack, ItemStack item) {
        return InvUtils.isValidStackSize(stack, item, inventory) && canMerge(item, stack);
    }

    private static boolean isEmpty(ItemStack stack) {
        return stack == null || stack.getType() == Material.AIR;
    }

    private static int[] slotsOrAll(Inventory inventory, int[] slots) {
        return slots.length == 0 ? IntStream.range(0, inventory.getSize()).toArray() : slots;
    }

}
