package io.github.thebusybiscuit.slimefun5.core.handlers;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import javax.annotation.ParametersAreNonnullByDefault;

import org.bukkit.Location;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Item;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

import io.github.thebusybiscuit.slimefun5.api.items.SlimefunItem;
import io.github.thebusybiscuit.slimefun5.implementation.Slimefun;

import me.mrCookieSlime.CSCoreLibPlugin.Configuration.Config;
import me.mrCookieSlime.Slimefun.api.BlockStorage;
import me.mrCookieSlime.Slimefun.api.inventory.BlockMenu;

/**
 * Calls the {@link BlockBreakHandler} of a block that is about to go. When the handler throws, the block has to stay, and
 * what the handler did until then is undone: its contents and data are put back and what it dropped is taken away.
 * Letting the block go would lose its contents, and only keeping it would let a player collect the same drops again and
 * again.
 */
public final class BlockBreakAttempt {

    private static final double DROP_RADIUS = 2;

    private final Block block;
    private final Location location;
    private final BlockState state;
    private final Map<String, String> data;
    private final ItemStack[] contents;
    private final Set<UUID> itemsAround;
    private final List<ItemStack> drops;
    private final int dropsBefore;
    private final boolean deletedAnyway;

    private BlockBreakAttempt(Block block, List<ItemStack> drops) {
        this.block = block;
        this.location = block.getLocation();
        this.state = block.getState();
        this.data = readData();
        this.contents = copyContents(findMenu());
        this.itemsAround = itemsAround().map(Entity::getUniqueId).collect(Collectors.toSet());
        this.drops = drops;
        this.dropsBefore = drops.size();
        this.deletedAnyway = Slimefun.getTickerTask().isDeletedSoon(location);
    }

    /**
     * @param drops
     *            The list the handler may add to, which is as before when it throws
     * @param action
     *            What to call on the handler
     *
     * @return Whether the block may go, which it may as well when it has no handler
     */
    @ParametersAreNonnullByDefault
    public static boolean run(SlimefunItem item, Block block, List<ItemStack> drops, Consumer<BlockBreakHandler> action) {
        boolean[] failed = { false };

        item.callItemHandler(BlockBreakHandler.class, handler -> {
            BlockBreakAttempt attempt = new BlockBreakAttempt(block, drops);

            try {
                action.accept(handler);
            } catch (Exception | LinkageError x) {
                failed[0] = true;
                attempt.undo();
                throw x;
            }
        });

        return !failed[0];
    }

    private void undo() {
        drops.subList(dropsBefore, drops.size()).clear();
        itemsAround().filter(item -> !itemsAround.contains(item.getUniqueId())).forEach(Entity::remove);

        if (!deletedAnyway) {
            Slimefun.getTickerTask().cancelDelete(location);
        }

        if (block.getType() != state.getType()) {
            state.update(true, false);
        }

        restoreData();
        restoreContents();
    }

    private Map<String, String> readData() {
        Config config = BlockStorage.getLocationInfo(location);
        Map<String, String> values = new HashMap<>();

        for (String key : config.getKeys()) {
            values.put(key, config.getString(key));
        }

        return values;
    }

    private void restoreData() {
        if (data.containsKey("id") && !BlockStorage.hasBlockInfo(location)) {
            BlockStorage.addBlockInfo(location, "id", data.get("id"), true);
        }

        Map<String, String> changed = readData();
        changed.keySet().removeAll(data.keySet());
        changed.keySet().forEach(key -> BlockStorage.addBlockInfo(location, key, null));
        data.forEach((key, value) -> BlockStorage.addBlockInfo(location, key, value));
    }

    @Nullable
    private BlockMenu findMenu() {
        return BlockStorage.hasInventory(block) ? BlockStorage.getInventory(block) : null;
    }

    @Nonnull
    private static ItemStack[] copyContents(@Nullable BlockMenu menu) {
        ItemStack[] copies = menu == null ? new ItemStack[0] : menu.toInventory().getContents();

        for (int slot = 0; slot < copies.length; slot++) {
            copies[slot] = copies[slot] == null ? null : copies[slot].clone();
        }

        return copies;
    }

    private void restoreContents() {
        BlockMenu menu = findMenu();

        if (menu != null && contents.length > 0) {
            Inventory inventory = menu.toInventory();

            for (int slot = 0; slot < contents.length; slot++) {
                inventory.setItem(slot, contents[slot]);
            }

            menu.markDirty();
        }
    }

    private Stream<Item> itemsAround() {
        return location.getWorld().getNearbyEntities(location, DROP_RADIUS, DROP_RADIUS, DROP_RADIUS).stream().filter(Item.class::isInstance).map(Item.class::cast);
    }
}
