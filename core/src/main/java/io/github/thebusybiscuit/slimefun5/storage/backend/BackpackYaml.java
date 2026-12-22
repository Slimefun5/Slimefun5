package io.github.thebusybiscuit.slimefun5.storage.backend;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Level;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import javax.annotation.ParametersAreNonnullByDefault;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.inventory.ItemStack;

import io.github.bakedlibs.dough.common.CommonPatterns;
import io.github.thebusybiscuit.slimefun5.api.player.PlayerBackpack;
import io.github.thebusybiscuit.slimefun5.implementation.Slimefun;

/**
 * Reads and writes the items of a {@link PlayerBackpack}. An item this server cannot read is not in the backpack but is
 * written back as it was, beside the slots, and returns to a free slot once a server can read it.
 */
public final class BackpackYaml {

    private static final String UNREADABLE = "unreadable";

    private final String slotSection;

    /**
     * @param slotSection
     *            The section that holds the slots, or {@code null} when they stand beside the unreadable items
     */
    public BackpackYaml(@Nullable String slotSection) {
        this.slotSection = slotSection;
    }

    @Nonnull
    @ParametersAreNonnullByDefault
    public PlayerBackpack read(UUID owner, int id, int size, ConfigurationSection parsed, Map<String, Object> raw) {
        if (size < 9) {
            throw new IllegalArgumentException("A backpack has at least 9 slots, not " + size);
        }

        Map<String, Object> rawSlots = slotSection == null ? raw : RawYaml.asMap(raw.get(slotSection));
        HashMap<Integer, ItemStack> items = new HashMap<>();
        Map<Integer, Object> unreadable = new HashMap<>();

        for (int slot = 0; slot < size; slot++) {
            ItemStack item = parsed.getItemStack(pathOf(slot));

            if (item != null) {
                items.put(slot, item);
            } else if (rawSlots.get(String.valueOf(slot)) != null) {
                unreadable.put(slot, rawSlots.get(String.valueOf(slot)));
            }
        }

        restoreReadable(size, parsed, RawYaml.asMap(raw.get(UNREADABLE)), items, unreadable);

        if (!unreadable.isEmpty()) {
            Slimefun.logger().log(Level.WARNING, "Backpack \"{0}\" of Player \"{1}\" holds {2} item(s) this server cannot read. They are kept and return once it can.", new Object[] { id, owner, unreadable.size() });
        }

        PlayerBackpack backpack = PlayerBackpack.load(owner, id, size, items);
        backpack.getUnreadableItems().putAll(unreadable);
        return backpack;
    }

    private void restoreReadable(int size, ConfigurationSection parsed, Map<String, Object> rawUnreadable, Map<Integer, ItemStack> items, Map<Integer, Object> unreadable) {
        rawUnreadable.forEach((key, value) -> {
            int slot = CommonPatterns.NUMERIC.matcher(key).matches() ? Integer.parseInt(key) : 0;
            ItemStack item = parsed.getItemStack(UNREADABLE + '.' + key);
            int freeSlot = item == null ? size : freeSlot(items, unreadable, size);

            if (freeSlot < size) {
                items.put(freeSlot, item);
            } else {
                while (unreadable.containsKey(slot)) {
                    slot++;
                }

                unreadable.put(slot, value);
            }
        });
    }

    private static int freeSlot(Map<Integer, ItemStack> items, Map<Integer, Object> unreadable, int size) {
        int slot = 0;

        while (slot < size && (items.containsKey(slot) || unreadable.containsKey(slot))) {
            slot++;
        }

        return slot;
    }

    @ParametersAreNonnullByDefault
    public void write(PlayerBackpack backpack, ConfigurationSection target) {
        for (int slot = 0; slot < backpack.getSize(); slot++) {
            target.set(pathOf(slot), backpack.getInventory().getItem(slot));
        }

        target.set(UNREADABLE, null);
        backpack.getUnreadableItems().forEach((slot, value) -> target.set(UNREADABLE + '.' + slot, value));
    }

    private String pathOf(int slot) {
        return slotSection == null ? String.valueOf(slot) : slotSection + '.' + slot;
    }
}
