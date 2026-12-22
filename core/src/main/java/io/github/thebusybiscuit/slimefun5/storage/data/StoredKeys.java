package io.github.thebusybiscuit.slimefun5.storage.data;

import java.util.Collections;
import java.util.HashSet;
import java.util.Set;
import java.util.stream.Collectors;

import javax.annotation.Nonnull;
import javax.annotation.ParametersAreNonnullByDefault;

import io.github.thebusybiscuit.slimefun5.api.gps.Waypoint;
import io.github.thebusybiscuit.slimefun5.api.researches.Research;

/**
 * Which entries of a {@link PlayerData} its storage holds. A save deletes the ones the player lost since and nothing
 * else, so what the storage holds beyond them, such as the researches of an addon that is off, stays.
 */
public final class StoredKeys {

    private final Set<Integer> researches;
    private final Set<Integer> backpacks;
    private final Set<String> waypoints;

    private StoredKeys(Set<Integer> researches, Set<Integer> backpacks, Set<String> waypoints) {
        this.researches = Collections.unmodifiableSet(researches);
        this.backpacks = Collections.unmodifiableSet(backpacks);
        this.waypoints = Collections.unmodifiableSet(waypoints);
    }

    @Nonnull
    public static StoredKeys of(@Nonnull PlayerData data) {
        return new StoredKeys(
            data.getResearches().stream().map(Research::getID).collect(Collectors.toSet()),
            new HashSet<>(data.getBackpacks().keySet()),
            data.getWaypoints().stream().map(Waypoint::getId).collect(Collectors.toSet())
        );
    }

    @Nonnull
    public StoredKeys withoutWaypoints(@Nonnull Set<String> ids) {
        return ids.isEmpty() ? this : new StoredKeys(researches, backpacks, lost(waypoints, ids));
    }

    /** The ids of the researches; two researches may share one. */
    @Nonnull
    public Set<Integer> getResearches() {
        return researches;
    }

    @Nonnull
    public Set<Integer> getBackpacks() {
        return backpacks;
    }

    @Nonnull
    public Set<String> getWaypoints() {
        return waypoints;
    }

    @Nonnull
    @ParametersAreNonnullByDefault
    public static <T> Set<T> lost(Set<T> before, Set<T> now) {
        Set<T> lost = new HashSet<>(before);
        lost.removeAll(now);
        return lost;
    }
}
