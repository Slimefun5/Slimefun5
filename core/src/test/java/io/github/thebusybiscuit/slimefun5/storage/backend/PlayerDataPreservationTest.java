package io.github.thebusybiscuit.slimefun5.storage.backend;

import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Arrays;
import java.util.Collections;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.logging.Level;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.World;
import org.bukkit.configuration.serialization.ConfigurationSerialization;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;
import org.mockito.Mockito;

import io.github.thebusybiscuit.slimefun5.api.gps.Waypoint;
import io.github.thebusybiscuit.slimefun5.api.player.PlayerProfile;
import io.github.thebusybiscuit.slimefun5.api.researches.Research;
import io.github.thebusybiscuit.slimefun5.core.services.AutoSavingService;
import io.github.thebusybiscuit.slimefun5.implementation.Slimefun;
import io.github.thebusybiscuit.slimefun5.libraries.keys.NamespacedKey;
import io.github.thebusybiscuit.slimefun5.storage.Storage;
import io.github.thebusybiscuit.slimefun5.storage.backend.jdbc.JdbcStorage;
import io.github.thebusybiscuit.slimefun5.storage.backend.jdbc.PickyDatabase;
import io.github.thebusybiscuit.slimefun5.storage.backend.legacy.LegacyStorage;
import io.github.thebusybiscuit.slimefun5.storage.data.PlayerData;
import io.github.thebusybiscuit.slimefun5.storage.data.StoredKeys;
import io.github.thebusybiscuit.slimefun5.utils.FileUtils;

/** A save never deletes what it did not load: the researches, waypoints and backpacks it cannot understand right now. */
class PlayerDataPreservationTest {

    private static final String BROKEN_ITEM = "{'==': org.bukkit.inventory.ItemStack, v: 1, type: FROM_A_NEWER_MINECRAFT, amount: 3}";

    private final UUID uuid = UUID.randomUUID();
    private String jdbcUrl;
    private ServerMock server;
    private World world;
    private Research own;
    private Research foreign;

    @BeforeEach
    void setUp() {
        jdbcUrl = "jdbc:h2:mem:preserve_" + uuid.toString().replace('-', '_') + ";DB_CLOSE_DELAY=-1";
        server = MockBukkit.mock();
        MockBukkit.load(Slimefun.class);
        ConfigurationSerialization.registerClass(ItemStack.class);
        ConfigurationSerialization.registerClass(ItemMeta.class);
        new File("data-storage/Slimefun/Players").mkdirs();
        new File("data-storage/Slimefun/waypoints").mkdirs();
        world = server.addSimpleWorld("home");
        own = new Research(new NamespacedKey(Slimefun.instance(), "own"), 70001, "Own", 1);
        foreign = new Research(new NamespacedKey(Slimefun.instance(), "foreign"), 70002, "Foreign", 1);
        Slimefun.getRegistry().getResearches().add(own);
        Slimefun.getRegistry().getResearches().add(foreign);
    }

    @AfterEach
    void tearDown() throws IOException {
        MockBukkit.unmock();
        FileUtils.deleteDirectory(new File("data-storage"));
    }

    @ParameterizedTest
    @ValueSource(strings = { "jdbc", "legacy" })
    void aResearchOfAnAddonThatIsOffSurvivesASave(String backend) {
        Storage storage = storage(backend);
        unlock(storage, foreign);
        Slimefun.getRegistry().getResearches().remove(foreign);

        PlayerData data = storage.loadPlayerData(uuid);
        data.addResearch(own);
        storage.savePlayerData(uuid, data);

        Slimefun.getRegistry().getResearches().add(foreign);
        Assertions.assertEquals(2, storage.loadPlayerData(uuid).getResearches().size());
    }

    @ParameterizedTest
    @ValueSource(strings = { "jdbc", "legacy" })
    void aResearchRegisteredAfterThePlayerLoadedSurvivesASave(String backend) {
        Storage storage = storage(backend);
        unlock(storage, foreign);
        Slimefun.getRegistry().getResearches().remove(foreign);
        PlayerData data = storage.loadPlayerData(uuid);
        Slimefun.getRegistry().getResearches().add(foreign);

        storage.savePlayerData(uuid, data);
        Assertions.assertTrue(storage.loadPlayerData(uuid).getResearches().contains(foreign));

        data.addResearch(foreign);
        storage.savePlayerData(uuid, data);
        Assertions.assertTrue(storage.loadPlayerData(uuid).getResearches().contains(foreign));
    }

    @ParameterizedTest
    @ValueSource(strings = { "jdbc", "legacy" })
    void whatThePlayerLosesIsDeleted(String backend) {
        Storage storage = storage(backend);
        PlayerData data = storage.loadPlayerData(uuid);
        Waypoint waypoint = new Waypoint(uuid, "HOME", new Location(world, 1, 2, 3), "Home");
        data.addResearch(own);
        data.addWaypoint(waypoint);
        storage.savePlayerData(uuid, data);

        data.removeResearch(own);
        data.removeWaypoint(waypoint);
        storage.savePlayerData(uuid, data);

        Assertions.assertTrue(storage.loadPlayerData(uuid).getResearches().isEmpty());
        Assertions.assertTrue(storage.loadPlayerData(uuid).getWaypoints().isEmpty());
    }

    @ParameterizedTest
    @ValueSource(strings = { "jdbc", "legacy" })
    void aWaypointInAnUnloadedWorldSurvivesEvenANewOneOfItsName(String backend) {
        Storage storage = storage(backend);
        World planet = server.addSimpleWorld("planet");
        PlayerData data = storage.loadPlayerData(uuid);
        data.addWaypoint(new Waypoint(uuid, "BASE", new Location(planet, 1, 2, 3), "Base"));
        storage.savePlayerData(uuid, data);
        server.removeWorld((org.mockbukkit.mockbukkit.world.WorldMock) planet);

        PlayerData without = storage.loadPlayerData(uuid);
        Assertions.assertTrue(without.getWaypoints().isEmpty());
        without.addWaypoint(new Waypoint(uuid, "BASE", new Location(world, 7, 8, 9), "Base"));
        storage.savePlayerData(uuid, without);
        storage.savePlayerData(uuid, without);

        server.addWorld((org.mockbukkit.mockbukkit.world.WorldMock) planet);
        PlayerData again = storage.loadPlayerData(uuid);
        Assertions.assertEquals(2, again.getWaypoints().size());
        Assertions.assertTrue(again.getWaypoints().stream().anyMatch(waypoint -> waypoint.getLocation().getBlockX() == 1));
        Assertions.assertTrue(again.getWaypoints().stream().anyMatch(waypoint -> waypoint.getId().equals("BASE") && waypoint.getLocation().getBlockX() == 7));
    }

    @ParameterizedTest
    @ValueSource(strings = { "jdbc", "legacy" })
    void aWaypointInAWorldThatCameBackSurvivesANewOneOfItsNameThere(String backend) {
        Storage storage = storage(backend);
        World planet = server.addSimpleWorld("planet");
        PlayerData data = storage.loadPlayerData(uuid);
        data.addWaypoint(new Waypoint(uuid, "BASE", new Location(planet, 1, 2, 3), "Base"));
        storage.savePlayerData(uuid, data);
        server.removeWorld((org.mockbukkit.mockbukkit.world.WorldMock) planet);
        PlayerData without = storage.loadPlayerData(uuid);
        server.addWorld((org.mockbukkit.mockbukkit.world.WorldMock) planet);

        without.addWaypoint(new Waypoint(uuid, "BASE", new Location(planet, 7, 2, 3), "Base"));
        storage.savePlayerData(uuid, without);

        Assertions.assertEquals(2, storage.loadPlayerData(uuid).getWaypoints().size());
    }

    @ParameterizedTest
    @ValueSource(strings = { "jdbc", "legacy" })
    void anUnreadableItemStaysInItsBackpack(String backend) throws IOException, SQLException {
        storeBackpack(backend, 9, "'2': " + BROKEN_ITEM);
        Storage storage = storage(backend);

        PlayerData data = storage.loadPlayerData(uuid);
        data.getBackpack(0).getInventory().setItem(2, new ItemStack(Material.DIAMOND, 4));
        storage.savePlayerData(uuid, data);
        storage.savePlayerData(uuid, storage.loadPlayerData(uuid));

        Assertions.assertEquals(new ItemStack(Material.DIAMOND, 4), storage.loadPlayerData(uuid).getBackpack(0).getInventory().getItem(2));
        Assertions.assertTrue(stored(backend).contains("FROM_A_NEWER_MINECRAFT"), stored(backend));

        makeReadable(backend);
        PlayerData readable = storage.loadPlayerData(uuid);
        Assertions.assertTrue(readable.getBackpack(0).getInventory().contains(Material.EMERALD, 3));
        storage.savePlayerData(uuid, readable);
        Assertions.assertEquals(3, countEmeralds(storage.loadPlayerData(uuid)));
    }

    @ParameterizedTest
    @ValueSource(strings = { "jdbc", "legacy" })
    void aBackpackThatDoesNotLoadKeepsItsPlaceAndItsNumber(String backend) throws Exception {
        storeBackpack(backend, 7, "'2': " + BROKEN_ITEM);
        Storage storage = storage(backend);
        PlayerData data = storage.loadPlayerData(uuid);
        Assertions.assertTrue(data.getBackpacks().isEmpty());

        Assertions.assertEquals(1, profileOf(data).createBackpack(9).getId());
        storage.savePlayerData(uuid, data);

        Assertions.assertTrue(stored(backend).contains("FROM_A_NEWER_MINECRAFT"), stored(backend));
        Assertions.assertTrue(storage.loadPlayerData(uuid).getBackpacks().containsKey(1));
    }

    @ParameterizedTest
    @ValueSource(strings = { "jdbc", "legacy" })
    void aVeryLargeBackpackStillLoads(String backend) throws IOException, SQLException {
        storeBackpack(backend, 9, "'2': " + BROKEN_ITEM.replace("FROM_A_NEWER_MINECRAFT", "EMERALD") + "\n#" + new String(new char[4_000_000]).replace('\0', 'x'));

        Assertions.assertEquals(3, countEmeralds(storage(backend).loadPlayerData(uuid)));
    }

    @Test
    void contentsThatAreNoYamlAreKeptInTheDatabase() throws Exception {
        storeBackpack("jdbc", 9, "'2': {{{");
        Storage storage = storage("jdbc");

        storage.savePlayerData(uuid, storage.loadPlayerData(uuid));

        Assertions.assertTrue(stored("jdbc").contains("{{{"));
    }

    @Test
    void aPlayerFileThatIsNoYamlIsSetAside() throws IOException {
        Files.write(playerFile().toPath(), "researches: {{{".getBytes(StandardCharsets.UTF_8));
        Storage storage = storage("legacy");

        storage.savePlayerData(uuid, storage.loadPlayerData(uuid));

        File[] kept = playerFile().getParentFile().listFiles((dir, name) -> name.startsWith(uuid + ".yml.unreadable"));
        Assertions.assertEquals(1, kept.length);
        Assertions.assertTrue(new String(Files.readAllBytes(kept[0].toPath()), StandardCharsets.UTF_8).contains("{{{"));
    }

    @Test
    void aProfileWhoseSaveFailsStaysDirty() throws Exception {
        PlayerProfile profile = profileOf(storage("jdbc").loadPlayerData(uuid));
        JdbcStorage closed = new JdbcStorage("test", jdbcUrl);
        closed.close();
        swapStorage(closed);

        profile.markDirty();
        profile.save();

        Assertions.assertTrue(profile.isDirty());
    }

    @ParameterizedTest
    @ValueSource(strings = { "jdbc", "legacy" })
    void twoSavesAtOnceStoreAWaypointOnce(String backend) throws Exception {
        Storage storage = storage(backend);
        ExecutorService threads = Executors.newFixedThreadPool(2);

        try {
            for (int round = 0; round < 40; round++) {
                UUID player = UUID.randomUUID();
                PlayerData data = storage.loadPlayerData(player);
                data.addWaypoint(new Waypoint(player, "HOME", new Location(world, 1, 2, 3), "Home"));
                CyclicBarrier start = new CyclicBarrier(2);
                Callable<Void> save = () -> {
                    start.await();
                    storage.savePlayerData(player, data);
                    return null;
                };

                for (Future<Void> result : threads.invokeAll(Arrays.asList(save, save))) {
                    result.get();
                }

                Assertions.assertEquals(1, storage.loadPlayerData(player).getWaypoints().size());
            }
        } finally {
            threads.shutdown();
        }
    }

    @ParameterizedTest
    @ValueSource(strings = { "jdbc", "legacy" })
    void aSaveWhoseSuccessWasNotLearnedOfIsRepeatedWithoutADouble(String backend) {
        Storage storage = storage(backend);
        PlayerData data = storage.loadPlayerData(uuid);
        StoredKeys before = data.getStoredKeys();
        data.addWaypoint(new Waypoint(uuid, "HOME", new Location(world, 1, 2, 3), "Home"));
        storage.savePlayerData(uuid, data);

        data.setStoredKeys(before);
        storage.savePlayerData(uuid, data);

        Assertions.assertEquals(1, storage.loadPlayerData(uuid).getWaypoints().size());
    }

    @Test
    void aSaveThatFailsHalfWayChangesNothing() {
        AtomicBoolean isFull = new AtomicBoolean();
        PickyDatabase database = new PickyDatabase(jdbcUrl, value -> isFull.get());
        Storage storage = database.playerStorage();
        unlock(storage, own);
        PlayerData data = storage.loadPlayerData(uuid);
        data.removeResearch(own);
        data.addResearch(foreign);
        data.addWaypoint(new Waypoint(uuid, "HOME", new Location(world, 1, 2, 3), "Home"));
        database.beforeNextWrite(() -> database.beforeNextWrite(() -> isFull.set(true)));

        Assertions.assertThrows(IllegalStateException.class, () -> storage.savePlayerData(uuid, data));

        isFull.set(false);
        Assertions.assertEquals(Collections.singleton(own), storage.loadPlayerData(uuid).getResearches());
    }

    @Test
    void aFlatFileThatCannotBeReplacedStaysWhole() throws IOException {
        Storage storage = storage("legacy");
        unlock(storage, own);
        byte[] before = Files.readAllBytes(playerFile().toPath());
        new File(playerFile().getPath() + ".tmp").mkdirs();
        PlayerData data = storage.loadPlayerData(uuid);
        data.addResearch(foreign);

        Assertions.assertThrows(UncheckedIOException.class, () -> storage.savePlayerData(uuid, data));

        Assertions.assertArrayEquals(before, Files.readAllBytes(playerFile().toPath()));
    }

    @Test
    void aFlatFileInTheCharsetOfAnOldServerIsRead() throws IOException {
        String before = System.getProperty("native.encoding");
        System.setProperty("native.encoding", "windows-1252");

        try {
            Files.write(new File("data-storage/Slimefun/waypoints/" + uuid + ".yml").toPath(), "HOME: {name: H\u00f6hle, world: home, x: 1.0, y: 2.0, z: 3.0, yaw: 0.0, pitch: 0.0}\n".getBytes("windows-1252"));

            Assertions.assertEquals("H\u00f6hle", storage("legacy").loadPlayerData(uuid).getWaypoints().iterator().next().getName());
        } finally {
            System.setProperty("native.encoding", before);
        }
    }

    @Test
    void aChangeIsStillSavedWhenTheSaveThatIsRunningFails() throws Exception {
        PlayerProfile profile = profileOf(storage("jdbc").loadPlayerData(uuid));
        CountDownLatch running = new CountDownLatch(1);
        CountDownLatch mayFail = new CountDownLatch(1);
        AtomicInteger saves = new AtomicInteger();
        Storage storage = Mockito.mock(Storage.class);
        Mockito.doAnswer(call -> {
            if (saves.incrementAndGet() == 1) {
                running.countDown();
                mayFail.await();
                throw new IllegalStateException("The first save fails");
            }

            return null;
        }).when(storage).savePlayerData(Mockito.any(), Mockito.any());
        swapStorage(storage);
        profile.markDirty();
        Thread autosave = new Thread(profile::save);
        autosave.start();
        running.await();

        Thread shutdown = new Thread(profile::saveChanges);
        shutdown.start();
        shutdown.join(200);
        mayFail.countDown();
        autosave.join();
        shutdown.join();

        Assertions.assertEquals(2, saves.get());
        Assertions.assertFalse(profile.isDirty());
    }

    @Test
    void theAutosaveKeepsAProfileItCouldNotSave() throws Exception {
        PlayerProfile profile = profileOf(storage("jdbc").loadPlayerData(uuid));
        Slimefun.getRegistry().getPlayerProfiles().put(uuid, profile);
        profile.markForDeletion();
        profile.markDirty();
        Storage storage = Mockito.mock(Storage.class);
        Mockito.doThrow(new IllegalStateException("No connection")).doNothing().when(storage).savePlayerData(Mockito.any(), Mockito.any());
        swapStorage(storage);

        autosave();
        Assertions.assertSame(profile, Slimefun.getRegistry().getPlayerProfiles().get(uuid));

        autosave();
        Assertions.assertFalse(Slimefun.getRegistry().getPlayerProfiles().containsKey(uuid));
    }

    @ParameterizedTest
    @ValueSource(booleans = { true, false })
    void aProfileThatFailedToLoadCanBeRequestedAgain(boolean withCallback) throws Exception {
        OfflinePlayer player = Bukkit.getOfflinePlayer(uuid);
        PlayerData data = storage("jdbc").loadPlayerData(uuid);
        Storage storage = Mockito.mock(Storage.class);
        Mockito.when(storage.loadPlayerData(uuid)).thenThrow(new IllegalStateException("No connection")).thenReturn(data);
        swapStorage(storage);

        for (int attempt = 1; attempt <= 2; attempt++) {
            Assertions.assertFalse(withCallback ? PlayerProfile.get(player, profile -> {}) : PlayerProfile.request(player));
            Mockito.verify(storage, Mockito.timeout(5000).times(attempt)).loadPlayerData(uuid);
            awaitEndOfLoading();
            Assertions.assertEquals(attempt == 2, PlayerProfile.find(player).isPresent());
        }
    }

    @Test
    void whatTheDatabaseRefusesIsLeftOutOfASaveAlone() throws Exception {
        JdbcStorage latin = new PickyDatabase(jdbcUrl, value -> value.contains("\u5bb6")).playerStorage();
        AtomicInteger errors = new AtomicInteger();
        Slimefun.logger().setFilter(entry -> entry.getLevel() != Level.SEVERE || errors.incrementAndGet() > 0);
        PlayerData data = latin.loadPlayerData(uuid);
        Waypoint refused = new Waypoint(uuid, "\u5bb6", new Location(world, 1, 2, 3), "\u5bb6");
        data.addResearch(own);
        data.addWaypoint(refused);
        data.addWaypoint(new Waypoint(uuid, "BASE", new Location(world, 1, 2, 3), "Base"));

        latin.savePlayerData(uuid, data);
        latin.savePlayerData(uuid, data);

        PlayerData stored = latin.loadPlayerData(uuid);
        Assertions.assertEquals(Collections.singleton(own), stored.getResearches());
        Assertions.assertEquals(1, stored.getWaypoints().size());
        Assertions.assertTrue(data.getWaypoints().contains(refused));
        Assertions.assertEquals(1, errors.get());

        swapStorage(latin);
        PlayerProfile profile = profileOf(data);
        Slimefun.getRegistry().getPlayerProfiles().put(uuid, profile);
        profile.markForDeletion();
        autosave();
        Assertions.assertSame(profile, Slimefun.getRegistry().getPlayerProfiles().get(uuid), "it is nowhere else");

        data.removeWaypoint(refused);
        profile.markDirty();
        autosave();
        Assertions.assertFalse(Slimefun.getRegistry().getPlayerProfiles().containsKey(uuid));
    }

    private void awaitEndOfLoading() throws Exception {
        Field field = PlayerProfile.class.getDeclaredField("loading");
        field.setAccessible(true);

        for (int i = 0; i < 500 && ((Map<?, ?>) field.get(null)).containsKey(uuid); i++) {
            Thread.sleep(10);
        }
    }

    private static void autosave() throws ReflectiveOperationException {
        Method method = AutoSavingService.class.getDeclaredMethod("saveAllPlayers");
        method.setAccessible(true);
        method.invoke(new AutoSavingService());
    }

    private void unlock(Storage storage, Research research) {
        PlayerData data = storage.loadPlayerData(uuid);
        data.addResearch(research);
        storage.savePlayerData(uuid, data);
    }

    private Storage storage(String backend) {
        return backend.equals("jdbc") ? new JdbcStorage("test", jdbcUrl) : new LegacyStorage();
    }

    private File playerFile() {
        return new File("data-storage/Slimefun/Players/" + uuid + ".yml");
    }

    private void storeBackpack(String backend, int size, String slots) throws IOException, SQLException {
        if (backend.equals("legacy")) {
            Files.write(playerFile().toPath(), ("backpacks:\n  '0':\n    size: " + size + "\n    contents:\n      " + slots + "\n").getBytes(StandardCharsets.UTF_8));
            return;
        }

        storage(backend);

        try (Connection connection = DriverManager.getConnection(jdbcUrl); PreparedStatement insert = connection.prepareStatement("INSERT INTO player_backpack VALUES(?, 0, ?, ?)")) {
            insert.setString(1, uuid.toString());
            insert.setInt(2, size);
            insert.setString(3, slots + "\n");
            insert.executeUpdate();
        }
    }

    private String stored(String backend) throws IOException, SQLException {
        if (backend.equals("legacy")) {
            return new String(Files.readAllBytes(playerFile().toPath()), StandardCharsets.UTF_8);
        }

        try (Connection connection = DriverManager.getConnection(jdbcUrl); ResultSet row = connection.createStatement().executeQuery("SELECT contents FROM player_backpack WHERE backpack_id = 0")) {
            return row.next() ? row.getString(1) : "";
        }
    }

    private void makeReadable(String backend) throws IOException, SQLException {
        String readable = stored(backend).replace("FROM_A_NEWER_MINECRAFT", "EMERALD");

        if (backend.equals("legacy")) {
            Files.write(playerFile().toPath(), readable.getBytes(StandardCharsets.UTF_8));
            return;
        }

        try (Connection connection = DriverManager.getConnection(jdbcUrl); PreparedStatement update = connection.prepareStatement("UPDATE player_backpack SET contents = ?")) {
            update.setString(1, readable);
            update.executeUpdate();
        }
    }

    private static int countEmeralds(PlayerData data) {
        return data.getBackpack(0).getInventory().all(Material.EMERALD).values().stream().mapToInt(ItemStack::getAmount).sum();
    }

    private PlayerProfile profileOf(PlayerData data) throws ReflectiveOperationException {
        Constructor<PlayerProfile> constructor = PlayerProfile.class.getDeclaredConstructor(org.bukkit.OfflinePlayer.class, PlayerData.class);
        constructor.setAccessible(true);
        return constructor.newInstance(Bukkit.getOfflinePlayer(uuid), data);
    }

    private static void swapStorage(Storage storage) throws ReflectiveOperationException {
        Field field = Slimefun.class.getDeclaredField("playerStorage");
        field.setAccessible(true);
        field.set(Slimefun.instance(), storage);
    }
}
