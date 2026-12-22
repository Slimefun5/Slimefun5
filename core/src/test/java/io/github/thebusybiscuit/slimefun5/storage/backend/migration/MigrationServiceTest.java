package io.github.thebusybiscuit.slimefun5.storage.backend.migration;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Map;
import java.util.UUID;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.World.Environment;
import org.bukkit.WorldCreator;
import org.bukkit.block.Block;
import org.bukkit.configuration.serialization.ConfigurationSerialization;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;

import io.github.thebusybiscuit.slimefun5.api.researches.Research;
import io.github.thebusybiscuit.slimefun5.implementation.Slimefun;
import io.github.thebusybiscuit.slimefun5.libraries.keys.NamespacedKey;
import io.github.thebusybiscuit.slimefun5.storage.backend.jdbc.JdbcBackend;
import io.github.thebusybiscuit.slimefun5.storage.backend.jdbc.JdbcStorage;
import io.github.thebusybiscuit.slimefun5.utils.FileUtils;

import me.mrCookieSlime.CSCoreLibPlugin.Configuration.Config;
import me.mrCookieSlime.Slimefun.api.BlockInfoConfig;
import me.mrCookieSlime.Slimefun.api.BlockStorage;
import me.mrCookieSlime.Slimefun.api.inventory.BlockMenu;
import me.mrCookieSlime.Slimefun.api.inventory.BlockMenuPreset;
import me.mrCookieSlime.Slimefun.api.item_transport.ItemTransportFlow;

class MigrationServiceTest {

    private static ServerMock server;
    private static World world;

    @BeforeAll
    public static void load() {
        server = MockBukkit.mock();
        MockBukkit.load(Slimefun.class);
        world = server.createWorld(WorldCreator.name("migration-world").environment(Environment.NORMAL));

        // MockBukkit doesn't always trigger ItemStack/ItemMeta's static ConfigurationSerialization
        // registration, needed for YamlConfiguration (de)serialization of inventory contents.
        ConfigurationSerialization.registerClass(ItemStack.class);
        ConfigurationSerialization.registerClass(ItemMeta.class);
    }

    @AfterAll
    public static void unload() throws IOException {
        MockBukkit.unmock();
        FileUtils.deleteDirectory(new File("data-storage"));
    }

    /**
     * Minimal concrete {@link BlockMenuPreset} for exercising {@link BlockMenu} construction
     * without needing a registered SlimefunItem.
     */
    private static final class TestBlockMenuPreset extends BlockMenuPreset {

        TestBlockMenuPreset(String id) {
            super(id, "Test Menu", false);
        }

        @Override
        public void init() {
            setSize(9);
        }

        @Override
        public boolean canOpen(Block b, Player p) {
            return true;
        }

        @Override
        public int[] getSlotsAccessedByItemTransport(ItemTransportFlow flow) {
            return new int[0];
        }
    }

    @Test
    void testMigrateWorldIfNeededMovesFlatDataIntoH2WithBackupAndIsIdempotent() {
        // Seed one block: stored-blocks/<world>/TEST.sfb
        Location blockLocation = new Location(world, 10, 64, 10);

        BlockInfoConfig info = new BlockInfoConfig();
        info.setValue("id", "TEST");

        File blocksDir = new File(BlockStorage.PATH_BLOCKS + world.getName());
        blocksDir.mkdirs();
        Config blockFile = new Config(new File(blocksDir, "TEST.sfb"));
        blockFile.setValue(BlockStorage.serializeLocation(blockLocation), BlockStorage.serializeBlockInfo(info));
        blockFile.save();

        // Seed one chunk entry: stored-chunks/chunks.sfc
        File chunksDir = new File(BlockStorage.PATH_CHUNKS);
        chunksDir.mkdirs();
        Config chunksFile = new Config(new File(chunksDir, "chunks.sfc"));
        chunksFile.setValue(world.getName() + ";Chunk;0;0", "{\"k\":\"v\"}");
        chunksFile.save();

        // Seed one inventory: stored-inventories/<world>;x;y;z.sfi
        Location invLocation = new Location(world, 20, 64, 20);
        BlockMenuPreset preset = new TestBlockMenuPreset("MIGRATION_TEST_PRESET");
        BlockMenu menu = new BlockMenu(preset, invLocation);
        menu.replaceExistingItem(0, new ItemStack(Material.DIAMOND, 1));
        menu.save(invLocation);

        JdbcBackend jdbc = new JdbcBackend("jdbc:h2:mem:sf_migration;DB_CLOSE_DELAY=-1");

        try {
            MigrationService migration = new MigrationService(jdbc, 12345L);

            migration.migrateWorldIfNeeded(world);

            Map<String, Map<Location, Config>> blocks = jdbc.loadWorldBlocks(world);
            Assertions.assertTrue(blocks.containsKey("TEST"), "the migrated block id must be present in H2");
            Assertions.assertEquals("TEST", blocks.get("TEST").get(blockLocation).getString("id"));

            Map<String, BlockInfoConfig> chunks = jdbc.loadChunksForWorld(world);
            String chunkKey = BlockStorage.serializeChunk(world, 0, 0);
            Assertions.assertTrue(chunks.containsKey(chunkKey), "the migrated chunk entry must be present in H2");
            Assertions.assertEquals("v", chunks.get(chunkKey).getString("k"));

            Map<Location, BlockMenu> inventories = jdbc.loadWorldInventories(world);
            Assertions.assertTrue(inventories.containsKey(invLocation), "the migrated inventory must be present in H2");
            Assertions.assertEquals(Material.DIAMOND, inventories.get(invLocation).getItemInSlot(0).getType());

            File backupDir = new File(BlockStorage.PATH_BLOCKS + world.getName() + ".migrated-backup-12345");
            Assertions.assertTrue(backupDir.isDirectory(), "flat block dir must be renamed to the backup sibling");
            Assertions.assertFalse(blocksDir.exists(), "the original flat block dir must be gone");

            Assertions.assertNotNull(jdbc.getMeta("migrated.world." + world.getName()), "the per-world migration flag must be set");

            // Second call: the flat dir is gone and the flag is set - must be a silent no-op.
            Assertions.assertDoesNotThrow(() -> migration.migrateWorldIfNeeded(world));
        } finally {
            jdbc.close();
        }
    }

    @Test
    void testMigrateWorldIfNeededLeavesFlatDataIntactWhenH2WriteFails() {
        World failWorld = server.createWorld(WorldCreator.name("migration-world-fail").environment(Environment.NORMAL));

        // Seed one block, same as the happy-path test.
        Location blockLocation = new Location(failWorld, 5, 64, 5);
        BlockInfoConfig info = new BlockInfoConfig();
        info.setValue("id", "TEST");

        File blocksDir = new File(BlockStorage.PATH_BLOCKS + failWorld.getName());
        blocksDir.mkdirs();
        Config blockFile = new Config(new File(blocksDir, "TEST.sfb"));
        blockFile.setValue(BlockStorage.serializeLocation(blockLocation), BlockStorage.serializeBlockInfo(info));
        blockFile.save();

        JdbcBackend jdbc = new JdbcBackend("jdbc:h2:mem:sf_migration_fail;DB_CLOSE_DELAY=-1");
        MigrationService migration = new MigrationService(jdbc, 99999L);

        // Close the H2 connection up front so the migration's first flush throws - simulates any
        // failed DB write mid-migration. getMeta/setMeta can't be asserted afterwards (connection is
        // closed), so we only assert on the filesystem state.
        jdbc.close();

        Assertions.assertDoesNotThrow(() -> migration.migrateWorldIfNeeded(failWorld));

        Assertions.assertTrue(blocksDir.isDirectory(), "flat block dir must remain in place after a failed H2 write");

        File backupDir = new File(BlockStorage.PATH_BLOCKS + failWorld.getName() + ".migrated-backup-99999");
        Assertions.assertFalse(backupDir.exists(), "no backup sibling must be created when migration fails");
    }

    @Test
    void testMigrationCarriesOverTheMachinesOfAMissingAddon() throws IOException {
        World planet = server.createWorld(WorldCreator.name("migration-missing").environment(Environment.NORMAL));
        Location machine = new Location(planet, 1, 64, 1);
        BlockMenuPreset installed = new TestBlockMenuPreset("MIGRATION_MISSING_ADDON");
        BlockMenu menu = new BlockMenu(installed, machine);
        menu.replaceExistingItem(0, new ItemStack(Material.DIAMOND, 5));
        menu.save(machine);
        File universal = new File(BlockStorage.PATH_UNIVERSAL_INVENTORIES);
        universal.mkdirs();
        Config chest = new Config(new File(universal, "MIGRATION_MISSING_UNIVERSAL.sfi"));
        chest.setValue("preset", "MIGRATION_MISSING_UNIVERSAL");
        chest.setValue("0", new ItemStack(Material.EMERALD, 2));
        chest.save();
        Slimefun.getRegistry().getMenuPresets().remove("MIGRATION_MISSING_ADDON");
        JdbcBackend jdbc = new JdbcBackend("jdbc:h2:mem:sf_migration_missing;DB_CLOSE_DELAY=-1");

        try {
            MigrationService migration = new MigrationService(jdbc, 777L);
            migration.migrateWorldIfNeeded(planet);
            migration.migrateUniversalIfNeeded();
            Assertions.assertTrue(jdbc.loadWorldInventories(planet).isEmpty());

            new TestBlockMenuPreset("MIGRATION_MISSING_ADDON");
            new TestBlockMenuPreset("MIGRATION_MISSING_UNIVERSAL");
            Assertions.assertEquals(new ItemStack(Material.DIAMOND, 5), jdbc.loadWorldInventories(planet).get(machine).getItemInSlot(0));
            Assertions.assertEquals(2, jdbc.loadUniversalInventories().get("MIGRATION_MISSING_UNIVERSAL").getItemInSlot(0).getAmount());
        } finally {
            jdbc.close();
        }
    }

    @Test
    void testMigrationCarriesOverPlayerDataNothingUnderstandsYet() throws Exception {
        UUID player = UUID.randomUUID();
        UUID onlyWaypoints = UUID.randomUUID();
        File players = new File("data-storage/Slimefun/Players");
        File waypoints = new File("data-storage/Slimefun/waypoints");
        players.mkdirs();
        waypoints.mkdirs();
        write(new File(players, player + ".yml"), "researches:\n  '71001': true\nbackpacks:\n  '0':\n    size: 9\n    contents:\n      '2': {'==': org.bukkit.inventory.ItemStack, v: 1, type: FROM_A_NEWER_MINECRAFT}\n");
        write(new File(players, UUID.randomUUID() + ".yml"), "researches: {{{");
        write(new File(waypoints, onlyWaypoints + ".yml"), "BASE:\n  x: 1.0\n  y: 2.0\n  z: 3.0\n  pitch: 0.0\n  yaw: 0.0\n  world: migration-planet\n  name: Base\n");
        String url = "jdbc:h2:mem:sf_migration_players;DB_CLOSE_DELAY=-1";
        JdbcBackend jdbc = new JdbcBackend("jdbc:h2:mem:sf_migration_players_meta;DB_CLOSE_DELAY=-1");
        JdbcStorage storage = new JdbcStorage("test", url);

        try {
            new MigrationService(jdbc, 778L).migratePlayerDataIfNeeded(storage);

            Research research = new Research(new NamespacedKey(Slimefun.instance(), "migrated"), 71001, "Migrated", 1);
            Slimefun.getRegistry().getResearches().add(research);
            server.createWorld(WorldCreator.name("migration-planet").environment(Environment.NORMAL));
            Assertions.assertTrue(storage.loadPlayerData(player).getResearches().contains(research));
            Assertions.assertEquals(1, storage.loadPlayerData(player).getBackpack(0).getUnreadableItems().size());
            Assertions.assertEquals(1, storage.loadPlayerData(onlyWaypoints).getWaypoints().size());
            Assertions.assertFalse(players.exists());
        } finally {
            jdbc.close();
            storage.close();
        }
    }

    private static void write(File file, String content) throws IOException {
        Files.write(file.toPath(), content.getBytes(StandardCharsets.UTF_8));
    }
}
