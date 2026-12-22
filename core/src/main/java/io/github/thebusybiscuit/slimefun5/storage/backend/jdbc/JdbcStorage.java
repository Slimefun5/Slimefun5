package io.github.thebusybiscuit.slimefun5.storage.backend.jdbc;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;
import java.util.stream.Collectors;

import javax.annotation.Nonnull;
import javax.annotation.concurrent.ThreadSafe;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;

import com.google.common.annotations.Beta;

import io.github.thebusybiscuit.slimefun5.api.gps.Waypoint;
import io.github.thebusybiscuit.slimefun5.api.player.PlayerBackpack;
import io.github.thebusybiscuit.slimefun5.api.researches.Research;
import io.github.thebusybiscuit.slimefun5.implementation.Slimefun;
import io.github.thebusybiscuit.slimefun5.storage.Storage;
import io.github.thebusybiscuit.slimefun5.storage.backend.BackpackYaml;
import io.github.thebusybiscuit.slimefun5.storage.backend.RawYaml;
import io.github.thebusybiscuit.slimefun5.storage.backend.WaypointIds;
import io.github.thebusybiscuit.slimefun5.storage.backend.migration.ImportReport;
import io.github.thebusybiscuit.slimefun5.storage.backend.migration.PlayerRows;
import io.github.thebusybiscuit.slimefun5.storage.data.PlayerData;
import io.github.thebusybiscuit.slimefun5.storage.data.StoredKeys;

/**
 * JDBC (H2 / MySQL) implementation of {@link Storage} for player data - researches, backpacks and
 * waypoints - normalized into the {@code player_research}/{@code player_backpack}/{@code
 * player_waypoint} tables. Mirrors the shape of {@link JdbcBackend} (single serialized connection
 * behind a lock) but is deliberately self-contained: it owns its own {@link ConnectionProvider}
 * rather than sharing the block store's, because embedded H2 permits only one connection per
 * database file per JVM.
 *
 * <p>
 * Each {@link #savePlayerData(UUID, PlayerData)} is one transaction. It deletes the rows the player lost since the data
 * was loaded and never one it did not load: the research of an addon that is off, the waypoint in an unloaded world, the
 * backpack this server cannot read.
 *
 * <p>
 * <b>This API is still experimental, it may change without notice.</b>
 */
@Beta
@ThreadSafe
public class JdbcStorage implements Storage {

    private static final BackpackYaml BACKPACKS = new BackpackYaml(null);

    private final String label;
    private final ConnectionProvider provider;
    private final Object lock = new Object();
    private final Set<String> reportedRefusals = ConcurrentHashMap.newKeySet();

    /** Embedded-H2 convenience: opens the player-data H2 file at {@code jdbcUrl}. */
    public JdbcStorage(@Nonnull String label, @Nonnull String jdbcUrl) {
        this(label, new H2Dialect(), new EmbeddedH2Provider(jdbcUrl));
    }

    public JdbcStorage(@Nonnull String label, @Nonnull SqlDialect dialect, @Nonnull ConnectionProvider provider) {
        this.label = label;
        this.provider = provider;

        synchronized (lock) {
            try {
                createSchema(provider.conn(), dialect);
            } catch (SQLException e) {
                throw new IllegalStateException("Could not initialize player-data storage schema", e);
            }
        }
    }

    private void createSchema(@Nonnull Connection c, @Nonnull SqlDialect dialect) throws SQLException {
        try (Statement st = c.createStatement()) {
            for (String stmt : dialect.playerDdl()) {
                // Every player DDL statement is CREATE TABLE IF NOT EXISTS (no bare indexes), so it is
                // idempotent on both H2 and MySQL; a failure here is a genuine misconfiguration.
                st.execute(stmt);
            }
        }
    }

    @Override
    public PlayerData loadPlayerData(@Nonnull UUID uuid) {
        long start = System.nanoTime();

        synchronized (lock) {
            Set<Research> researches = loadResearches(uuid);
            Map<Integer, Object> unreadableBackpacks = new HashMap<>();
            Map<Integer, PlayerBackpack> backpacks = loadBackpacks(uuid, unreadableBackpacks);
            Set<Waypoint> waypoints = loadWaypoints(uuid);

            Slimefun.getAnalyticsService().recordPlayerProfileDataTime(label, true, System.nanoTime() - start);
            PlayerData data = new PlayerData(researches, backpacks, waypoints);
            data.getUnreadableBackpacks().putAll(unreadableBackpacks);
            return data;
        }
    }

    @Nonnull
    private Set<Research> loadResearches(@Nonnull UUID uuid) {
        Set<Integer> unlockedIds = new HashSet<>();

        try {
            Connection connection = provider.conn();

            try (PreparedStatement st = connection.prepareStatement("SELECT research_id FROM player_research WHERE uuid = ?")) {
                st.setString(1, uuid.toString());

                try (ResultSet rs = st.executeQuery()) {
                    while (rs.next()) {
                        unlockedIds.add(rs.getInt("research_id"));
                    }
                }
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Could not load researches for Player \"" + uuid + '"', e);
        }

        // Map ids back to the registered Research singletons, mirroring LegacyStorage (which keys by
        // Research#getID and thus also unlocks BOTH researches sharing a duplicate id).
        Set<Research> researches = new HashSet<>();

        for (Research research : Slimefun.getRegistry().getResearches()) {
            if (unlockedIds.contains(research.getID())) {
                researches.add(research);
            }
        }

        return researches;
    }

    @Nonnull
    private Map<Integer, PlayerBackpack> loadBackpacks(@Nonnull UUID uuid, @Nonnull Map<Integer, Object> unreadable) {
        Map<Integer, PlayerBackpack> backpacks = new HashMap<>();

        try (PreparedStatement st = provider.conn().prepareStatement("SELECT backpack_id, size, contents FROM player_backpack WHERE uuid = ?")) {
            st.setString(1, uuid.toString());

            try (ResultSet rs = st.executeQuery()) {
                while (rs.next()) {
                    int id = rs.getInt("backpack_id");
                    String contents = rs.getString("contents");

                    try {
                        backpacks.put(id, readBackpack(uuid, id, rs.getInt("size"), contents));
                    } catch (InvalidConfigurationException | RuntimeException x) {
                        unreadable.put(id, contents);
                        Slimefun.logger().log(Level.WARNING, x, () -> "Could not load Backpack \"" + id + "\" for Player \"" + uuid + "\". It stays in the database as it is.");
                    }
                }
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Could not load backpacks for Player \"" + uuid + '"', e);
        }

        return backpacks;
    }

    @Nonnull
    private PlayerBackpack readBackpack(@Nonnull UUID uuid, int id, int size, @Nonnull String contents) throws InvalidConfigurationException {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.loadFromString(contents);
        return BACKPACKS.read(uuid, id, size, yaml, RawYaml.parse(contents));
    }

    @Nonnull
    private Set<Waypoint> loadWaypoints(@Nonnull UUID uuid) {
        Set<Waypoint> waypoints = new HashSet<>();

        try {
            Connection connection = provider.conn();

            try (PreparedStatement st = connection.prepareStatement("SELECT waypoint_id, name, world, x, y, z, yaw, pitch FROM player_waypoint WHERE uuid = ?")) {
                st.setString(1, uuid.toString());

                try (ResultSet rs = st.executeQuery()) {
                    while (rs.next()) {
                        String worldName = rs.getString("world");
                        World world = Bukkit.getWorld(worldName);

                        // Match LegacyStorage: skip waypoints whose world is not loaded.
                        if (world == null) {
                            continue;
                        }

                        String id = rs.getString("waypoint_id");
                        String name = rs.getString("name");
                        Location loc = new Location(world, rs.getDouble("x"), rs.getDouble("y"), rs.getDouble("z"), rs.getFloat("yaw"), rs.getFloat("pitch"));
                        waypoints.add(new Waypoint(uuid, id, loc, name));
                    }
                }
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Could not load waypoints for Player \"" + uuid + '"', e);
        }

        return waypoints;
    }

    @Override
    public void savePlayerData(@Nonnull UUID uuid, @Nonnull PlayerData data) {
        long start = System.nanoTime();
        Map<String, SQLException> refused = new LinkedHashMap<>();
        Set<String> refusedIds = new HashSet<>();

        synchronized (lock) {
            StoredKeys before = data.getStoredKeys();
            StoredKeys now = StoredKeys.of(data);

            inTransaction(uuid, connection -> {
                deleteLost(connection, uuid, "player_research", "research_id", StoredKeys.lost(before.getResearches(), now.getResearches()));
                deleteLost(connection, uuid, "player_backpack", "backpack_id", StoredKeys.lost(before.getBackpacks(), now.getBackpacks()));
                deleteLost(connection, uuid, "player_waypoint", "waypoint_id", StoredKeys.lost(before.getWaypoints(), now.getWaypoints()));

                insertMissingResearches(connection, uuid, now.getResearches());
                Map<PlayerBackpack, SQLException> refusedBackpacks = RowWriter.write(connection, new ArrayList<>(data.getBackpacks().values()), some -> saveBackpacks(connection, uuid, some));
                Map<Waypoint, SQLException> refusedWaypoints = RowWriter.write(connection, new ArrayList<>(data.getWaypoints()), some -> saveWaypoints(connection, uuid, some, before.getWaypoints()));
                refusedWaypoints.keySet().forEach(waypoint -> refusedIds.add(waypoint.getId()));
                refusedBackpacks.forEach((backpack, reason) -> refused.put("backpack #" + backpack.getId(), reason));
                refusedWaypoints.forEach((waypoint, reason) -> refused.put("waypoint " + waypoint.getName(), reason));
            });

            // A refused waypoint is not stored, and one of its name in the database is another
            data.setStoredKeys(now.withoutWaypoints(refusedIds));
        }

        data.setIncomplete(!refused.isEmpty());
        reportRefused(uuid, refused);

        Slimefun.getAnalyticsService().recordPlayerProfileDataTime(label, false, System.nanoTime() - start);
    }

    /**
     * Adds what the flat files hold of a player. A row that is already there is newer and stays, which matters when an
     * earlier attempt failed and the player went on without it. A backpack or waypoint the database refuses is left out
     * alone.
     */
    @Nonnull
    public ImportReport importPlayer(@Nonnull UUID uuid, @Nonnull PlayerRows rows) {
        ImportReport report = new ImportReport();

        inTransaction(uuid, connection -> {
            insertMissingResearches(connection, uuid, rows.getResearches());
            Map<Integer, String> backpacks = storedBackpacks(connection, uuid);
            Set<Object> waypoints = storedIds(connection, uuid, "player_waypoint", "waypoint_id");

            for (Map.Entry<Integer, PlayerRows.Backpack> entry : rows.getBackpacks().entrySet()) {
                int id = entry.getKey();
                PlayerRows.Backpack backpack = entry.getValue();
                String stored = backpacks.get(id);

                if (stored == null) {
                    insertUnlessRefused(connection, "backpack #" + id, report, () -> insertBackpack(connection, uuid, id, backpack.size, backpack.contents));
                } else if (!stored.equals(backpack.contents)) {
                    report.getTakenBackpacks().add(id);
                }
            }

            for (Map.Entry<String, PlayerRows.Waypoint> entry : rows.getWaypoints().entrySet()) {
                if (!waypoints.contains(entry.getKey())) {
                    PlayerRows.Waypoint waypoint = entry.getValue();
                    insertUnlessRefused(connection, "waypoint " + entry.getKey(), report,
                        () -> insertWaypoint(connection, uuid, entry.getKey(), waypoint.name, waypoint.world, waypoint.x, waypoint.y, waypoint.z, waypoint.yaw, waypoint.pitch));
                }
            }
        });

        return report;
    }

    private void insertUnlessRefused(Connection connection, String description, ImportReport report, SqlInsert insert) throws SQLException {
        RowWriter.write(connection, Collections.singletonList(description), ignored -> insert.run())
            .forEach((entry, reason) -> report.getRefused().add(entry + " (" + reason.getMessage() + ')'));
    }

    /** Whether the database stores what is asked of it now, so that a failure lies in the data. */
    public boolean isWorking() {
        synchronized (lock) {
            try {
                Connection connection = provider.conn();
                connection.setAutoCommit(false);

                try {
                    RowWriter.writePlainRow(connection);
                } finally {
                    connection.rollback();
                    connection.setAutoCommit(true);
                }

                return true;
            } catch (SQLException x) {
                return false;
            }
        }
    }

    @Nonnull
    private Map<Integer, String> storedBackpacks(Connection connection, UUID uuid) throws SQLException {
        Map<Integer, String> contents = new HashMap<>();

        try (PreparedStatement st = connection.prepareStatement("SELECT backpack_id, contents FROM player_backpack WHERE uuid = ?")) {
            st.setString(1, uuid.toString());

            try (ResultSet rs = st.executeQuery()) {
                while (rs.next()) {
                    contents.put(rs.getInt(1), rs.getString(2));
                }
            }
        }

        return contents;
    }

    /** Runs the action as a whole or not at all, and throws in the latter case. */
    private void inTransaction(@Nonnull UUID uuid, @Nonnull SqlAction action) {
        synchronized (lock) {
            try {
                Connection connection = provider.conn();
                connection.setAutoCommit(false);
                boolean committed = false;

                try {
                    action.run(connection);
                    connection.commit();
                    committed = true;
                } finally {
                    if (!committed) {
                        connection.rollback();
                    }

                    connection.setAutoCommit(true);
                }
            } catch (SQLException e) {
                throw new IllegalStateException("Could not save player data for \"" + uuid + '"', e);
            }
        }
    }

    private void deleteLost(Connection connection, UUID uuid, String table, String idColumn, Set<?> ids) throws SQLException {
        for (Object id : ids) {
            deleteRow(connection, uuid, table, idColumn, id);
        }
    }

    private void deleteRow(Connection connection, UUID uuid, String table, String idColumn, Object id) throws SQLException {
        try (PreparedStatement st = connection.prepareStatement("DELETE FROM " + table + " WHERE uuid = ? AND " + idColumn + " = ?")) {
            st.setString(1, uuid.toString());
            st.setObject(2, id);
            st.executeUpdate();
        }
    }

    @Nonnull
    private Set<Object> storedIds(Connection connection, UUID uuid, String table, String idColumn) throws SQLException {
        Set<Object> ids = new HashSet<>();

        try (PreparedStatement st = connection.prepareStatement("SELECT " + idColumn + " FROM " + table + " WHERE uuid = ?")) {
            st.setString(1, uuid.toString());

            try (ResultSet rs = st.executeQuery()) {
                while (rs.next()) {
                    ids.add(rs.getObject(1));
                }
            }
        }

        return ids;
    }

    private void insertMissingResearches(Connection connection, UUID uuid, Set<Integer> ids) throws SQLException {
        Set<Object> stored = storedIds(connection, uuid, "player_research", "research_id");

        try (PreparedStatement st = connection.prepareStatement("INSERT INTO player_research(uuid, research_id) VALUES(?, ?)")) {
            for (int id : ids) {
                if (!stored.contains(id)) {
                    st.setString(1, uuid.toString());
                    st.setInt(2, id);
                    st.executeUpdate();
                }
            }
        }
    }

    /** What the database refuses stays in memory for as long as the server runs. */
    private void reportRefused(UUID uuid, Map<String, SQLException> refused) {
        refused.keySet().removeIf(entry -> !reportedRefusals.add(uuid + entry));

        if (!refused.isEmpty()) {
            String entries = refused.entrySet().stream().map(entry -> entry.getKey() + " (" + entry.getValue().getMessage() + ')').collect(Collectors.joining(", "));
            Slimefun.logger().log(Level.SEVERE, () -> "The database refuses to store this of player " + uuid + ": " + entries
                + ". Everything else of them is saved. It is lost when the server stops. A MySQL database with the charset utf8mb4 stores every character.");
        }
    }

    private void saveBackpacks(Connection connection, UUID uuid, List<PlayerBackpack> backpacks) throws SQLException {
        for (PlayerBackpack backpack : backpacks) {
            YamlConfiguration yaml = new YamlConfiguration();
            BACKPACKS.write(backpack, yaml);
            deleteRow(connection, uuid, "player_backpack", "backpack_id", backpack.getId());
            insertBackpack(connection, uuid, backpack.getId(), backpack.getSize(), yaml.saveToString());
        }
    }

    private void insertBackpack(Connection connection, UUID uuid, int id, int size, String contents) throws SQLException {
        try (PreparedStatement st = connection.prepareStatement("INSERT INTO player_backpack(uuid, backpack_id, size, contents) VALUES(?, ?, ?, ?)")) {
            st.setString(1, uuid.toString());
            st.setInt(2, id);
            st.setInt(3, size);
            st.setString(4, contents);
            st.executeUpdate();
        }
    }

    private void saveWaypoints(Connection connection, UUID uuid, List<Waypoint> waypoints, Set<String> known) throws SQLException {
        for (Waypoint waypoint : waypoints) {
            Location loc = waypoint.getLocation();
            String world = WaypointIds.worldNameOf(loc);

            if (world != null) {
                if (!known.contains(waypoint.getId())) {
                    renameHiddenWaypoint(connection, uuid, waypoint.getId(), loc);
                }

                deleteRow(connection, uuid, "player_waypoint", "waypoint_id", waypoint.getId());
                insertWaypoint(connection, uuid, waypoint.getId(), waypoint.getName(), world, loc.getX(), loc.getY(), loc.getZ(), loc.getYaw(), loc.getPitch());
            }
        }
    }

    /**
     * A waypoint of the same name in a world that was not loaded was not known when the new one got its id. One at the same
     * place is the new one itself, stored by a save whose success was not learned of.
     */
    private void renameHiddenWaypoint(Connection connection, UUID uuid, String id, Location place) throws SQLException {
        if (isStoredElsewhere(connection, uuid, id, place)) {
            Set<Object> stored = storedIds(connection, uuid, "player_waypoint", "waypoint_id");

            try (PreparedStatement st = connection.prepareStatement("UPDATE player_waypoint SET waypoint_id = ? WHERE uuid = ? AND waypoint_id = ?")) {
                st.setString(1, WaypointIds.free(id, stored::contains));
                st.setString(2, uuid.toString());
                st.setString(3, id);
                st.executeUpdate();
            }
        }
    }

    private boolean isStoredElsewhere(Connection connection, UUID uuid, String waypointId, Location place) throws SQLException {
        try (PreparedStatement st = connection.prepareStatement("SELECT world, x, y, z FROM player_waypoint WHERE uuid = ? AND waypoint_id = ?")) {
            st.setString(1, uuid.toString());
            st.setString(2, waypointId);

            try (ResultSet rs = st.executeQuery()) {
                return rs.next() && !WaypointIds.isAt(place, rs.getString(1), rs.getDouble(2), rs.getDouble(3), rs.getDouble(4));
            }
        }
    }

    private void insertWaypoint(Connection connection, UUID uuid, String id, String name, String world, double x, double y, double z, float yaw, float pitch) throws SQLException {
        try (PreparedStatement st = connection.prepareStatement("INSERT INTO player_waypoint(uuid, waypoint_id, name, world, x, y, z, yaw, pitch) VALUES(?, ?, ?, ?, ?, ?, ?, ?, ?)")) {
            st.setString(1, uuid.toString());
            st.setString(2, id);
            st.setString(3, name);
            st.setString(4, world);
            st.setDouble(5, x);
            st.setDouble(6, y);
            st.setDouble(7, z);
            st.setFloat(8, yaw);
            st.setFloat(9, pitch);
            st.executeUpdate();
        }
    }

    @Override
    public void close() {
        synchronized (lock) {
            provider.close();
        }
    }

    private interface SqlInsert {

        void run() throws SQLException;
    }

    private interface SqlAction {

        void run(@Nonnull Connection connection) throws SQLException;
    }
}
