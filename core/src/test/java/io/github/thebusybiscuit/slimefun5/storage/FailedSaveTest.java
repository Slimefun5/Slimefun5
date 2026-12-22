package io.github.thebusybiscuit.slimefun5.storage;

import java.io.File;
import java.io.IOException;
import java.util.Collections;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.logging.Level;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.configuration.serialization.ConfigurationSerialization;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockbukkit.mockbukkit.MockBukkit;

import io.github.thebusybiscuit.slimefun5.implementation.Slimefun;
import io.github.thebusybiscuit.slimefun5.storage.backend.BlockStorageBackend;
import io.github.thebusybiscuit.slimefun5.storage.backend.jdbc.PickyDatabase;
import io.github.thebusybiscuit.slimefun5.storage.backend.legacy.LegacyFileBackend;
import io.github.thebusybiscuit.slimefun5.utils.FileUtils;

import me.mrCookieSlime.CSCoreLibPlugin.Configuration.Config;
import me.mrCookieSlime.Slimefun.api.BlockStorage;
import me.mrCookieSlime.Slimefun.api.inventory.BlockMenu;
import me.mrCookieSlime.Slimefun.api.inventory.BlockMenuPreset;
import me.mrCookieSlime.Slimefun.api.item_transport.ItemTransportFlow;

/** What a save could not write is written by the next one, beneath what changed since. */
class FailedSaveTest {

    private World world;
    private PickyDatabase database;
    private BlockStorageBackend backend;
    private BlockStorage storage;
    private String refusedText;

    @BeforeEach
    void setUp() {
        world = MockBukkit.mock().addSimpleWorld("failing");
        MockBukkit.load(Slimefun.class);
        ConfigurationSerialization.registerClass(ItemStack.class);
        ConfigurationSerialization.registerClass(ItemMeta.class);
        new File(BlockStorage.PATH_BLOCKS + "failing").mkdirs();
        new File(BlockStorage.PATH_INVENTORIES).mkdirs();
        new File(BlockStorage.PATH_UNIVERSAL_INVENTORIES).mkdirs();
        new File(BlockStorage.PATH_CHUNKS).mkdirs();
    }

    @AfterEach
    void tearDown() throws IOException {
        Slimefun.logger().setFilter(null);
        MockBukkit.unmock();
        FileUtils.deleteDirectory(new File("data-storage"));
    }

    private void use(String name) {
        database = new PickyDatabase("jdbc:h2:mem:failing_" + UUID.randomUUID().toString().replace('-', '_') + ";DB_CLOSE_DELAY=-1", value -> refusedText != null && value != null && value.contains(refusedText));
        backend = name.equals("jdbc") ? database.blockStorage() : new LegacyFileBackend();
        Slimefun.setBlockStorageBackendForTesting(backend);
        Slimefun.getRegistry().getWorlds().remove(world.getName());
        storage = new BlockStorage(world);
    }

    /** A folder in the place of the temporary file keeps the flat files from being replaced. */
    private void setWorking(boolean working, String... ids) throws IOException {
        database.setDown(!working);

        for (String id : ids) {
            File blocker = new File(BlockStorage.PATH_BLOCKS + "failing/" + id + ".sfb.tmp");

            if (working) {
                FileUtils.deleteDirectory(blocker);
            } else {
                blocker.mkdirs();
            }
        }
    }

    @ParameterizedTest
    @ValueSource(strings = { "jdbc", "legacy" })
    void aFailedSaveIsMadeUpForWithoutUndoingWhatIsNewer(String name) throws IOException {
        use(name);
        BlockStorage.addBlockInfo(at(1), "id", "A");
        storage.save();
        BlockStorage.addBlockInfo(at(1), "charge", "10");
        BlockStorage.addBlockInfo(at(2), "id", "A");
        BlockStorage.addBlockInfo(at(3), "id", "A");

        setWorking(false, "A");
        storage.save();
        storage.save();
        BlockStorage.addBlockInfo(at(1), "charge", "20");
        BlockStorage.addBlockInfo(at(4), "id", "A");
        setWorking(true, "A");
        storage.save();

        Map<Location, Config> blocks = backend.loadWorldBlocks(world).get("A");
        Assertions.assertEquals(positions(1, 2, 3, 4), blocks.keySet());
        Assertions.assertEquals("20", blocks.get(at(1)).getString("charge"));
    }

    @ParameterizedTest
    @ValueSource(strings = { "jdbc", "legacy" })
    void aBlockBrokenAndReplacedWhileNothingIsWrittenIsTheNewOne(String name) throws IOException {
        use(name);
        BlockStorage.addBlockInfo(at(1), "id", "A");
        BlockStorage.addBlockInfo(at(2), "id", "A");
        storage.save();

        setWorking(false, "A", "B");
        BlockStorage.deleteLocationInfoUnsafely(at(1), true);
        BlockStorage.deleteLocationInfoUnsafely(at(2), true);
        storage.save();
        BlockStorage.addBlockInfo(at(1), "id", "B");
        storage.save();
        setWorking(true, "A", "B");
        storage.save();
        storage.save();

        Map<String, Map<Location, Config>> blocks = backend.loadWorldBlocks(world);
        Assertions.assertEquals(positions(1), blocks.get("B").keySet());
        Assertions.assertTrue(blocks.getOrDefault("A", Collections.emptyMap()).isEmpty());
    }

    @Test
    void chunksMenusAndUniversalMenusAreWrittenByTheNextSave() throws IOException {
        use("jdbc");
        new NineSlots("FAILING_MENU", false);
        new NineSlots("FAILING_UNIVERSAL", true);
        BlockStorage.addBlockInfo(at(1), "id", "FAILING_MENU");
        BlockStorage.addBlockInfo(at(2), "id", "FAILING_UNIVERSAL");

        setWorking(false);
        BlockStorage.getInventory(at(1)).replaceExistingItem(3, new ItemStack(Material.DIAMOND));
        BlockStorage.getUniversalInventory("FAILING_UNIVERSAL").replaceExistingItem(3, new ItemStack(Material.EMERALD));
        BlockStorage.setChunkInfo(world, 5, 6, "oil", "7");
        storage.save();
        BlockStorage.saveChunks();
        setWorking(true);
        storage.save();
        BlockStorage.saveChunks();

        Assertions.assertEquals(Material.DIAMOND, backend.loadInventoryIfPresent(at(1), BlockMenuPreset.getPreset("FAILING_MENU")).getItemInSlot(3).getType());
        Assertions.assertEquals(Material.EMERALD, backend.loadUniversalInventories().get("FAILING_UNIVERSAL").getItemInSlot(3).getType());
        Assertions.assertEquals("7", backend.loadChunksForWorld(world).get(BlockStorage.serializeChunk(world, 5, 6)).getString("oil"));
    }

    @Test
    void aMenuThatChangesWhileItIsWrittenIsWrittenAgain() {
        use("jdbc");
        new NineSlots("CHANGING_MENU", false);
        BlockStorage.addBlockInfo(at(1), "id", "CHANGING_MENU");
        BlockMenu menu = BlockStorage.getInventory(at(1));
        menu.replaceExistingItem(3, new ItemStack(Material.DIAMOND));
        database.beforeNextWrite(() -> menu.replaceExistingItem(3, new ItemStack(Material.EMERALD)));

        backend.flushInventories(Collections.singletonMap(at(1), menu));
        backend.flushInventories(Collections.singletonMap(at(1), menu));

        Assertions.assertEquals(Material.EMERALD, backend.loadInventoryIfPresent(at(1), BlockMenuPreset.getPreset("CHANGING_MENU")).getItemInSlot(3).getType());
    }

    @Test
    void theContentsOfABrokenMachineAreNotGivenAgainWhenDeletingThemFailed() throws IOException {
        use("jdbc");
        new NineSlots("DELETED_MENU", false);
        BlockStorage.addBlockInfo(at(1), "id", "DELETED_MENU");
        BlockStorage.addBlockInfo(at(2), "id", "DELETED_MENU");
        BlockStorage.getInventory(at(1)).replaceExistingItem(3, new ItemStack(Material.DIAMOND));
        BlockStorage.getInventory(at(2)).replaceExistingItem(3, new ItemStack(Material.DIAMOND));
        storage.save();

        setWorking(false);
        BlockStorage.deleteLocationInfoUnsafely(at(1), true);
        BlockStorage.deleteLocationInfoUnsafely(at(2), true);
        setWorking(true);
        BlockStorage.addBlockInfo(at(1), "id", "DELETED_MENU");
        Assertions.assertNull(BlockStorage.getInventory(at(1)).getItemInSlot(3));

        storage.save();
        Assertions.assertNull(backend.loadInventoryIfPresent(at(1), BlockMenuPreset.getPreset("DELETED_MENU")).getItemInSlot(3));
        Assertions.assertNull(backend.loadInventoryIfPresent(at(2), BlockMenuPreset.getPreset("DELETED_MENU")));
    }

    @Test
    void anOutageIsLoggedOnce() throws IOException {
        use("jdbc");
        AtomicInteger errors = countErrors();
        setWorking(false);

        for (int round = 0; round < 3; round++) {
            for (int x = 0; x < 20; x++) {
                BlockStorage.addBlockInfo(at(x), "id", "A");
                BlockStorage.setChunkInfo(world, x, 0, "oil", "7");
            }

            storage.save();
            BlockStorage.saveChunks();
        }

        Assertions.assertEquals(1, errors.get());
    }

    @Test
    void aBlockTheDatabaseRefusesDoesNotHoldUpTheOthers() {
        use("jdbc");
        AtomicInteger errors = countErrors();
        refusedText = "\u5bb6";

        for (int x = 0; x < 1_200; x++) {
            BlockStorage.addBlockInfo(at(x), "id", "A");
        }

        BlockStorage.addBlockInfo(at(700), "text", "\u5bb6");
        storage.save();
        BlockStorage.addBlockInfo(at(700), "text", "\u5bb6\u5bb6");
        BlockStorage.addBlockInfo(at(1_200), "id", "A");
        storage.save();

        Set<Location> stored = backend.loadWorldBlocks(world).get("A").keySet();
        Assertions.assertEquals(1_200, stored.size());
        Assertions.assertFalse(stored.contains(at(700)));
        Assertions.assertEquals("\u5bb6\u5bb6", BlockStorage.getLocationInfo(at(700), "text"));
        Assertions.assertEquals(1, errors.get());
    }

    /** Opens the file of an id for a new change while the old change to it is still being written. */
    @Test
    void aChangeDuringTheWriteDoesNotUndoIt() {
        use("legacy");
        PendingBlocks pending = new PendingBlocks(id -> new Config(BlockStorage.PATH_BLOCKS + "failing/" + id + ".sfb"));
        pending.change("A", at(1), "{\"id\":\"A\"}");

        PendingBlocks taken = pending.take();
        pending.change("A", at(2), "{\"id\":\"A\"}");
        Assertions.assertTrue(backend.flushBlocks(world, taken.getConfigs()).isEmpty());
        pending.addWrittenMeanwhile(taken);
        backend.flushBlocks(world, pending.take().getConfigs());

        Assertions.assertEquals(positions(1, 2), backend.loadWorldBlocks(world).get("A").keySet());
    }

    private static AtomicInteger countErrors() {
        AtomicInteger errors = new AtomicInteger();
        Slimefun.logger().setFilter(entry -> {
            if (entry.getLevel() == Level.SEVERE) {
                errors.incrementAndGet();
            }

            return true;
        });
        return errors;
    }

    private Location at(int x) {
        return new Location(world, x, 64, 0);
    }

    private Set<Location> positions(int... xs) {
        Set<Location> positions = new HashSet<>();

        for (int x : xs) {
            positions.add(at(x));
        }

        return positions;
    }

    private static final class NineSlots extends BlockMenuPreset {

        private NineSlots(String id, boolean universal) {
            super(id, "Menu", universal);
        }

        @Override
        public void init() {
            setSize(9);
        }

        @Override
        public boolean canOpen(Block block, Player player) {
            return true;
        }

        @Override
        public int[] getSlotsAccessedByItemTransport(ItemTransportFlow flow) {
            return new int[0];
        }
    }
}
