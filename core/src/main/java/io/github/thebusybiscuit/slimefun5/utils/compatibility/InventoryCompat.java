package io.github.thebusybiscuit.slimefun5.utils.compatibility;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;

import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;

import io.github.bakedlibs.dough.items.ItemUtils;

/**
 * Java-8 universal port: {@code Inventory#getStorageContents()} is 1.9+. Reached reflectively, falling
 * back to {@code getContents()} on older servers (equivalent for the non-player inventories Slimefun
 * uses it on).
 */
public final class InventoryCompat {

    private InventoryCompat() {}

    /**
     * Consumes {@code amount} from the {@link ItemStack} in {@code slot} of a real (container-backed)
     * {@link Inventory} and writes the decremented - or emptied - result back through
     * {@link Inventory#setItem(int, ItemStack)}.
     * <p>
     * dough's {@link ItemUtils#consumeItem(ItemStack, int, boolean)} empties a stack with
     * {@code setAmount(0)}, but on MC 1.8-1.10 {@code CraftItemStack#setAmount(0)} only nulls the mirror's
     * handle and does <em>not</em> clear the backing NMS slot (fixed by Mojang in 1.11+). Consuming the last
     * item of a live container mirror there silently leaves it in place - an infinite duplication. Cloning the
     * slot, consuming the clone, then re-setting the slot rebuilds the NMS slot and behaves identically on
     * every version. A Slimefun menu is a real server inventory too, so {@code DirtyChestMenu#consumeItem}
     * consumes through here.
     */
    public static void consumeSlot(@Nonnull Inventory inventory, int slot, int amount, boolean replaceConsumables) {
        ItemStack item = inventory.getItem(slot);

        if (item == null || item.getType() == Material.AIR) {
            return;
        }

        ItemStack clone = item.clone();
        ItemUtils.consumeItem(clone, amount, replaceConsumables);
        inventory.setItem(slot, isEmptied(clone) ? null : clone);
    }

    /**
     * The plain containers that using up all of {@code item} leaves, one for each, such as a bucket of a lava bucket.
     *
     * @return the containers, or {@code null} when the item leaves none
     */
    @Nullable
    public static ItemStack emptyContainerOf(@Nonnull ItemStack item) {
        ItemStack container = item.clone();
        container.setAmount(1);
        ItemUtils.consumeItem(container, 1, true);

        return isEmptied(container) ? null : new ItemStack(container.getType(), item.getAmount());
    }

    /**
     * Consumes {@code amount} of the stacks {@code predicate} accepts, slot by slot through
     * {@link #consumeSlot(Inventory, int, int, boolean)}, in place of dough's {@code InvUtils#removeItem}, which
     * empties live mirrors with {@code setAmount(0)} and so takes nothing on 1.8 to 1.10.
     *
     * @return whether the whole amount was taken; with too few items, what there was is taken anyway
     */
    public static boolean removeItem(@Nonnull Inventory inventory, int amount, boolean replaceConsumables, @Nonnull Predicate<ItemStack> predicate) {
        int removed = 0;
        for (int slot = 0; slot < inventory.getSize() && removed < amount; slot++) {
            ItemStack item = inventory.getItem(slot);
            if (item != null && item.getAmount() > 0 && predicate.test(item)) {
                int taken = Math.min(item.getAmount(), amount - removed);
                consumeSlot(inventory, slot, taken, replaceConsumables);
                removed += taken;
            }
        }
        return removed >= amount;
    }

    /**
     * Consumes {@code amount} from the {@link ItemStack} held in the given hand and writes the result back
     * through the hand API ({@link HandCompat}), for the same 1.8-1.10 {@code setAmount(0)} reason as
     * {@link #consumeSlot(Inventory, int, int, boolean)}. The event's item mirror is never mutated; the
     * player's actual hand stack is decremented (or replaced with a consumable leftover / cleared) and set
     * back explicitly, which rebuilds the NMS slot on every version.
     */
    public static void consumeHeldItem(@Nonnull Player player, @Nullable EquipmentSlot hand, int amount, boolean replaceConsumables) {
        PlayerInventory inventory = player.getInventory();
        boolean offHand = HandCompat.OFF_HAND != null && hand == HandCompat.OFF_HAND;
        ItemStack held = offHand ? HandCompat.getOffHand(inventory) : HandCompat.getMainHand(inventory);

        if (held == null || held.getType() == Material.AIR) {
            return;
        }

        ItemStack clone = held.clone();
        ItemUtils.consumeItem(clone, amount, replaceConsumables);
        ItemStack result = isEmptied(clone) ? null : clone;

        if (offHand) {
            HandCompat.setOffHand(inventory, result);
        } else {
            HandCompat.setMainHand(inventory, result);
        }
    }

    /**
     * Adds {@code item} in stacks no larger than the item stacks to.
     *
     * @implNote 1.20.5 and 1.20.6 put a whole stack into one empty slot and then cut it to the item's own stack size,
     *           so four potions added at once arrive as one.
     *
     * @return what found no slot
     */
    @Nonnull
    public static Map<Integer, ItemStack> addItem(@Nonnull Inventory inventory, @Nonnull ItemStack item) {
        int stackSize = Math.max(1, item.getMaxStackSize());
        List<ItemStack> stacks = new ArrayList<>();

        for (int left = item.getAmount(); left > 0; left -= stackSize) {
            ItemStack stack = item.clone();
            stack.setAmount(Math.min(left, stackSize));
            stacks.add(stack);
        }

        return inventory.addItem(stacks.toArray(new ItemStack[0]));
    }

    /** Whether a stack was fully consumed (empty type or non-positive amount) and should clear its slot. */
    private static boolean isEmptied(@Nonnull ItemStack item) {
        return item.getType() == Material.AIR || item.getAmount() <= 0;
    }

    public static ItemStack[] getStorageContents(Inventory inventory) {
        Object result = ReflectionCompat.invoke(inventory, "getStorageContents");
        return result instanceof ItemStack[] ? (ItemStack[]) result : inventory.getContents();
    }

    /**
     * {@code Inventory#isEmpty()} is 1.20+. Falls back to scanning {@code getContents()} for any non-null,
     * non-air stack on older servers.
     */
    public static boolean isEmpty(Inventory inventory) {
        Object result = ReflectionCompat.invoke(inventory, "isEmpty");

        if (result instanceof Boolean) {
            return (Boolean) result;
        }

        for (ItemStack item : inventory.getContents()) {
            if (item != null && item.getType() != org.bukkit.Material.AIR) {
                return false;
            }
        }

        return true;
    }
}
