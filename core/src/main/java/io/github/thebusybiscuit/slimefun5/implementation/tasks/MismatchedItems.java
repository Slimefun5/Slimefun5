package io.github.thebusybiscuit.slimefun5.implementation.tasks;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;

import javax.annotation.Nonnull;
import javax.annotation.ParametersAreNonnullByDefault;

import io.github.thebusybiscuit.slimefun5.api.SlimefunAddon;
import io.github.thebusybiscuit.slimefun5.api.items.SlimefunItem;
import io.github.thebusybiscuit.slimefun5.implementation.Slimefun;

/**
 * The items that called something this server does not have, which happens when an addon was built against another
 * Slimefun than the one running. Every block of such an item fails alike until an update, so none of them is ticked
 * again, and none of them is at fault.
 */
final class MismatchedItems {

    private final Set<SlimefunItem> items = ConcurrentHashMap.newKeySet();
    private final Set<String> reportedAddons = ConcurrentHashMap.newKeySet();

    boolean contains(@Nonnull SlimefunItem item) {
        return items.contains(item);
    }

    @ParametersAreNonnullByDefault
    void add(SlimefunItem item, LinkageError error) {
        items.add(item);

        if (reportedAddons.add(item.getAddon().getName())) {
            Slimefun.logger().log(Level.SEVERE, error, () -> describe(item, error));
        }
    }

    @Nonnull
    private static String describe(@Nonnull SlimefunItem item, @Nonnull LinkageError error) {
        SlimefunAddon addon = item.getAddon();

        return addon.getName() + " v" + addon.getPluginVersion() + " needs something that is missing here, with Slimefun v" + Slimefun.getVersion()
            + " (" + error + "). Its item " + item.getId() + " stopped working, and others of it may follow. Their blocks and contents are kept. "
            + "Update " + whatToUpdate(addon) + ", then restart the server.";
    }

    @Nonnull
    private static String whatToUpdate(@Nonnull SlimefunAddon addon) {
        return addon instanceof Slimefun ? "Slimefun" : "Slimefun and " + addon.getName();
    }
}
