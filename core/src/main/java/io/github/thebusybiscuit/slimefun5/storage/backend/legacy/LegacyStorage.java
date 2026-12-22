package io.github.thebusybiscuit.slimefun5.storage.backend.legacy;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Level;

import javax.annotation.Nonnull;

import org.bukkit.Bukkit;
import org.bukkit.configuration.ConfigurationSection;

import com.google.common.annotations.Beta;

import io.github.bakedlibs.dough.config.Config;
import io.github.thebusybiscuit.slimefun5.api.gps.Waypoint;
import io.github.thebusybiscuit.slimefun5.api.player.PlayerBackpack;
import io.github.thebusybiscuit.slimefun5.api.researches.Research;
import io.github.thebusybiscuit.slimefun5.implementation.Slimefun;
import io.github.thebusybiscuit.slimefun5.storage.Storage;
import io.github.thebusybiscuit.slimefun5.storage.backend.BackpackYaml;
import io.github.thebusybiscuit.slimefun5.storage.backend.RawYaml;
import io.github.thebusybiscuit.slimefun5.storage.backend.WaypointIds;
import io.github.thebusybiscuit.slimefun5.storage.data.PlayerData;
import io.github.thebusybiscuit.slimefun5.storage.data.StoredKeys;

@Beta
public class LegacyStorage implements Storage {

    /**
     * On-disk layout version for player data. Bump this whenever the format changes so a future load
     * can detect and migrate older files (or recognise files written by a newer build) instead of
     * silently mis-reading them. Data written without the field is treated as v1 (pre-stamp / upstream).
     */
    public static final int CURRENT_FORMAT_VERSION = 1;

    private static final String PLAYERS = "data-storage/Slimefun/Players/";
    private static final String WAYPOINTS = "data-storage/Slimefun/waypoints/";
    private static final BackpackYaml BACKPACKS = new BackpackYaml("contents");

    @Override
    public PlayerData loadPlayerData(@Nonnull UUID uuid) {
        long start = System.nanoTime();

        PlayerYamlFile playerFile = new PlayerYamlFile(PLAYERS + uuid + ".yml");
        warnAboutNewerFormat(uuid, playerFile.config());

        Map<Integer, Object> unreadableBackpacks = new HashMap<>();
        PlayerData data = new PlayerData(
            loadResearches(playerFile.config()),
            loadBackpacks(uuid, playerFile, unreadableBackpacks),
            // Not too sure why this is its own file
            loadWaypoints(uuid, new PlayerYamlFile(WAYPOINTS + uuid + ".yml"))
        );
        data.getUnreadableBackpacks().putAll(unreadableBackpacks);

        Slimefun.getAnalyticsService().recordPlayerProfileDataTime("legacy", true, System.nanoTime() - start);
        return data;
    }

    private static void warnAboutNewerFormat(UUID uuid, Config playerFile) {
        int formatVersion = playerFile.contains("format_version") ? playerFile.getInt("format_version") : 1;

        if (formatVersion > CURRENT_FORMAT_VERSION) {
            // File came from a newer Slimefun than this one - load best-effort rather than corrupt it.
            Slimefun.logger().log(Level.WARNING, "Player data for {0} was written by a newer Slimefun (format v{1} > v{2}); loading best-effort.", new Object[] { uuid, formatVersion, CURRENT_FORMAT_VERSION });
        }
    }

    private static Set<Research> loadResearches(Config playerFile) {
        Set<Research> researches = new HashSet<>();

        for (Research research : Slimefun.getRegistry().getResearches()) {
            if (playerFile.contains("researches." + research.getID())) {
                researches.add(research);
            }
        }

        return researches;
    }

    private static Map<Integer, PlayerBackpack> loadBackpacks(UUID uuid, PlayerYamlFile playerFile, Map<Integer, Object> unreadable) {
        Map<Integer, PlayerBackpack> backpacks = new HashMap<>();

        playerFile.raw("backpacks").forEach((key, raw) -> {
            try {
                int id = Integer.parseInt(key);

                try {
                    ConfigurationSection section = playerFile.section("backpacks." + key);
                    backpacks.put(id, BACKPACKS.read(uuid, id, section.getInt("size"), section, RawYaml.asMap(raw)));
                } catch (RuntimeException x) {
                    unreadable.put(id, raw);
                    Slimefun.logger().log(Level.WARNING, x, () -> "Could not load Backpack \"" + key + "\" for Player \"" + uuid + "\". It stays in the file as it is.");
                }
            } catch (NumberFormatException x) {
                Slimefun.logger().log(Level.WARNING, x, () -> "Could not load Backpack \"" + key + "\" for Player \"" + uuid + '"');
            }
        });

        return backpacks;
    }

    private static Set<Waypoint> loadWaypoints(UUID uuid, PlayerYamlFile waypointsFile) {
        Config config = waypointsFile.config();
        Set<Waypoint> waypoints = new HashSet<>();

        for (String key : waypointsFile.keys()) {
            try {
                if (config.contains(key + ".world") && Bukkit.getWorld(config.getString(key + ".world")) != null) {
                    waypoints.add(new Waypoint(uuid, key, config.getLocation(key), config.getString(key + ".name")));
                }
            } catch (Exception x) {
                Slimefun.logger().log(Level.WARNING, x, () -> "Could not load Waypoint \"" + key + "\" for Player \"" + uuid + '"');
            }
        }

        return waypoints;
    }

    /**
     * @implNote Changes what the files hold instead of writing them anew, so all they hold beside this data stays, such as
     *           the researches of an addon that is off.
     */
    @Override
    public synchronized void savePlayerData(@Nonnull UUID uuid, @Nonnull PlayerData data) {
        long start = System.nanoTime();
        StoredKeys before = data.getStoredKeys();
        StoredKeys now = StoredKeys.of(data);

        PlayerYamlFile playerFile = new PlayerYamlFile(PLAYERS + uuid + ".yml");
        // Stamp the format version so future builds can migrate this file safely.
        playerFile.config().setValue("format_version", CURRENT_FORMAT_VERSION);
        saveResearches(playerFile.config(), before, now);
        saveBackpacks(playerFile, data, StoredKeys.lost(before.getBackpacks(), now.getBackpacks()));

        PlayerYamlFile waypointsFile = new PlayerYamlFile(WAYPOINTS + uuid + ".yml");
        saveWaypoints(waypointsFile, data, before, now);

        playerFile.save();
        waypointsFile.save();
        data.setStoredKeys(now);

        Slimefun.getAnalyticsService().recordPlayerProfileDataTime("legacy", false, System.nanoTime() - start);
    }

    private static void saveResearches(Config playerFile, StoredKeys before, StoredKeys now) {
        for (int id : StoredKeys.lost(before.getResearches(), now.getResearches())) {
            playerFile.setValue("researches." + id, null);
        }

        for (int id : now.getResearches()) {
            playerFile.setValue("researches." + id, true);
        }
    }

    private static void saveBackpacks(PlayerYamlFile playerFile, PlayerData data, Set<Integer> lost) {
        for (int id : lost) {
            playerFile.config().setValue("backpacks." + id, null);
        }

        for (PlayerBackpack backpack : data.getBackpacks().values()) {
            ConfigurationSection section = playerFile.section("backpacks." + backpack.getId());
            section.set("size", backpack.getSize());
            BACKPACKS.write(backpack, section);
        }

        data.getUnreadableBackpacks().forEach((id, raw) -> playerFile.config().setValue("backpacks." + id, raw));
    }

    private static boolean isStoredElsewhere(Config config, Waypoint waypoint) {
        ConfigurationSection stored = config.getConfiguration().getConfigurationSection(waypoint.getId());
        return stored != null && !WaypointIds.isAt(waypoint.getLocation(), stored.getString("world"), stored.getDouble("x"), stored.getDouble("y"), stored.getDouble("z"));
    }

    private static void saveWaypoints(PlayerYamlFile waypointsFile, PlayerData data, StoredKeys before, StoredKeys now) {
        Config config = waypointsFile.config();

        for (String id : StoredKeys.lost(before.getWaypoints(), now.getWaypoints())) {
            config.setValue(id, null);
        }

        for (Waypoint waypoint : data.getWaypoints()) {
            String id = waypoint.getId();

            if (WaypointIds.worldNameOf(waypoint.getLocation()) != null) {
                if (!before.getWaypoints().contains(id) && isStoredElsewhere(config, waypoint)) {
                    // One of the same name in a world that was not loaded, which was not known when the new one got its id
                    config.setValue(WaypointIds.free(id, config::contains), config.getValue(id));
                }

                config.setValue(id, null);
                config.setValue(id, waypoint.getLocation());
                config.setValue(id + ".name", waypoint.getName());
            }
        }
    }
}
