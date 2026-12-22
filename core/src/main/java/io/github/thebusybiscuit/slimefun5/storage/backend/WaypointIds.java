package io.github.thebusybiscuit.slimefun5.storage.backend;

import java.util.Objects;
import java.util.function.Predicate;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;

import org.bukkit.Location;

import io.github.thebusybiscuit.slimefun5.api.gps.Waypoint;

/** What both player storages need to store a {@link Waypoint} beside those in worlds that are not loaded. */
public final class WaypointIds {

    private WaypointIds() {}

    /** The id with the first number behind it that makes it a new one. */
    @Nonnull
    public static String free(@Nonnull String id, @Nonnull Predicate<String> isTaken) {
        int number = 2;

        while (isTaken.test(id + '_' + number)) {
            number++;
        }

        return id + '_' + number;
    }

    /** @implNote From 1.14 a {@link Location} throws once its world is unloaded. */
    @Nullable
    public static String worldNameOf(@Nullable Location l) {
        try {
            return l == null || l.getWorld() == null ? null : l.getWorld().getName();
        } catch (IllegalArgumentException unloaded) {
            return null;
        }
    }

    public static boolean isAt(@Nonnull Location l, @Nullable String world, double x, double y, double z) {
        return Objects.equals(world, worldNameOf(l)) && l.getX() == x && l.getY() == y && l.getZ() == z;
    }
}
