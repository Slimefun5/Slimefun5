package io.github.thebusybiscuit.slimefun5.storage.backend.migration;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import javax.annotation.Nonnull;
import javax.annotation.ParametersAreNonnullByDefault;

import org.bukkit.configuration.file.YamlConfiguration;

import io.github.bakedlibs.dough.common.CommonPatterns;
import io.github.thebusybiscuit.slimefun5.storage.backend.RawYaml;

/**
 * The stored data of one player as it stands in the flat files, without asking whether this server has the research, the
 * world or the item it names. A migration that asked would leave out everything of an addon that is off.
 */
public final class PlayerRows {

    private final Set<Integer> researches = new HashSet<>();
    private final Map<Integer, Backpack> backpacks = new HashMap<>();
    private final Map<String, Waypoint> waypoints = new HashMap<>();

    @ParametersAreNonnullByDefault
    public PlayerRows(Map<String, Object> playerFile, Map<String, Object> waypointsFile) {
        RawYaml.asMap(playerFile.get("researches")).keySet().stream().filter(PlayerRows::isNumber).map(Integer::valueOf).forEach(researches::add);

        RawYaml.asMap(playerFile.get("backpacks")).forEach((id, value) -> {
            if (isNumber(id)) {
                backpacks.put(Integer.valueOf(id), new Backpack(RawYaml.asMap(value)));
            }
        });

        waypointsFile.forEach((id, value) -> {
            Map<String, Object> waypoint = RawYaml.asMap(value);

            if (waypoint.get("world") != null) {
                waypoints.put(id, new Waypoint(waypoint));
            }
        });
    }

    private static boolean isNumber(String text) {
        return CommonPatterns.NUMERIC.matcher(text).matches();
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
