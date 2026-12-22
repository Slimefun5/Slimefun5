package io.github.thebusybiscuit.slimefun5.implementation.tasks;

import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;

import javax.annotation.Nonnull;
import javax.annotation.ParametersAreNonnullByDefault;

import org.bukkit.Location;

import io.github.thebusybiscuit.slimefun5.api.ErrorReport;
import io.github.thebusybiscuit.slimefun5.api.SlimefunAddon;
import io.github.thebusybiscuit.slimefun5.api.items.SlimefunItem;
import io.github.thebusybiscuit.slimefun5.implementation.Slimefun;

/**
 * Decides what is not ticked any more after an error. Nothing is ever deleted: a stopped block keeps its contents and
 * ticks again after a restart, or once it is placed again.
 *
 * <ul>
 * <li>An addon's item that calls something this server does not have stops everywhere, since every block of it fails
 * alike until an update. That happens when the addon was built against another Slimefun than the one running.</li>
 * <li>An item of Slimefun itself fails that way over what stands beside it, so only that one block stops.</li>
 * <li>After any other error only the block stops, and only once it failed {@value #TOLERATED_FAILURES} times in a
 * row.</li>
 * </ul>
 */
final class TickerFaults {

    private static final int TOLERATED_FAILURES = 4;

    private final Set<SlimefunItem> stoppedItems = ConcurrentHashMap.newKeySet();
    private final Set<String> reportedAddons = ConcurrentHashMap.newKeySet();
    private final Set<Location> stoppedBlocks = ConcurrentHashMap.newKeySet();
    private final Set<Location> reportedBlocks = ConcurrentHashMap.newKeySet();
    private final Map<Location, Integer> failuresInARow = new ConcurrentHashMap<>();

    @ParametersAreNonnullByDefault
    boolean isStopped(SlimefunItem item, Location l) {
        return stoppedItems.contains(item) || stoppedBlocks.contains(l);
    }

    void succeeded(@Nonnull Location l) {
        failuresInARow.remove(l);
    }

    @ParametersAreNonnullByDefault
    void failed(SlimefunItem item, Location l, Throwable error) {
        if (!(error instanceof LinkageError)) {
            countFailure(item, l, error);
        } else if (item.getAddon() instanceof Slimefun) {
            stopBesideMismatch(item, l, error);
        } else if (stoppedItems.add(item)) {
            reportMismatch(item, error);
        }
    }

    /** Lets the block that now stands at the {@link Location} start anew. */
    void forget(@Nonnull Location l) {
        stoppedBlocks.remove(l);
        reportedBlocks.remove(l);
        failuresInARow.remove(l);
    }

    private void countFailure(SlimefunItem item, Location l, Throwable error) {
        if (reportedBlocks.add(l)) {
            new ErrorReport<>(error, l, item);
        }

        if (failuresInARow.merge(l, 1, Integer::sum) >= TOLERATED_FAILURES && stoppedBlocks.add(l)) {
            Slimefun.logger().log(Level.SEVERE, () -> describe(item, l) + " of " + describe(item.getAddon()) + " failed " + TOLERATED_FAILURES
                + " times in a row and stopped working until the server restarts or the block is placed again. The block and its contents are kept. "
                + "The first error is in /plugins/Slimefun/error-reports/");
        }
    }

    private void stopBesideMismatch(SlimefunItem item, Location l, Throwable error) {
        if (stoppedBlocks.add(l)) {
            Slimefun.logger().log(Level.SEVERE, error, () -> describe(item, l) + " stopped working (" + error
                + "). A block of an addon beside it may not match this Slimefun, which the lines below name. Nothing is deleted. "
                + "Update that addon, or place this block again without the other one.");
        }
    }

    private void reportMismatch(SlimefunItem item, Throwable error) {
        SlimefunAddon addon = item.getAddon();

        if (reportedAddons.add(addon.getName())) {
            Slimefun.logger().log(Level.SEVERE, error, () -> describe(addon) + " needs something that is missing here, with Slimefun v" + Slimefun.getVersion()
                + " (" + error + "). Its item " + item.getId() + " stopped working, and others of it may follow. Their blocks and contents are kept, "
                + "but do not break them until then: breaking one can fail for the same reason and lose its contents. "
                + "Update Slimefun and " + addon.getName() + ", then restart the server.");
        } else {
            Slimefun.logger().log(Level.SEVERE, () -> item.getId() + " of " + addon.getName() + " stopped working too (" + error + ")");
        }
    }

    private static String describe(SlimefunItem item, Location l) {
        return item.getId() + " at " + l.getWorld().getName() + ", " + l.getBlockX() + ", " + l.getBlockY() + ", " + l.getBlockZ();
    }

    private static String describe(SlimefunAddon addon) {
        return addon.getName() + " v" + addon.getPluginVersion();
    }
}
