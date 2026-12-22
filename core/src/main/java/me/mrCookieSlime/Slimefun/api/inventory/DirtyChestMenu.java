package me.mrCookieSlime.Slimefun.api.inventory;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;

import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.HumanEntity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

import io.github.bakedlibs.dough.items.CustomItemStack;
import io.github.thebusybiscuit.slimefun5.core.services.localization.MenuSlotStamp;
import io.github.thebusybiscuit.slimefun5.utils.compatibility.InventoryCompat;
import me.mrCookieSlime.Slimefun.api.item_transport.ItemTransportFlow;
import io.github.thebusybiscuit.slimefun5.utils.itemstack.ItemStackWrapper;

import me.mrCookieSlime.CSCoreLibPlugin.general.Inventory.ChestMenu;

// This class will be deprecated, relocated and rewritten in a future version.
public class DirtyChestMenu extends ChestMenu {

    protected final BlockMenuPreset preset;
    protected int changes = 1;
    private final Map<Integer, Object> unreadableItems = new HashMap<>();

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

    public synchronized void markDirty() {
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

    /**
     * Marks as saved what had changed when the menu was written.
     *
     * @param written
     *            The {@link #getUnsavedChanges()} before the write, since the menu may have changed during it
     */
    public synchronized void markSaved(int written) {
        changes = Math.max(0, changes - written);
    }

    public int getUnsavedChanges() {
        return changes;
    }

    /** The stored form of the items this server cannot read, by the slot each was in. They are saved with the menu. */
    @Nonnull
    public Map<Integer, Object> getUnreadableItems() {
        return unreadableItems;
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

        return InventoryFit.fits(toInventory(), ItemStackWrapper.wrap(item), slots);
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

                    if (InventoryFit.canMerge(wrapper, stack)) {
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

    public void consumeItem(int slot) {
        consumeItem(slot, 1);
    }

    public void consumeItem(int slot, int amount) {
        consumeItem(slot, amount, false);
    }

    /** Through {@link InventoryCompat#takeFromSlot}: a menu is a real server inventory, so its stacks are live mirrors. */
    public void consumeItem(int slot, int amount, boolean replaceConsumables) {
        ItemStack containers = InventoryCompat.takeFromSlot(toInventory(), slot, amount, replaceConsumables);
        markDirty();

        if (containers != null) {
            handOut(containers);
        }
    }

    /** Hands out the emptied containers that a slot still in use cannot hold. */
    protected void handOut(@Nonnull ItemStack containers) {
        InventoryCompat.addItem(toInventory(), containers);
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

