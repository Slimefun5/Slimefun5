package io.github.thebusybiscuit.slimefun5.implementation.tasks;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;

import javax.annotation.Nonnull;
import javax.annotation.ParametersAreNonnullByDefault;

import org.bukkit.Location;

import io.github.bakedlibs.dough.blocks.BlockPosition;
import io.github.thebusybiscuit.slimefun5.api.SlimefunAddon;
import io.github.thebusybiscuit.slimefun5.api.items.SlimefunItem;
import io.github.thebusybiscuit.slimefun5.implementation.Slimefun;

/**
 * What called something this server does not have, which happens when an addon was built against another Slimefun than
 * the one running. Every block of an addon's item fails alike until an update, so none of them is ticked again, and none
 * of them is at fault. An item of Slimefun itself fails over what stands beside it, so only that one block stops.
 */
final class MismatchedItems {

    private final Set<SlimefunItem> items = ConcurrentHashMap.newKeySet();
    private final Set<Location> blocks = ConcurrentHashMap.newKeySet();
    private final Set<String> reportedAddons = ConcurrentHashMap.newKeySet();

    @ParametersAreNonnullByDefault
    boolean contains(SlimefunItem item, Location l) {
        return items.contains(item) || blocks.contains(l);
    }

    @ParametersAreNonnullByDefault
    void add(SlimefunItem item, Location l, LinkageError error) {
        if (item.getAddon() instanceof Slimefun) {
            addBlock(item, l, error);
        } else if (items.add(item)) {
            report(item, error);
        }
    }

    /** Lets the block that now stands at the {@link Location} tick. */
    void forget(@Nonnull Location l) {
        blocks.remove(l);
    }

    private void addBlock(SlimefunItem item, Location l, LinkageError error) {
        if (blocks.add(l)) {
            Slimefun.logger().log(Level.SEVERE, error, () -> item.getId() + " at " + new BlockPosition(l) + " stopped working (" + error
                + "). A block of an addon beside it may not match this Slimefun, which the lines below name. Nothing is deleted. "
                + "Update that addon, or place this block again without the other one.");
        }
    }

    private void report(SlimefunItem item, LinkageError error) {
        if (reportedAddons.add(item.getAddon().getName())) {
            Slimefun.logger().log(Level.SEVERE, error, () -> describe(item, error));
        } else {
            Slimefun.logger().log(Level.SEVERE, () -> item.getId() + " of " + item.getAddon().getName() + " stopped working too (" + error + ")");
        }
    }

    @Nonnull
    private static String describe(@Nonnull SlimefunItem item, @Nonnull LinkageError error) {
        SlimefunAddon addon = item.getAddon();

        return addon.getName() + " v" + addon.getPluginVersion() + " needs something that is missing here, with Slimefun v" + Slimefun.getVersion()
            + " (" + error + "). Its item " + item.getId() + " stopped working, and others of it may follow. Their blocks and contents are kept, "
            + "but do not break them until then: breaking one can fail for the same reason and lose its contents. "
            + "Update Slimefun and " + addon.getName() + ", then restart the server.";
    }
}
