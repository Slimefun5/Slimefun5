package io.github.thebusybiscuit.slimefun5.storage.backend;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Collections;
import java.util.Locale;
import java.util.UUID;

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
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockbukkit.mockbukkit.MockBukkit;

import io.github.thebusybiscuit.slimefun5.implementation.Slimefun;
import io.github.thebusybiscuit.slimefun5.storage.backend.jdbc.JdbcBackend;
import io.github.thebusybiscuit.slimefun5.storage.backend.legacy.LegacyFileBackend;
import io.github.thebusybiscuit.slimefun5.utils.FileUtils;

import me.mrCookieSlime.Slimefun.api.BlockStorage;
import me.mrCookieSlime.Slimefun.api.inventory.BlockMenu;
import me.mrCookieSlime.Slimefun.api.inventory.BlockMenuPreset;
import me.mrCookieSlime.Slimefun.api.inventory.UniversalBlockMenu;
import me.mrCookieSlime.Slimefun.api.item_transport.ItemTransportFlow;

/** The menu of a machine keeps the items this server cannot read, as a backpack does. */
class MenuPreservationTest {

    private static final String PRESET = "MENU_PRESERVATION";
    private static final String READABLE = "'1': {'==': org.bukkit.inventory.ItemStack, v: 1, type: DIAMOND, amount: 4}\n";
    private static final String FROM_A_NEWER_MINECRAFT = "'2': {'==': org.bukkit.inventory.ItemStack, v: 1, type: NOT_YET_KNOWN, amount: 3}\n";
    private static final String FROM_A_MISSING_PLUGIN = "'2': {'==': com.example.MissingItem, type: EMERALD}\n";

    private final String jdbcUrl = "jdbc:h2:mem:menus_" + UUID.randomUUID().toString().replace('-', '_') + ";DB_CLOSE_DELAY=-1";
    private Location machine;

    @BeforeEach
    void setUp() {
        World world = MockBukkit.mock().addSimpleWorld("menus");
        MockBukkit.load(Slimefun.class);
        ConfigurationSerialization.registerClass(ItemStack.class);
        ConfigurationSerialization.registerClass(ItemMeta.class);
        machine = new Location(world, 1, 64, 1);
        new NineSlots(PRESET, false);
        new File(BlockStorage.PATH_INVENTORIES).mkdirs();
        new File(BlockStorage.PATH_UNIVERSAL_INVENTORIES).mkdirs();
    }

    @AfterEach
    void tearDown() throws IOException {
        MockBukkit.unmock();
        FileUtils.deleteDirectory(new File("data-storage"));
    }

    @ParameterizedTest
    @ValueSource(strings = { "jdbc", "legacy" })
    void anUnreadableItemReturnsToItsSlot(String name) throws Exception {
        BlockStorageBackend backend = backend(name);
        store(backend, READABLE + FROM_A_NEWER_MINECRAFT);

        save(backend, load(backend));
        save(backend, load(backend));
        Assertions.assertTrue(stored(name).contains("NOT_YET_KNOWN"), stored(name));

        store(backend, stored(name).replace("NOT_YET_KNOWN", "EMERALD"));
        BlockMenu readable = load(backend);
        Assertions.assertEquals(new ItemStack(Material.EMERALD, 3), readable.getItemInSlot(2));
        Assertions.assertEquals(new ItemStack(Material.DIAMOND, 4), readable.getItemInSlot(1));

        save(backend, readable);
        save(backend, load(backend));
        Assertions.assertEquals(3, amountOf(load(backend), Material.EMERALD));
    }

    @ParameterizedTest
    @ValueSource(strings = { "jdbc", "legacy" })
    void anUnreadableItemMakesRoomForWhatTookItsSlot(String name) throws Exception {
        BlockStorageBackend backend = backend(name);
        store(backend, READABLE + FROM_A_NEWER_MINECRAFT);
        BlockMenu menu = load(backend);
        menu.replaceExistingItem(2, new ItemStack(Material.GOLD_INGOT, 5));
        save(backend, menu);

        store(backend, stored(name).replace("NOT_YET_KNOWN", "EMERALD"));

        Assertions.assertEquals(new ItemStack(Material.GOLD_INGOT, 5), load(backend).getItemInSlot(2));
        Assertions.assertEquals(3, amountOf(load(backend), Material.EMERALD));
    }

    @ParameterizedTest
    @ValueSource(strings = { "jdbc", "legacy" })
    void anUnreadableItemWaitsWhileTheMenuIsFull(String name) throws Exception {
        BlockStorageBackend backend = backend(name);
        store(backend, FROM_A_NEWER_MINECRAFT);
        BlockMenu menu = load(backend);

        for (int slot = 0; slot < 9; slot++) {
            menu.replaceExistingItem(slot, new ItemStack(Material.GOLD_INGOT));
        }

        save(backend, menu);
        store(backend, stored(name).replace("NOT_YET_KNOWN", "EMERALD"));

        BlockMenu full = load(backend);
        Assertions.assertEquals(9, amountOf(full, Material.GOLD_INGOT));
        Assertions.assertEquals(0, amountOf(full, Material.EMERALD));

        full.replaceExistingItem(7, null);
        save(backend, full);
        Assertions.assertEquals(new ItemStack(Material.EMERALD, 3), load(backend).getItemInSlot(7));
    }

    @ParameterizedTest
    @ValueSource(strings = { "jdbc", "legacy" })
    void anItemOfAMissingPluginDoesNotTakeTheOthersWithIt(String name) throws Exception {
        BlockStorageBackend backend = backend(name);
        store(backend, READABLE + FROM_A_MISSING_PLUGIN);

        save(backend, load(backend));
        save(backend, load(backend));

        Assertions.assertEquals(new ItemStack(Material.DIAMOND, 4), load(backend).getItemInSlot(1));
        Assertions.assertTrue(stored(name).contains("com.example.MissingItem"), stored(name));
    }

    @ParameterizedTest
    @ValueSource(strings = { "jdbc", "legacy" })
    void aUniversalMenuKeepsItToo(String name) throws Exception {
        new NineSlots("MENU_PRESERVATION_UNIVERSAL", true);
        BlockStorageBackend backend = backend(name);
        storeUniversal(backend, FROM_A_NEWER_MINECRAFT);

        for (int round = 0; round < 2; round++) {
            UniversalBlockMenu menu = backend.loadUniversalInventories().get("MENU_PRESERVATION_UNIVERSAL");
            menu.replaceExistingItem(4, new ItemStack(Material.STICK));
            backend.flushUniversalInventories(Collections.singletonMap("MENU_PRESERVATION_UNIVERSAL", menu));
        }

        Assertions.assertTrue(storedUniversal(name).contains("NOT_YET_KNOWN"), storedUniversal(name));
        Assertions.assertTrue(storedUniversal(name).toUpperCase(Locale.ROOT).contains("STICK"), storedUniversal(name));
    }

    private BlockStorageBackend backend(String name) {
        return name.equals("jdbc") ? new JdbcBackend(jdbcUrl) : new LegacyFileBackend();
    }

    private BlockMenu load(BlockStorageBackend backend) {
        return backend.loadWorldInventories(machine.getWorld()).get(machine);
    }

    private void save(BlockStorageBackend backend, BlockMenu menu) {
        menu.markDirty();
        backend.flushInventories(Collections.singletonMap(machine, menu));
    }

    private static int amountOf(BlockMenu menu, Material type) {
        return menu.toInventory().all(type).values().stream().mapToInt(ItemStack::getAmount).sum();
    }

    private void store(BlockStorageBackend backend, String items) throws Exception {
        String text = items.contains("preset:") ? items : "preset: " + PRESET + "\n" + items;

        if (backend instanceof JdbcBackend) {
            ((JdbcBackend) backend).importInventoriesOrThrow(Collections.singletonMap(machine, text));
        } else {
            Files.write(menuFile().toPath(), text.getBytes(StandardCharsets.UTF_8));
        }
    }

    private void storeUniversal(BlockStorageBackend backend, String items) throws Exception {
        String text = "preset: MENU_PRESERVATION_UNIVERSAL\n" + items;

        if (backend instanceof JdbcBackend) {
            ((JdbcBackend) backend).importUniversalInventoriesOrThrow(Collections.singletonMap("MENU_PRESERVATION_UNIVERSAL", text));
        } else {
            Files.write(universalFile().toPath(), text.getBytes(StandardCharsets.UTF_8));
        }
    }

    private String stored(String name) throws IOException, SQLException {
        return name.equals("jdbc") ? select("SELECT inv FROM block_inventory") : new String(Files.readAllBytes(menuFile().toPath()), StandardCharsets.UTF_8);
    }

    private String storedUniversal(String name) throws IOException, SQLException {
        return name.equals("jdbc") ? select("SELECT inv FROM universal_inventory") : new String(Files.readAllBytes(universalFile().toPath()), StandardCharsets.UTF_8);
    }

    private String select(String query) throws SQLException {
        try (Connection connection = DriverManager.getConnection(jdbcUrl); ResultSet row = connection.createStatement().executeQuery(query)) {
            return row.next() ? row.getString(1) : "";
        }
    }

    private File menuFile() {
        return new File(BlockStorage.PATH_INVENTORIES + BlockStorage.serializeLocation(machine) + ".sfi");
    }

    private static File universalFile() {
        return new File(BlockStorage.PATH_UNIVERSAL_INVENTORIES + "MENU_PRESERVATION_UNIVERSAL.sfi");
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
