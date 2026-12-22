package io.github.thebusybiscuit.slimefun5.implementation.items.autocrafters;

import java.util.List;
import java.util.Objects;

import javax.annotation.Nonnull;

import org.bukkit.Material;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

/** What an {@link Inventory} would hold after a craft, worked out on copies and written back only when it all fits. */
final class InventoryDraft {

    private final Inventory inventory;
    private final ItemStack[] slots;

    InventoryDraft(@Nonnull Inventory inventory) {
        this.inventory = inventory;
        this.slots = copyOf(inventory.getContents());
    }

    private static ItemStack[] copyOf(ItemStack[] contents) {
        ItemStack[] copies = new ItemStack[contents.length];

        for (int slot = 0; slot < contents.length; slot++) {
            copies[slot] = isEmpty(contents[slot]) ? null : contents[slot].clone();
        }

        return copies;
    }

    private static boolean isEmpty(ItemStack item) {
        return item == null || item.getType() == Material.AIR || item.getAmount() <= 0;
    }

    /** Leaves {@code amount} of the stack in {@code slot} and returns what was taken from it. */
    @Nonnull
    ItemStack reduceTo(int slot, int amount) {
        ItemStack taken = slots[slot].clone();
        taken.setAmount(slots[slot].getAmount() - amount);

        if (amount > 0) {
            slots[slot].setAmount(amount);
        } else {
            slots[slot] = null;
        }

        return taken;
    }

    /** Whether all of {@code items} found room. */
    boolean addAll(@Nonnull List<ItemStack> items) {
        for (ItemStack item : items) {
            int left = fillEmptySlots(item, topUpStacks(item));

            if (left > 0) {
                return false;
            }
        }

        return true;
    }

    private int topUpStacks(ItemStack item) {
        int left = item.getAmount();

        for (ItemStack stack : slots) {
            if (left > 0 && stack != null && stack.isSimilar(item)) {
                int added = Math.max(0, Math.min(left, stackSizeOf(item) - stack.getAmount()));
                stack.setAmount(stack.getAmount() + added);
                left -= added;
            }
        }

        return left;
    }

    private int fillEmptySlots(ItemStack item, int amount) {
        int left = amount;

        for (int slot = 0; slot < slots.length && left > 0; slot++) {
            if (slots[slot] == null) {
                slots[slot] = item.clone();
                slots[slot].setAmount(Math.min(left, stackSizeOf(item)));
                left -= slots[slot].getAmount();
            }
        }

        return left;
    }

    private int stackSizeOf(ItemStack item) {
        return Math.max(1, Math.min(item.getMaxStackSize(), inventory.getMaxStackSize()));
    }

    /**
     * Writes every changed slot back.
     *
     * @implNote Through {@code setItem}, as on 1.8 to 1.10 a stack the inventory handed out cannot empty its slot.
     */
    void apply() {
        for (int slot = 0; slot < slots.length; slot++) {
            if (!Objects.equals(slots[slot], inventory.getItem(slot))) {
                inventory.setItem(slot, slots[slot]);
            }
        }
    }
}
