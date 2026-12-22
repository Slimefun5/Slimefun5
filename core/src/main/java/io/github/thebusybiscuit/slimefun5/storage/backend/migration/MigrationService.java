package io.github.thebusybiscuit.slimefun5.storage.backend.migration;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Level;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;

import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.yaml.snakeyaml.error.YAMLException;

import com.google.common.annotations.Beta;

import io.github.thebusybiscuit.slimefun5.implementation.Slimefun;
import io.github.thebusybiscuit.slimefun5.storage.backend.RawYaml;
import io.github.thebusybiscuit.slimefun5.storage.backend.jdbc.JdbcBackend;
import io.github.thebusybiscuit.slimefun5.storage.backend.jdbc.JdbcStorage;
import io.github.thebusybiscuit.slimefun5.storage.backend.legacy.LegacyFileBackend;

import me.mrCookieSlime.CSCoreLibPlugin.Configuration.Config;
import me.mrCookieSlime.Slimefun.api.BlockStorage;

/**
 * One-time, per-world migration of the flat-file ({@code .sfb}/{@code .sfc}/{@code .sfi}) block
 * storage into a {@link JdbcBackend}. Idempotent via {@code storage_meta} flags: once a world (or
 * the universal inventories) has been migrated, the flat data is renamed to a
 * {@code .migrated-backup-<bootTimestamp>} sibling and never touched again.
 *
 * <p>
 * Any failure during a migration leaves the flat files completely intact (no flag, no rename) so
 * the next boot simply retries - zero data loss on a partial/failed run.
 *
 * <p>
 * <b>This API is still experimental, it may change without notice.</b>
 */
@Beta
public class MigrationService {

    private static final String VERSION = "1";
    private static final String PLAYERS = "data-storage/Slimefun/Players";
    private static final String WAYPOINTS = "data-storage/Slimefun/waypoints";

    private final JdbcBackend jdbc;
    private final LegacyFileBackend legacy = new LegacyFileBackend();
    private final long ts;

    public MigrationService(@Nonnull JdbcBackend jdbc, long bootTimestamp) {
        this.jdbc = jdbc;
        this.ts = bootTimestamp;
    }

    public void migrateWorldIfNeeded(@Nonnull World world) {
        String flag = "migrated.world." + world.getName();

        if (jdbc.getMeta(flag) != null) {
            return;
        }

        File blockDir = new File(BlockStorage.PATH_BLOCKS + world.getName());
        boolean hasFlat = blockDir.isDirectory() || hasWorldInventoryFiles(world) || hasChunkEntryForWorld(world);

        if (!hasFlat) {
            // Nothing to migrate for this world - mark it done so we don't re-check every boot.
            jdbc.setMeta(flag, VERSION);
            return;
        }

        try {
            Map<String, Map<Location, Config>> loaded = legacy.loadWorldBlocks(world);
            Map<String, Config> flushShape = new HashMap<>();

            for (Map.Entry<String, Map<Location, Config>> e : loaded.entrySet()) {
                // Same construction BlockStorage.refreshCache uses for its blocksCache entries: a
                // File-backed Config that is never save()d, so it stays a pure in-memory holder.
                Config idCfg = new Config(BlockStorage.PATH_BLOCKS + world.getName() + '/' + e.getKey() + ".sfb");

                for (Map.Entry<Location, Config> le : e.getValue().entrySet()) {
                    idCfg.setValue(BlockStorage.serializeLocation(le.getKey()), BlockStorage.serializeBlockInfo(le.getValue()));
                }

                flushShape.put(e.getKey(), idCfg);
            }

            jdbc.flushBlocksOrThrow(world, flushShape);
            jdbc.flushChunksOrThrow(legacy.loadChunksForWorld(world));

            jdbc.importInventoriesOrThrow(readWorldInventories(world));

            // Only after every flush succeeded: mark migrated, then back up the flat pieces.
            jdbc.setMeta(flag, VERSION);
            renameToBackup(blockDir, backupSiblingOf(BlockStorage.PATH_BLOCKS + world.getName()));
            backupWorldSfiFiles(world);

            int blockIdCount = flushShape.size();
            Slimefun.logger().log(Level.INFO,
                    "[storage] Migrated world \"{0}\" to the database ({1} block ids). Flat backup: *.migrated-backup-{2}",
                    new Object[] { world.getName(), blockIdCount, ts });
        } catch (Exception | LinkageError x) {
            Slimefun.logger().log(Level.SEVERE, x, () -> "[storage] Migration FAILED for world \"" + world.getName() + "\" - flat files kept intact, will retry next boot");
            // Do NOT set the flag, do NOT rename anything - retried next boot, no data loss.
        }
    }

    public void migrateUniversalIfNeeded() {
        if (jdbc.getMeta("migrated.universal") != null) {
            return;
        }

        File dir = new File(BlockStorage.PATH_UNIVERSAL_INVENTORIES);

        if (!dir.isDirectory()) {
            jdbc.setMeta("migrated.universal", VERSION);
            return;
        }

        try {
            Map<String, String> uni = readUniversalInventories(dir);
            jdbc.importUniversalInventoriesOrThrow(uni);

            jdbc.setMeta("migrated.universal", VERSION);
            renameToBackup(dir, backupSiblingOf(BlockStorage.PATH_UNIVERSAL_INVENTORIES));

            Slimefun.logger().log(Level.INFO,
                    "[storage] Migrated universal inventories to the database ({0} presets). Flat backup: *.migrated-backup-{1}",
                    new Object[] { uni.size(), ts });
        } catch (Exception | LinkageError x) {
            Slimefun.logger().log(Level.SEVERE, x, () -> "[storage] Universal-inventory migration FAILED - kept intact");
        }
    }

    /**
     * One-time import of the flat-file player data ({@code Players/*.yml} + {@code waypoints/*.yml})
     * into the {@link JdbcStorage} player store. Idempotent via a {@code storage_meta} flag in the
     * block DB (both DBs only exist together in a JDBC backend). On success the two flat directories
     * are renamed to {@code .migrated-backup-<ts>} siblings; any failure keeps them intact and retries
     * next boot. A file an admin puts back there later is imported at the next boot.
     */
    public void migratePlayerDataIfNeeded(@Nonnull JdbcStorage playerStore) {
        File playersDir = new File(PLAYERS);
        File waypointsDir = new File(WAYPOINTS);
        Set<UUID> players = new HashSet<>();
        players.addAll(playersIn(playersDir));
        players.addAll(playersIn(waypointsDir));

        if (jdbc.getMeta("migrated.players") != null) {
            importReturnedFiles(playerStore, players);
            return;
        }

        if (players.isEmpty()) {
            // Nothing to migrate - mark done so we don't re-scan every boot.
            jdbc.setMeta("migrated.players", VERSION);
            return;
        }

        try {
            int migrated = 0;

            for (UUID uuid : players) {
                if (migratePlayer(playerStore, uuid, readRows(uuid))) {
                    migrated++;
                }
            }

            // Only after every player was tried: mark migrated, then back up both flat directories.
            jdbc.setMeta("migrated.players", VERSION);
            renameToBackup(playersDir, backupSiblingOf(PLAYERS));
            renameToBackup(waypointsDir, backupSiblingOf(WAYPOINTS));

            int count = migrated;
            Slimefun.logger().log(Level.INFO,
                    "[storage] Migrated {0} player(s) to the database. Flat backup: *.migrated-backup-{1}",
                    new Object[] { count, ts });
        } catch (Exception | LinkageError x) {
            Slimefun.logger().log(Level.SEVERE, x, () -> "[storage] Player-data migration FAILED - flat files kept intact, will retry next boot");
            // Do NOT set the flag, do NOT rename anything - retried next boot, no data loss.
        }
    }

    /**
     * Imports the files that came back after the migration, such as one an admin mended. They are moved to the backup before,
     * since importing them at every start would bring back what the player gave up in between.
     */
    private void importReturnedFiles(@Nonnull JdbcStorage playerStore, @Nonnull Set<UUID> players) {
        for (UUID uuid : players) {
            try {
                PlayerRows rows = readRows(uuid);

                if (rows != null && !rows.isEmpty()) {
                    moveToBackup(PLAYERS, uuid);
                    moveToBackup(WAYPOINTS, uuid);

                    if (migratePlayer(playerStore, uuid, rows)) {
                        Slimefun.logger().log(Level.INFO, "[storage] Imported the file of player {0} that came back", uuid);
                    }
                }
            } catch (IOException | RuntimeException x) {
                moveBack(PLAYERS, uuid);
                moveBack(WAYPOINTS, uuid);
                Slimefun.logger().log(Level.SEVERE, x, () -> "[storage] Could not import the file of player " + uuid + ", it is tried again at the next start");
            }
        }
    }

    private void moveToBackup(@Nonnull String dir, @Nonnull UUID uuid) throws IOException {
        File file = fileOf(new File(dir), uuid);

        if (file.exists()) {
            File backup = backupSiblingOf(dir);
            backup.mkdirs();
            Files.move(file.toPath(), fileOf(backup, uuid).toPath(), StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private void moveBack(@Nonnull String dir, @Nonnull UUID uuid) {
        File backup = fileOf(backupSiblingOf(dir), uuid);

        if (backup.exists()) {
            try {
                Files.move(backup.toPath(), fileOf(new File(dir), uuid).toPath());
            } catch (IOException x) {
                Slimefun.logger().log(Level.SEVERE, x, () -> "[storage] Could not put back " + backup);
            }
        }
    }

    @Nonnull
    private static File fileOf(@Nonnull File dir, @Nonnull UUID uuid) {
        return new File(dir, uuid + ".yml");
    }

    /**
     * What a player's files hold, or {@code null} when that makes no sense, after which the player is named and stays in the
     * backup alone.
     *
     * @throws IOException
     *             When a file cannot be read now, which another start may be able to
     */
    @Nullable
    private PlayerRows readRows(@Nonnull UUID uuid) throws IOException {
        try {
            return new PlayerRows(readPlayerFile(new File(PLAYERS), uuid), readPlayerFile(new File(WAYPOINTS), uuid));
        } catch (RuntimeException x) {
            Slimefun.logger().log(Level.SEVERE, x, () -> "[storage] The data of player " + uuid + " was not migrated, it cannot be understood. " + whereItIsKept(uuid));
            return null;
        }
    }

    @Nonnull
    private String whereItIsKept(@Nonnull UUID uuid) {
        return "It is kept in " + fileOf(backupSiblingOf(PLAYERS), uuid) + " or the waypoints backup beside it. To import it, mend the file, put it back into " + PLAYERS + " or " + WAYPOINTS + " and restart";
    }

    /**
     * Imports one player and names what the database refuses of them, which would fail alike at every start.
     *
     * @throws RuntimeException
     *             When the database itself does not work, which the next start may find mended
     */
    private boolean migratePlayer(@Nonnull JdbcStorage playerStore, @Nonnull UUID uuid, @Nullable PlayerRows rows) {
        if (rows == null) {
            return false;
        }

        ImportReport report = importOnceMore(playerStore, uuid, rows);

        if (report == null) {
            return false;
        }

        if (!rows.getUnusable().isEmpty()) {
            Slimefun.logger().log(Level.WARNING, "[storage] Not migrated for player {0}, since no server uses such a number: {1}. {2}", new Object[] { uuid, rows.getUnusable(), whereItIsKept(uuid) });
        }

        if (!report.getRefused().isEmpty()) {
            Slimefun.logger().log(Level.WARNING, "[storage] Not migrated for player {0}, since the database refuses it: {1}. {2}", new Object[] { uuid, report.getRefused(), whereItIsKept(uuid) });
        }

        for (int number : report.getTakenBackpacks()) {
            Slimefun.logger().log(Level.WARNING, "[storage] Backpack #{0} of player {1} was not migrated: the database already has one of that number with other contents. The old one is kept in {2}", new Object[] { number, uuid, fileOf(backupSiblingOf(PLAYERS), uuid) });
        }

        return true;
    }

    /** Tries it a second time, since a connection that broke is opened anew. Returns {@code null} when the player is refused. */
    @Nullable
    private ImportReport importOnceMore(JdbcStorage playerStore, UUID uuid, PlayerRows rows) {
        try {
            return playerStore.importPlayer(uuid, rows);
        } catch (IllegalStateException first) {
            try {
                return playerStore.importPlayer(uuid, rows);
            } catch (IllegalStateException x) {
                if (!playerStore.isWorking()) {
                    throw x;
                }

                Slimefun.logger().log(Level.SEVERE, x, () -> "[storage] The data of player " + uuid + " was not migrated, the database refuses it. " + whereItIsKept(uuid));
                return null;
            }
        }
    }

    /** The players with a file in the directory; a file with another name is none of ours. */
    @Nonnull
    private static Set<UUID> playersIn(@Nonnull File dir) {
        Set<UUID> players = new HashSet<>();

        for (File file : filesOf(dir, ".yml")) {
            try {
                players.add(UUID.fromString(nameWithout(file, ".yml")));
            } catch (IllegalArgumentException notAUuid) {
                Slimefun.logger().log(Level.WARNING, "[storage] Not migrated, it names no player: {0}", file.getPath());
            }
        }

        return players;
    }

    /** What a player's file holds; one that is no YAML is named and stays in the backup alone. */
    @Nonnull
    private Map<String, Object> readPlayerFile(@Nonnull File dir, @Nonnull UUID uuid) throws IOException {
        File file = fileOf(dir, uuid);

        if (!file.exists()) {
            return Collections.emptyMap();
        }

        try {
            return RawYaml.parse(RawYaml.read(file));
        } catch (YAMLException x) {
            Slimefun.logger().log(Level.WARNING, x, () -> "[storage] Not migrated, " + file.getPath() + " is no valid YAML. " + whereItIsKept(uuid));
            return Collections.emptyMap();
        }
    }

    /**
     * The menus of a world as they are stored, since the machine of an addon that is missing now cannot be built.
     */
    @Nonnull
    private static Map<Location, String> readWorldInventories(@Nonnull World world) throws IOException {
        Map<Location, String> inventories = new HashMap<>();

        for (File file : filesOf(new File(BlockStorage.PATH_INVENTORIES), ".sfi")) {
            if (file.getName().startsWith(world.getName() + ";")) {
                Location location = BlockStorage.deserializeLocation(nameWithout(file, ".sfi"));

                if (location == null) {
                    Slimefun.logger().log(Level.WARNING, "[storage] Not migrated, it names no block: {0}", file.getPath());
                } else {
                    inventories.put(location, RawYaml.read(file));
                }
            }
        }

        return inventories;
    }

    @Nonnull
    private static Map<String, String> readUniversalInventories(@Nonnull File dir) throws IOException {
        Map<String, String> inventories = new HashMap<>();

        for (File file : filesOf(dir, ".sfi")) {
            inventories.put(nameWithout(file, ".sfi"), RawYaml.read(file));
        }

        return inventories;
    }

    @Nonnull
    private static File[] filesOf(@Nonnull File dir, @Nonnull String extension) {
        File[] files = dir.listFiles((parent, name) -> name.endsWith(extension));
        return files == null ? new File[0] : files;
    }

    @Nonnull
    private static String nameWithout(@Nonnull File file, @Nonnull String extension) {
        return file.getName().substring(0, file.getName().length() - extension.length());
    }

    @Nonnull
    private File backupSiblingOf(@Nonnull String path) {
        String trimmed = path.endsWith("/") ? path.substring(0, path.length() - 1) : path;
        return new File(trimmed + ".migrated-backup-" + ts);
    }

    private void renameToBackup(@Nonnull File src, @Nonnull File dst) {
        if (!src.exists()) {
            return;
        }

        try {
            Files.move(src.toPath(), dst.toPath(), StandardCopyOption.REPLACE_EXISTING);
            Slimefun.logger().log(Level.INFO, "[storage] Backed up \"{0}\" to \"{1}\"", new Object[] { src.getPath(), dst.getPath() });
        } catch (IOException e) {
            // Never delete flat data - if the rename itself fails, just leave it where it was.
            Slimefun.logger().log(Level.SEVERE, e, () -> "[storage] Could not back up \"" + src.getPath() + "\" - flat data left in place");
        }
    }

    private void backupWorldSfiFiles(@Nonnull World world) {
        File dir = new File(BlockStorage.PATH_INVENTORIES);
        File[] files = dir.listFiles();

        if (files == null) {
            return;
        }

        String prefix = world.getName() + ";";
        File backupDir = null;

        for (File file : files) {
            if (!file.getName().startsWith(prefix) || !file.getName().endsWith(".sfi")) {
                continue;
            }

            if (backupDir == null) {
                backupDir = backupSiblingOf(BlockStorage.PATH_INVENTORIES);
                backupDir.mkdirs();
            }

            try {
                Files.move(file.toPath(), new File(backupDir, file.getName()).toPath(), StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException e) {
                Slimefun.logger().log(Level.SEVERE, e, () -> "[storage] Could not back up flat inventory file \"" + file.getName() + '"');
            }
        }
    }

    private boolean hasWorldInventoryFiles(@Nonnull World world) {
        File[] files = new File(BlockStorage.PATH_INVENTORIES).listFiles();

        if (files == null) {
            return false;
        }

        String prefix = world.getName() + ";";

        for (File file : files) {
            if (file.getName().startsWith(prefix) && file.getName().endsWith(".sfi")) {
                return true;
            }
        }

        return false;
    }

    private boolean hasChunkEntryForWorld(@Nonnull World world) {
        File chunks = new File(BlockStorage.PATH_CHUNKS + "chunks.sfc");

        if (!chunks.exists()) {
            return false;
        }

        FileConfiguration cfg = YamlConfiguration.loadConfiguration(chunks);
        String prefix = world.getName() + ";";

        for (String key : cfg.getKeys(false)) {
            if (key.startsWith(prefix)) {
                return true;
            }
        }

        return false;
    }
}
