package io.github.thebusybiscuit.slimefun5.storage.backend.migration;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.IntConsumer;

import javax.annotation.Nonnull;
import javax.annotation.ParametersAreNonnullByDefault;

import org.bukkit.configuration.file.YamlConfiguration;

import com.google.common.primitives.Ints;

import io.github.thebusybiscuit.slimefun5.storage.backend.RawYaml;

/**
 * The stored data of one player as it stands in the flat files, without asking whether this server has the research, the
 * world or the item it names. A migration that asked would leave out everything of an addon that is off.
 */
public final class PlayerRows {

    private final Set<Integer> researches = new HashSet<>();
    private final Map<Integer, Backpack> backpacks = new HashMap<>();
    private final Map<String, Waypoint> waypoints = new HashMap<>();
    private final List<String> unusable = new ArrayList<>();

    @ParametersAreNonnullByDefault
    public PlayerRows(Map<String, Object> playerFile, Map<String, Object> waypointsFile) {
        RawYaml.asMap(playerFile.get("researches")).keySet().forEach(id -> ifNumber("research", id, researches::add));

        RawYaml.asMap(playerFile.get("backpacks")).forEach((id, value) ->
            ifNumber("backpack", id, number -> backpacks.put(number, new Backpack(RawYaml.asMap(value)))));

        waypointsFile.forEach((id, value) -> {
            Map<String, Object> waypoint = RawYaml.asMap(value);

            if (waypoint.get("world") != null) {
                waypoints.put(id, new Waypoint(waypoint));
            }
        });
    }

    private void ifNumber(String kind, String id, IntConsumer action) {
        Integer number = Ints.tryParse(id);

        if (number == null) {
            unusable.add(kind + " \"" + id + '"');
        } else {
            action.accept(number);
        }
    }

    /** The entries left out, since no server ever gave them such a number. */
    @Nonnull
    public List<String> getUnusable() {
        return unusable;
    }

    public boolean isEmpty() {
        return researches.isEmpty() && backpacks.isEmpty() && waypoints.isEmpty();
    }

    @Nonnull
    public Set<Integer> getResearches() {
        return researches;
    }

    @Nonnull
    public Map<Integer, Backpack> getBackpacks() {
        return backpacks;
    }

    @Nonnull
    public Map<String, Waypoint> getWaypoints() {
        return waypoints;
    }

    public static final class Backpack {

        public final int size;
        public final String contents;

        private Backpack(Map<String, Object> raw) {
            YamlConfiguration yaml = new YamlConfiguration();
            RawYaml.asMap(raw.get("contents")).forEach(yaml::set);
            RawYaml.asMap(raw.get("unreadable")).forEach((slot, item) -> yaml.set("unreadable." + slot, item));
            size = (int) numberOf(raw.get("size"));
            contents = yaml.saveToString();
        }
    }

    public static final class Waypoint {

        public final String name;
        public final String world;
        public final double x;
        public final double y;
        public final double z;
        public final float yaw;
        public final float pitch;

        private Waypoint(Map<String, Object> raw) {
            name = String.valueOf(raw.get("name"));
            world = String.valueOf(raw.get("world"));
            x = numberOf(raw.get("x"));
            y = numberOf(raw.get("y"));
            z = numberOf(raw.get("z"));
            yaw = (float) numberOf(raw.get("yaw"));
            pitch = (float) numberOf(raw.get("pitch"));
        }
    }

    private static double numberOf(Object value) {
        return value instanceof Number ? ((Number) value).doubleValue() : 0;
    }
}
