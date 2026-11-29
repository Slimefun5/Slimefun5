package me.mrCookieSlime.Slimefun.api.inventory;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.Set;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;

import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.HumanEntity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

import io.github.bakedlibs.dough.inventory.InvUtils;
import io.github.bakedlibs.dough.items.CustomItemStack;
import io.github.bakedlibs.dough.items.ItemUtils;
import io.github.thebusybiscuit.slimefun5.core.services.localization.MenuSlotStamp;
import io.github.thebusybiscuit.slimefun5.implementation.Slimefun;
import io.github.thebusybiscuit.slimefun5.utils.compatibility.InventoryCompat;
import me.mrCookieSlime.Slimefun.api.item_transport.ItemTransportFlow;
import io.github.thebusybiscuit.slimefun5.utils.itemstack.ItemStackWrapper;

import me.mrCookieSlime.CSCoreLibPlugin.general.Inventory.ChestMenu;

// This class will be deprecated, relocated and rewritten in a future version.
public class DirtyChestMenu extends ChestMenu {

    protected final BlockMenuPreset preset;
    protected int changes = 1;

    public DirtyChestMenu(@Nonnull BlockMenuPreset preset) {
        super(preset.getTitle());

        this.preset = preset;
    }

    /**
     * This method checks whether this {@link DirtyChestMenu} is currently viewed by a {@link Player}.
     *
     * @return Whether anyone is currently viewing this {@link Inventory}
     */
    public boolean hasViewer() {
        Inventory inv = toInventory();
        return inv != null && !inv.getViewers().isEmpty();
    }

    public void markDirty() {
        changes++;
    }

    public boolean isDirty() {
        return changes > 0;
    }

    /**
     * Marks this menu as saved (no unsaved changes). {@code BlockMenu.save()}/{@code UniversalBlockMenu.save()}
     * reset {@link #changes} inline after a file write; a backend that persists a menu WITHOUT going through
     * those (e.g. the JDBC backend serializing it to the DB) calls this after a successful flush so the menu
     * is not needlessly re-persisted every autosave.
     */
    public void resetDirty() {
        changes = 0;
    }

    public int getUnsavedChanges() {
        return changes;
    }

    @Nonnull
    public BlockMenuPreset getPreset() {
        return preset;
    }

    public boolean canOpen(Block b, Player p) {
        return preset.canOpen(b, p);
    }

    /**
     * The slots cargo may take {@code item} from but never put it into, which only the machine itself fills.
     * A player may take from them and never place into them.
     */
    @Nonnull
    public int[] getOutputOnlySlots(@Nonnull ItemStack item) {
        Set<Integer> outputs = transportSlots(ItemTransportFlow.WITHDRAW, item);
        outputs.removeAll(transportSlots(ItemTransportFlow.INSERT, item));
        return outputs.stream().mapToInt(Integer::intValue).toArray();
    }

    /** The slots cargo may put {@code item} into, in the order cargo fills them. */
    @Nonnull
    public int[] getInputSlots(@Nonnull ItemStack item) {
        return transportSlots(ItemTransportFlow.INSERT, item).stream().mapToInt(Integer::intValue).toArray();
    }

    private Set<Integer> transportSlots(ItemTransportFlow flow, ItemStack item) {
        Set<Integer> slots = new LinkedHashSet<>();
        addAll(slots, preset.getSlotsAccessedByItemTransport(this, flow, item));
        addAll(slots, preset.getSlotsAccessedByItemTransport(flow));
        return slots;
    }

    private static void addAll(Set<Integer> slots, @Nullable int[] declared) {
        if (declared != null) {
            for (int slot : declared) {
                slots.add(slot);
            }
        }
    }

    @Override
    public void open(Player... players) {
        super.open(players);

        // The Inventory will likely be modified soon
        markDirty();
    }

    public void close() {
        for (HumanEntity human : new ArrayList<>(toInventory().getViewers())) {
            human.closeInventory();
        }
    }

    public boolean fits(@Nonnull ItemStack item, int... slots) {
        for (int slot : slots) {
            // A small optimization for empty slots
            if (getItemInSlot(slot) == null) {
                return true;
            }
        }

        return InvUtils.fits(toInventory(), ItemStackWrapper.wrap(item), slots);
    }

    /**
     * Adds given {@link ItemStack} to any of the given inventory slots.
     * Items will be added to the inventory slots based on their order in the function argument.
     * Items will be added either to any empty inventory slots or any partially filled slots, in which case
     * as many items as can fit will be added to that specific spot.
     *
     * @param item
     *            {@link ItemStack} to be added to the inventory
     * @param slots
     *            Numbers of slots to add the {@link ItemStack} to
     * @return {@link ItemStack} with any items that did not fit into the inventory
     *         or null when everything had fit
     */
    @Nullable
    public ItemStack pushItem(ItemStack item, int... slots) {
        if (item == null || item.getType() == Material.AIR) {
            throw new IllegalArgumentException("Cannot push null or AIR");
        }

        ItemStackWrapper wrapper = null;
        int amount = item.getAmount();

        for (int slot : slots) {
            if (amount <= 0) {
                break;
            }

            ItemStack stack = getItemInSlot(slot);

            if (stack == null) {
                replaceExistingItem(slot, item);
                return null;
            } else {
                int maxStackSize = Math.min(stack.getMaxStackSize(), toInventory().getMaxStackSize());
                if (stack.getAmount() < maxStackSize) {
                    if (wrapper == null) {
                        wrapper = ItemStackWrapper.wrap(item);
                    }

                    if (canMerge(wrapper, stack)) {
                        amount -= (maxStackSize - stack.getAmount());
                        stack.setAmount(Math.min(stack.getAmount() + item.getAmount(), maxStackSize));
                        item.setAmount(amount);
                    }
                }
            }
        }

        if (amount > 0) {
            return CustomItemStack.create(item, amount);
        } else {
            return null;
        }
    }

    /**
     * @implNote dough's {@link ItemUtils#canStack} ignores the Slimefun id, so without the id check a vanilla
     *           stack renamed to an id would merge into the real item and come back out as it (see #14).
     */
    private static boolean canMerge(@Nonnull ItemStack pushed, @Nonnull ItemStack stack) {
        return ItemUtils.canStack(pushed, stack) && Slimefun.getItemDataService().getItemData(pushed).equals(Slimefun.getItemDataService().getItemData(stack));
    }

    public void consumeItem(int slot) {
        consumeItem(slot, 1);
    }

    public void consumeItem(int slot, int amount) {
        consumeItem(slot, amount, false);
    }

    /** Through {@link InventoryCompat#consumeSlot}: a menu is a real server inventory, so its stacks are live mirrors. */
    public void consumeItem(int slot, int amount, boolean replaceConsumables) {
        InventoryCompat.consumeSlot(toInventory(), slot, amount, replaceConsumables);
        markDirty();
    }

    @Override
    public void replaceExistingItem(int slot, ItemStack item) {
        replaceExistingItem(slot, item, true);
    }

    public void replaceExistingItem(int slot, ItemStack item, boolean event) {
        if (event) {
            ItemStack previous = getItemInSlot(slot);
            item = preset.onItemStackChange(this, slot, previous, item);
        }

        super.replaceExistingItem(slot, MenuSlotStamp.apply(item, preset.getID(), slot));
        markDirty();
    }

}

