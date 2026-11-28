package io.github.thebusybiscuit.slimefun5.core.attributes;

import java.util.Map;

import javax.annotation.Nonnull;

import org.bukkit.Location;
import org.bukkit.inventory.ItemStack;

import io.github.thebusybiscuit.slimefun5.api.items.SlimefunItem;

/**
 * A {@link SlimefunItem} whose block keeps items as a number rather than as stacks in its menu slots, such as a
 * storage unit that holds millions of one item.
 */
public interface VirtualItemStorage extends ItemAttribute {

    /**
     * Every kind of item the block at {@code location} holds as a number, each key a stack of amount 1 and each
     * value how many. A stack that sits in one of the block's menu slots is not part of it.
     *
     * @implNote Read on the main thread, with no side effects; the in-server checks count it to tell items a
     *           click moved into storage from items it destroyed.
     */
    @Nonnull
    Map<ItemStack, Long> getVirtuallyStored(@Nonnull Location location);
}
