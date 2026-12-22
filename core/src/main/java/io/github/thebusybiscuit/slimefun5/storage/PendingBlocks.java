package io.github.thebusybiscuit.slimefun5.storage;

import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import javax.annotation.ParametersAreNonnullByDefault;

import org.bukkit.Location;

import me.mrCookieSlime.CSCoreLibPlugin.Configuration.Config;
import me.mrCookieSlime.Slimefun.api.BlockStorage;

/**
 * The changes to the blocks of a world that are not written yet. A save takes them out and puts back what it could not
 * write, beneath what changed in the meantime.
 */
public final class PendingBlocks {

    private final Function<String, Config> fileOf;
    private Map<String, Config> configs = new HashMap<>();
    private Map<String, Set<String>> changedKeys = new HashMap<>();
    private Set<Location> deleted = new HashSet<>();

    /**
     * @param fileOf
     *            Opens the {@link Config} that holds all blocks of an id in the flat files, and nothing in a database
     */
    public PendingBlocks(@Nonnull Function<String, Config> fileOf) {
        this.fileOf = fileOf;
    }

    /** Takes {@code null} as the value of a block that is gone. */
    public synchronized void change(@Nonnull String id, @Nonnull Location location, @Nullable String value) {
        String key = BlockStorage.serializeLocation(location);
        configs.computeIfAbsent(id, fileOf).setValue(key, value);
        changedKeys.computeIfAbsent(id, ignored -> new HashSet<>()).add(key);
    }

    /** Deletions are kept apart, as a {@link Config} without a block does not tell a database that it was there. */
    @ParametersAreNonnullByDefault
    public synchronized void delete(String id, Location location) {
        change(id, location, null);
        deleted.add(location);
    }

    public synchronized int size() {
        return configs.size();
    }

    @Nonnull
    public Map<String, Config> getConfigs() {
        return configs;
    }

    @Nonnull
    public Set<Location> getDeleted() {
        return deleted;
    }

    @Nonnull
    public synchronized PendingBlocks take() {
        PendingBlocks taken = new PendingBlocks(fileOf);
        taken.configs = configs;
        taken.changedKeys = changedKeys;
        taken.deleted = deleted;
        configs = new HashMap<>();
        changedKeys = new HashMap<>();
        deleted = new HashSet<>();
        return taken;
    }

    @ParametersAreNonnullByDefault
    public synchronized void putBack(PendingBlocks taken, Collection<String> unwrittenIds) {
        for (String id : unwrittenIds) {
            Set<String> keys = taken.changedKeys.get(id);

            if (configs.containsKey(id)) {
                addOlder(taken, id);
                changedKeys.get(id).addAll(keys);
            } else {
                configs.put(id, taken.configs.get(id));
                changedKeys.put(id, keys);
            }
        }
    }

    /** Repeating a deletion is safe, since a save deletes before it writes the blocks placed there since. */
    public synchronized void putBackDeletions(@Nonnull PendingBlocks taken) {
        deleted.addAll(taken.deleted);
    }

    /** A file opened while it was being replaced may still have been the old one, and would undo what was just written. */
    public synchronized void addWrittenMeanwhile(@Nonnull PendingBlocks taken) {
        taken.configs.keySet().stream().filter(configs::containsKey).forEach(id -> addOlder(taken, id));
    }

    private void addOlder(PendingBlocks taken, String id) {
        if (configs.get(id) == taken.configs.get(id)) {
            return;
        }

        Set<String> newerKeys = changedKeys.get(id);

        for (String key : taken.changedKeys.get(id)) {
            if (!newerKeys.contains(key)) {
                configs.get(id).setValue(key, taken.configs.get(id).getString(key));
            }
        }
    }
}
