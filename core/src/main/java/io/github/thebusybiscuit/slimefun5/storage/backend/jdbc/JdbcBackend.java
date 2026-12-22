package io.github.thebusybiscuit.slimefun5.storage.backend.jdbc;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import java.util.logging.Level;
import java.util.stream.Collectors;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;

import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.configuration.InvalidConfigurationException;

import com.google.common.annotations.Beta;
import com.google.common.collect.Lists;
import com.google.common.primitives.Ints;

import io.github.bakedlibs.dough.common.CommonPatterns;
import io.github.thebusybiscuit.slimefun5.implementation.Slimefun;
import io.github.thebusybiscuit.slimefun5.storage.backend.BlockStorageBackend;
import io.github.thebusybiscuit.slimefun5.storage.backend.StoredMenu;
import io.github.thebusybiscuit.slimefun5.storage.backend.WriteOutage;

import me.mrCookieSlime.CSCoreLibPlugin.Configuration.Config;
import me.mrCookieSlime.Slimefun.api.BlockInfoConfig;
import me.mrCookieSlime.Slimefun.api.BlockStorage;
import me.mrCookieSlime.Slimefun.api.inventory.BlockMenu;
import me.mrCookieSlime.Slimefun.api.inventory.BlockMenuPreset;
import me.mrCookieSlime.Slimefun.api.inventory.DirtyChestMenu;
import me.mrCookieSlime.Slimefun.api.inventory.UniversalBlockMenu;

/**
 * Embedded-H2 implementation of {@link BlockStorageBackend}.
 *
 * <p>
 * SP-2 Task 1 scaffold: opens the connection and creates the schema idempotently.
 * The actual read/write methods are filled in by SP-2 Tasks 2-3.
 *
 * <p>
 * <b>This API is still experimental, it may change without notice.</b>
 */
@Beta
public class JdbcBackend implements BlockStorageBackend {

    private static final int ROWS_PER_COMMIT = 500;
    private static final int NAMED_REFUSALS = 10;
    private static final String DATABASE = "the database";

    /** Single embedded connection; all access must go through {@code lock} to keep it thread-safe. */
    private final ConnectionProvider provider;
    private final Object lock = new Object();
    private final SqlDialect dialect;
    private final WriteOutage outage = new WriteOutage();
    private final Set<String> reportedRefusals = ConcurrentHashMap.newKeySet();

    public JdbcBackend(@Nonnull String jdbcUrl) {
        this(new H2Dialect(), new EmbeddedH2Provider(jdbcUrl));
    }

    public JdbcBackend(@Nonnull SqlDialect dialect, @Nonnull ConnectionProvider provider) {
        this.dialect = dialect;
        this.provider = provider;

        synchronized (lock) {
            Connection connection;

            try {
                connection = provider.conn();
            } catch (SQLException e) {
                throw new IllegalStateException("Could not open the storage database connection", e);
            }

            try {
                createSchema(connection);
            } catch (SQLException e) {
                throw new IllegalStateException("Could not initialize storage schema", e);
            }
        }
    }

    private void createSchema(@Nonnull Connection c) throws SQLException {
        try (Statement st = c.createStatement()) {
            for (String stmt : dialect.ddl()) {
                // CREATE TABLE always uses IF NOT EXISTS (both H2 and MySQL), so it never throws on
                // a re-run - a failure there is a genuine, fatal misconfiguration and must propagate.
                // Only MySQL's CREATE INDEX has no IF NOT EXISTS, so it alone can throw "Duplicate
                // key name" on re-init; that is safe to ignore. Checking the statement text (rather
                // than a MySQL error code) is portable and also correct under H2 MODE=MySQL.
                boolean isIndex = stmt.toUpperCase(Locale.ROOT).contains("CREATE INDEX");

                if (isIndex) {
                    try {
                        st.execute(stmt);
                    } catch (SQLException e) {
                        Slimefun.logger().log(Level.FINE, e, () -> "Index already exists / ignoring: " + e.getMessage());
                    }
                } else {
                    st.execute(stmt);
                }
            }
        }
    }

    @Nonnull
    Object lock() {
        return lock;
    }

    @Override
    public void close() {
        synchronized (lock) {
            provider.close();
        }
    }

    @Override
    @Nonnull
    public Map<String, Map<Location, Config>> loadWorldBlocks(@Nonnull World world) {
        synchronized (lock) {
            Map<String, Map<Location, Config>> result = new HashMap<>();

            try {
                Connection connection = provider.conn();

                try (PreparedStatement st = connection.prepareStatement("SELECT sf_id, x, y, z, data FROM block_data WHERE world = ?")) {
                    st.setString(1, world.getName());

                    try (ResultSet rs = st.executeQuery()) {
                        while (rs.next()) {
                            String sfId = rs.getString("sf_id");
                            Location location = new Location(world, rs.getInt("x"), rs.getInt("y"), rs.getInt("z"));
                            Config blockInfo = BlockStorage.parseBlockInfo(location, rs.getString("data"));

                            // Match LegacyFileBackend.loadBlock: only surface entries that carry an id.
                            if (blockInfo != null && blockInfo.contains("id")) {
                                result.computeIfAbsent(sfId, k -> new HashMap<>()).put(location, blockInfo);
                            }
                        }
                    }
                }
            } catch (SQLException e) {
                Slimefun.logger().log(Level.SEVERE, e, () -> "Could not load block data from the database for world \"" + world.getName() + '"');
            }

            return result;
        }
    }

    @Override
    @Nonnull
    public Map<String, BlockInfoConfig> loadChunksForWorld(@Nonnull World world) {
        synchronized (lock) {
            Map<String, BlockInfoConfig> result = new HashMap<>();

            try {
                Connection connection = provider.conn();

                try (PreparedStatement st = connection.prepareStatement("SELECT cx, cz, data FROM chunk_data WHERE world = ?")) {
                    st.setString(1, world.getName());

                    try (ResultSet rs = st.executeQuery()) {
                        while (rs.next()) {
                            String key = BlockStorage.serializeChunk(world, rs.getInt("cx"), rs.getInt("cz"));
                            result.put(key, new BlockInfoConfig(BlockStorage.parseJSON(rs.getString("data"))));
                        }
                    }
                }
            } catch (SQLException e) {
                Slimefun.logger().log(Level.SEVERE, e, () -> "Could not load chunk data from the database for world \"" + world.getName() + '"');
            }

            return result;
        }
    }

    @Override
    @Nonnull
    public Map<Location, BlockMenu> loadWorldInventories(@Nonnull World world) {
        synchronized (lock) {
            Map<Location, BlockMenu> result = new HashMap<>();

            try {
                Connection connection = provider.conn();

                try (PreparedStatement st = connection.prepareStatement("SELECT x, y, z, inv FROM block_inventory WHERE world = ?")) {
                    st.setString(1, world.getName());

                    try (ResultSet rs = st.executeQuery()) {
                        while (rs.next()) {
                            Location location = new Location(world, rs.getInt("x"), rs.getInt("y"), rs.getInt("z"));

                            try {
                                StoredMenu stored = StoredMenu.parse(rs.getString("inv"));
                                BlockMenuPreset preset = BlockMenuPreset.getPreset(stored.getPreset());

                                if (preset == null) {
                                    preset = BlockMenuPreset.getPreset(BlockStorage.checkID(location));
                                }

                                if (preset != null) {
                                    result.put(location, stored.toBlockMenu(preset, location));
                                }
                            } catch (InvalidConfigurationException e) {
                                Slimefun.logger().log(Level.SEVERE, e, () -> "Could not parse Block Inventory at " + location);
                            }
                        }
                    }
                }
            } catch (SQLException e) {
                Slimefun.logger().log(Level.SEVERE, e, () -> "Could not load block inventories from the database for world \"" + world.getName() + '"');
            }

            return result;
        }
    }

    @Override
    @Nonnull
    public Map<String, UniversalBlockMenu> loadUniversalInventories() {
        synchronized (lock) {
            Map<String, UniversalBlockMenu> result = new HashMap<>();

            try {
                Connection connection = provider.conn();

                try (PreparedStatement st = connection.prepareStatement("SELECT id, inv FROM universal_inventory");
                        ResultSet rs = st.executeQuery()) {

                    while (rs.next()) {
                        String id = rs.getString("id");

                        try {
                            StoredMenu stored = StoredMenu.parse(rs.getString("inv"));
                            BlockMenuPreset preset = BlockMenuPreset.getPreset(stored.getPreset());

                            if (preset != null) {
                                result.put(preset.getID(), stored.toUniversalMenu(preset));
                            }
                        } catch (InvalidConfigurationException e) {
                            Slimefun.logger().log(Level.SEVERE, e, () -> "Could not parse universal Inventory \"" + id + '"');
                        }
                    }
                }
            } catch (SQLException e) {
                Slimefun.logger().log(Level.SEVERE, e, () -> "Could not load universal inventories from the database");
            }

            return result;
        }
    }

    @Override
    @Nullable
    public BlockMenu loadInventoryIfPresent(@Nonnull Location l, @Nonnull BlockMenuPreset preset) {
        synchronized (lock) {
            try {
                Connection connection = provider.conn();

                try (PreparedStatement st = connection.prepareStatement(
                        "SELECT inv FROM block_inventory WHERE world = ? AND x = ? AND y = ? AND z = ?")) {
                    st.setString(1, l.getWorld().getName());
                    st.setInt(2, l.getBlockX());
                    st.setInt(3, l.getBlockY());
                    st.setInt(4, l.getBlockZ());

                    try (ResultSet rs = st.executeQuery()) {
                        if (rs.next()) {
                            return StoredMenu.parse(rs.getString("inv")).toBlockMenu(preset, l);
                        }
                    }
                }
            } catch (SQLException | InvalidConfigurationException e) {
                Slimefun.logger().log(Level.SEVERE, e, () -> "Could not load Block Inventory at " + l);
            }

            return null;
        }
    }

    @Override
    @Nonnull
    public Collection<String> flushBlocks(@Nonnull World world, @Nonnull Map<String, Config> blocksCache) {
        return write(() -> flushBlocksOrThrow(world, blocksCache)) ? Collections.emptySet() : blocksCache.keySet();
    }

    /**
     * Same as {@link #flushBlocks(World, Map)}, but propagates a failed write instead of swallowing
     * it - used by {@link io.github.thebusybiscuit.slimefun5.storage.backend.migration.MigrationService}
     * so it can detect a failed write and skip marking the migration as done.
     */
    public void flushBlocksOrThrow(@Nonnull World world, @Nonnull Map<String, Config> blocksCache) throws SQLException {
        // Upsert-only: deletions are no longer inferred from the (delta-only) Config here, they
        // come exclusively via deleteBlocks(). An empty Config means nothing to do.
        List<Object[]> rows = new ArrayList<>();

        blocksCache.forEach((id, blocks) -> {
            for (String key : blocks.getKeys()) {
                Integer[] position = positionOf(key, 1);

                if (position != null) {
                    rows.add(new Object[] { world.getName(), position[0], position[1], position[2], id, blocks.getString(key) });
                }
            }
        });

        store("the block", dialect.upsertBlocks(), rows);
    }

    /** The numbers at the end of a key such as {@code world;x;y;z}, or {@code null} when it is none. */
    @Nullable
    private static Integer[] positionOf(String key, int firstNumber) {
        String[] parts = CommonPatterns.SEMICOLON.split(key);

        if (parts.length != 4) {
            return null;
        }

        Integer[] numbers = Arrays.stream(parts, firstNumber, parts.length).map(Ints::tryParse).toArray(Integer[]::new);
        return Arrays.asList(numbers).contains(null) ? null : numbers;
    }

    @Override
    public boolean deleteBlocks(@Nonnull World world, @Nonnull Collection<Location> locations) {
        List<Object[]> rows = locations.stream().map(JdbcBackend::keyOf).collect(Collectors.toList());
        return write(() -> store("the deletion of", "DELETE FROM block_data WHERE world = ? AND x = ? AND y = ? AND z = ?", rows));
    }

    @Override
    public void flushInventories(@Nonnull Map<Location, BlockMenu> dirtyInventories) {
        write(() -> flushInventoriesOrThrow(dirtyInventories));
    }

    /**
     * Same as {@link #flushInventories(Map)}, but propagates a failed write instead of swallowing it.
     */
    public void flushInventoriesOrThrow(@Nonnull Map<Location, BlockMenu> dirtyInventories) throws SQLException {
        // The map passed in is the full inventories snapshot, not just the dirty ones
        flushMenus("the menu at", dialect.upsertBlockInventory(), dirtyInventories, JdbcBackend::keyOf);
    }

    private static Object[] keyOf(Location location) {
        return new Object[] { location.getWorld().getName(), location.getBlockX(), location.getBlockY(), location.getBlockZ() };
    }

    /** A menu that is not written stays dirty, and so does one that changed while it was written. */
    private <K, M extends DirtyChestMenu> void flushMenus(String kind, String sql, Map<K, M> menus, Function<K, Object[]> toKey) throws SQLException {
        Map<Object[], Runnable> rows = new LinkedHashMap<>();

        menus.forEach((key, menu) -> {
            int changes = menu.getUnsavedChanges();

            if (changes > 0) {
                rows.put(append(toKey.apply(key), StoredMenu.toYaml(menu)), () -> menu.markSaved(changes));
            }
        });

        store(kind, sql, new ArrayList<>(rows.keySet())).forEach(rows::remove);
        rows.values().forEach(Runnable::run);
    }

    private static Object[] append(Object[] key, String value) {
        Object[] row = Arrays.copyOf(key, key.length + 1);
        row[key.length] = value;
        return row;
    }

    /** Runs a write that is tried again later when it fails. */
    private boolean write(Write write) {
        try {
            write.run();
            return true;
        } catch (SQLException x) {
            outage.failed(DATABASE, x);
            return false;
        }
    }

    /**
     * Commits every {@value #ROWS_PER_COMMIT} rows, so when it fails half way, some are written and may be once more.
     *
     * @return The rows the database refuses, each of which is named in the log once
     */
    @Nonnull
    private Set<Object[]> store(String kind, String sql, List<Object[]> rows) throws SQLException {
        Map<Object[], SQLException> refused = new LinkedHashMap<>();

        if (rows.isEmpty()) {
            return refused.keySet();
        }

        synchronized (lock) {
            Connection connection = provider.conn();
            connection.setAutoCommit(false);

            try {
                for (List<Object[]> part : Lists.partition(rows, ROWS_PER_COMMIT)) {
                    refused.putAll(RowWriter.write(connection, part, some -> executeBatch(connection, sql, some)));
                    connection.commit();
                }
            } catch (SQLException x) {
                undo(connection);
                throw x;
            }

            connection.setAutoCommit(true);
        }

        outage.worked(DATABASE);
        reportRefused(kind, refused);
        return refused.keySet();
    }

    private static void undo(Connection connection) {
        try {
            connection.rollback();
            connection.setAutoCommit(true);
        } catch (SQLException x) {
            Slimefun.logger().log(Level.FINE, x, () -> "The connection is gone, and a new one starts without what it wrote");
        }
    }

    private static void executeBatch(Connection connection, String sql, List<Object[]> rows) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            for (Object[] row : rows) {
                for (int i = 0; i < row.length; i++) {
                    if (row[i] instanceof String) {
                        statement.setString(i + 1, (String) row[i]);
                    } else {
                        statement.setInt(i + 1, (Integer) row[i]);
                    }
                }

                statement.addBatch();
            }

            statement.executeBatch();
        }
    }

    private void reportRefused(String kind, Map<Object[], SQLException> refused) {
        List<String> unreported = new ArrayList<>();

        refused.forEach((row, reason) -> {
            String name = Arrays.stream(row, 0, row.length - 1).map(String::valueOf).collect(Collectors.joining(";"));

            if (reportedRefusals.add(kind + ' ' + name)) {
                unreported.add(name + " (" + reason.getMessage() + ')');
            }
        });

        if (!unreported.isEmpty()) {
            List<String> named = unreported.subList(0, Math.min(NAMED_REFUSALS, unreported.size()));
            Slimefun.logger().log(Level.SEVERE, () -> "The database refuses to store " + kind + ' ' + String.join(", ", named) + ", " + unreported.size()
                + " in all. Everything else is saved. A MySQL database with the charset utf8mb4 stores every character.");
        }
    }

    private interface Write {

        void run() throws SQLException;
    }

    /** Stores menus in the form the flat files hold them, without needing the machines they belong to. */
    public void importInventoriesOrThrow(@Nonnull Map<Location, String> inventories) throws SQLException {
        List<Object[]> rows = new ArrayList<>();
        inventories.forEach((location, menu) -> rows.add(append(keyOf(location), menu)));
        store("the menu at", dialect.upsertBlockInventory(), rows);
    }

    /** As {@link #importInventoriesOrThrow(Map)}, by the id of each universal menu. */
    public void importUniversalInventoriesOrThrow(@Nonnull Map<String, String> inventories) throws SQLException {
        List<Object[]> rows = new ArrayList<>();
        inventories.forEach((id, menu) -> rows.add(new Object[] { id, menu }));
        store("the universal menu", dialect.upsertUniversalInventory(), rows);
    }

    @Override
    public void flushUniversalInventories(@Nonnull Map<String, UniversalBlockMenu> universalInventories) {
        write(() -> flushMenus("the universal menu", dialect.upsertUniversalInventory(), universalInventories, id -> new Object[] { id }));
    }

    @Override
    public boolean flushChunks(@Nonnull Map<String, BlockInfoConfig> chunks) {
        return write(() -> flushChunksOrThrow(chunks));
    }

    /**
     * Same as {@link #flushChunks(Map)}, but propagates a failed write instead of swallowing it.
     */
    public void flushChunksOrThrow(@Nonnull Map<String, BlockInfoConfig> chunks) throws SQLException {
        List<Object[]> rows = new ArrayList<>();

        chunks.forEach((key, data) -> {
            Integer[] position = positionOf(key, 2);

            // Saving empty chunk data is pointless, matches LegacyFileBackend.
            if (position != null && !data.getKeys().isEmpty()) {
                rows.add(new Object[] { CommonPatterns.SEMICOLON.split(key)[0], position[0], position[1], data.toJSON() });
            }
        });

        store("the chunk", dialect.upsertChunks(), rows);
    }

    /**
     * Reads a single key from {@code storage_meta} (used by storage migrations for per-world flags).
     */
    @Nullable
    public String getMeta(@Nonnull String key) {
        synchronized (lock) {
            try {
                Connection connection = provider.conn();

                try (PreparedStatement st = connection.prepareStatement("SELECT v FROM storage_meta WHERE k = ?")) {
                    st.setString(1, key);
                    try (ResultSet rs = st.executeQuery()) {
                        return rs.next() ? rs.getString(1) : null;
                    }
                }
            } catch (SQLException e) {
                Slimefun.logger().log(Level.SEVERE, e, () -> "Could not read storage_meta key " + key);
                return null;
            }
        }
    }

    /**
     * Writes (upserts) a single key into {@code storage_meta}.
     */
    public void setMeta(@Nonnull String key, @Nonnull String value) {
        synchronized (lock) {
            try {
                Connection connection = provider.conn();

                try (PreparedStatement st = connection.prepareStatement(dialect.upsertMeta())) {
                    st.setString(1, key);
                    st.setString(2, value);
                    st.executeUpdate();
                }
            } catch (SQLException e) {
                Slimefun.logger().log(Level.SEVERE, e, () -> "Could not write storage_meta key " + key);
            }
        }
    }

    @Override
    public boolean deleteInventory(@Nonnull Location l) {
        return write(() -> store("the deletion of the menu at", "DELETE FROM block_inventory WHERE world = ? AND x = ? AND y = ? AND z = ?", Collections.singletonList(keyOf(l))));
    }
}
