package io.github.thebusybiscuit.slimefun5.core.researching;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;

import org.bukkit.Material;
import org.bukkit.event.EventHandler;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;
import org.mockbukkit.mockbukkit.entity.PlayerMock;
import org.mockito.Mockito;

import io.github.bakedlibs.dough.items.CustomItemStack;
import io.github.thebusybiscuit.slimefun5.api.MinecraftVersion;
import io.github.thebusybiscuit.slimefun5.api.events.ResearchUnlockEvent;
import io.github.thebusybiscuit.slimefun5.api.items.SlimefunItem;
import io.github.thebusybiscuit.slimefun5.api.player.PlayerProfile;
import io.github.thebusybiscuit.slimefun5.api.researches.Research;
import io.github.thebusybiscuit.slimefun5.core.guide.SlimefunGuideImplementation;
import io.github.thebusybiscuit.slimefun5.core.guide.SlimefunGuideMode;
import io.github.thebusybiscuit.slimefun5.core.services.AutoSavingService;
import io.github.thebusybiscuit.slimefun5.core.services.LocalizationService;
import io.github.thebusybiscuit.slimefun5.implementation.Slimefun;
import io.github.thebusybiscuit.slimefun5.libraries.keys.NamespacedKey;
import io.github.thebusybiscuit.slimefun5.storage.Storage;
import io.github.thebusybiscuit.slimefun5.storage.data.PlayerData;
import io.github.thebusybiscuit.slimefun5.test.TestUtilities;
import io.github.thebusybiscuit.slimefun5.test.mocks.MockEconomy;
import io.github.thebusybiscuit.slimefun5.utils.compatibility.SimulatedVersion;

class TestResearchPayment {

    private static final int COST = 5;
    private static final double PRICE = 5000;
    private static final double BALANCE = 6000;
    private static final int LEVEL = 7;
    private static final int ANIMATION_TICKS = 101;

    private ServerMock server;
    private Slimefun plugin;
    private MockEconomy economy;
    private PlayerMock player;
    private PlayerProfile profile;
    private SlimefunItem item;
    private Research research;
    private SlimefunGuideImplementation guide;

    @BeforeEach
    void load() throws Exception {
        server = MockBukkit.mock();
        plugin = MockBukkit.load(Slimefun.class);
        Slimefun.getRegistry().setResearchingEnabled(true);

        economy = new MockEconomy(BALANCE);
        player = server.addPlayer();
        player.setLevel(LEVEL);
        profile = TestUtilities.awaitProfile(player);

        item = TestUtilities.mockSlimefunItem(plugin, "PAID_ITEM", CustomItemStack.create(Material.TORCH, "&bPaid Item"));
        item.register(plugin);
        research = new Research(new NamespacedKey(plugin, "paid_research"), 9001, "Paid Research", COST);
        research.addItems(item);
        research.register();
    }

    @AfterEach
    void unload() throws Exception {
        if (plugin.isEnabled()) {
            // Any other version would save the profiles to the disk.
            SimulatedVersion.set(MinecraftVersion.UNIT_TEST);
        }

        MockBukkit.unmock();
    }

    private void start(boolean isEconomyEnabled, boolean isAnimated) throws Exception {
        MockBukkit.createMockPlugin("Vault");
        economy.register(plugin);
        startWithoutEconomy(isEconomyEnabled, isAnimated);
    }

    private void startWithoutEconomy(boolean isEconomyEnabled, boolean isAnimated) throws Exception {
        Slimefun.getCfg().setValue("researches.enable-vault-economy", isEconomyEnabled);
        Slimefun.getCfg().setValue("researches.economy-price-multiplier", 1000.0);
        Slimefun.getCfg().setValue("researches.disable-learning-animation", !isAnimated);
        Slimefun.getCfg().setValue("researches.enable-fireworks", false);
        Slimefun.getRegistry().load(plugin, Slimefun.getCfg());
        installGuide();

        Slimefun.getIntegrations().start();
        server.getScheduler().performOneTick();

        // Scheduled tasks run at once in a unit test, and nothing would ever be pending.
        SimulatedVersion.set(MinecraftVersion.MINECRAFT_1_21);
    }

    @SuppressWarnings("unchecked")
    private void installGuide() throws ReflectiveOperationException {
        guide = Mockito.mock(SlimefunGuideImplementation.class);
        Mockito.when(guide.getItem()).thenReturn(new ItemStack(Material.ENCHANTED_BOOK));
        Mockito.doCallRealMethod().when(guide).unlockItem(Mockito.any(), Mockito.any(), Mockito.any());

        Field guides = Slimefun.getRegistry().getClass().getDeclaredField("guides");
        guides.setAccessible(true);
        ((Map<SlimefunGuideMode, SlimefunGuideImplementation>) guides.get(Slimefun.getRegistry())).put(SlimefunGuideMode.SURVIVAL_MODE, guide);
    }

    private void saveAllPlayers() throws ReflectiveOperationException {
        Method save = AutoSavingService.class.getDeclaredMethod("saveAllPlayers");
        save.setAccessible(true);
        save.invoke(new AutoSavingService());
    }

    private LocalizationService mockLocalization() throws ReflectiveOperationException {
        LocalizationService localization = Mockito.mock(LocalizationService.class);
        setField("local", localization);
        return localization;
    }

    private void setField(String name, Object value) throws ReflectiveOperationException {
        Field field = Slimefun.class.getDeclaredField(name);
        field.setAccessible(true);
        field.set(plugin, value);
    }

    private Research registerSecondResearch() {
        Research second = new Research(new NamespacedKey(plugin, "second_research"), 9002, "Second Research", 1);
        second.register();
        return second;
    }

    private void click() {
        research.unlockFromGuide(guide, player, profile, item, item.getItemGroup(), 1);
    }

    private void finish() {
        server.getScheduler().performTicks(ANIMATION_TICKS);
    }

    private void assertUntouched() {
        Assertions.assertFalse(profile.hasUnlocked(research), "the research was given");
        Assertions.assertEquals(BALANCE, economy.getBalance(), "money was taken");
        Assertions.assertEquals(LEVEL, player.getLevel(), "levels were taken");
        Assertions.assertFalse(isPending(), "the unlock is still pending");
    }

    private void assertPaidOnce(boolean isEconomyEnabled) {
        Assertions.assertTrue(profile.hasUnlocked(research), "the research was not given");
        Assertions.assertEquals(isEconomyEnabled ? BALANCE - PRICE : BALANCE, economy.getBalance());
        Assertions.assertEquals(isEconomyEnabled ? LEVEL : LEVEL - COST, player.getLevel());
        Assertions.assertFalse(isPending(), "the unlock is still pending");
    }

    private boolean isPending() {
        return Slimefun.getRegistry().getCurrentlyResearchingPlayers().contains(player.getUniqueId()) || !Slimefun.getRegistry().getPendingResearches().isEmpty();
    }

    private void assertUnlocksAfterwards(boolean isEconomyEnabled) {
        click();
        finish();
        assertPaidOnce(isEconomyEnabled);
    }

    @ParameterizedTest
    @DisplayName("Test an unlock costs its price once")
    @CsvSource({ "true,true", "true,false", "false,true", "false,false" })
    void testPayment(boolean isEconomyEnabled, boolean isAnimated) throws Exception {
        start(isEconomyEnabled, isAnimated);

        click();
        finish();

        assertPaidOnce(isEconomyEnabled);
    }

    @ParameterizedTest
    @DisplayName("Test a cancelled ResearchUnlockEvent costs nothing")
    @CsvSource({ "true,true", "true,false", "false,true", "false,false" })
    void testCancelledEvent(boolean isEconomyEnabled, boolean isAnimated) throws Exception {
        start(isEconomyEnabled, isAnimated);
        Listener listener = new Listener() {

            @EventHandler
            public void onUnlock(ResearchUnlockEvent e) {
                e.setCancelled(true);
            }
        };
        server.getPluginManager().registerEvents(listener, plugin);

        click();
        finish();
        assertUntouched();

        HandlerList.unregisterAll(listener);
        assertUnlocksAfterwards(isEconomyEnabled);
    }

    @ParameterizedTest
    @DisplayName("Test a second click while an unlock is pending costs nothing")
    @CsvSource({ "true,true", "true,false", "false,true", "false,false" })
    void testSecondClick(boolean isEconomyEnabled, boolean isAnimated) throws Exception {
        start(isEconomyEnabled, isAnimated);
        research.setCost(COST - 2);
        double price = 3000;

        click();
        click();
        finish();

        Assertions.assertTrue(profile.hasUnlocked(research));
        Assertions.assertEquals(isEconomyEnabled ? BALANCE - price : BALANCE, economy.getBalance());
        Assertions.assertEquals(isEconomyEnabled ? LEVEL : LEVEL - (COST - 2), player.getLevel());
        Assertions.assertFalse(isPending());
    }

    @ParameterizedTest
    @DisplayName("Test a refused payment gives no research")
    @ValueSource(booleans = { true, false })
    void testRefusedPayment(boolean isAnimated) throws Exception {
        start(true, isAnimated);
        economy.refuse("The bank is closed");

        click();
        finish();
        assertUntouched();

        economy.recover();
        assertUnlocksAfterwards(true);
    }

    static Stream<Arguments> getFailures() {
        Throwable exception = new IllegalStateException("The database is gone");
        Throwable error = new NoClassDefFoundError("The economy was built for another version");
        return Stream.of(Arguments.of(exception, true), Arguments.of(exception, false), Arguments.of(error, true), Arguments.of(error, false));
    }

    @ParameterizedTest
    @DisplayName("Test an economy that throws gives no research")
    @MethodSource("getFailures")
    void testThrowingEconomy(Throwable failure, boolean isAnimated) throws Exception {
        start(true, isAnimated);
        economy.fail(failure);

        Assertions.assertDoesNotThrow(this::click);
        finish();
        assertUntouched();

        economy.recover();
        assertUnlocksAfterwards(true);
    }

    @ParameterizedTest
    @DisplayName("Test an economy that throws only while it takes the money")
    @ValueSource(booleans = { true, false })
    void testThrowingWithdrawal(boolean isAnimated) throws Exception {
        start(true, isAnimated);
        Mockito.doThrow(new IllegalStateException("The database is gone")).when(economy.getProvider()).withdrawPlayer(Mockito.eq(player), Mockito.anyDouble());

        Assertions.assertDoesNotThrow(this::click);
        finish();

        assertUntouched();
    }

    @ParameterizedTest
    @DisplayName("Test whoever cannot pay is told so")
    @CsvSource({ "true,messages.not-enough-money", "false,messages.not-enough-xp" })
    void testNotEnough(boolean isEconomyEnabled, String message) throws Exception {
        start(isEconomyEnabled, false);
        research.setCost(LEVEL + 1);
        LocalizationService localization = mockLocalization();

        click();
        finish();

        assertUntouched();
        Mockito.verify(localization).sendMessage(player, message, true);
    }

    @ParameterizedTest
    @DisplayName("Test a Player who left before paying")
    @ValueSource(booleans = { true, false })
    void testLeavingBeforePayment(boolean isEconomyEnabled) throws Exception {
        start(isEconomyEnabled, false);

        click();
        player.disconnect();
        finish();

        assertUntouched();
    }

    @ParameterizedTest
    @DisplayName("Test a Player who left during the animation keeps what was paid for")
    @ValueSource(booleans = { true, false })
    void testLeavingDuringAnimation(boolean isEconomyEnabled) throws Exception {
        start(isEconomyEnabled, true);

        click();
        player.disconnect();
        profile.markForDeletion();
        saveAllPlayers();
        finish();

        Assertions.assertTrue(PlayerProfile.find(player).isPresent(), "the profile was dropped while its research was pending");
        assertPaidOnce(isEconomyEnabled);
    }

    @ParameterizedTest
    @DisplayName("Test a second research is refused while the first is pending")
    @CsvSource({ "true,true", "true,false", "false,true", "false,false" })
    void testSecondResearch(boolean isEconomyEnabled, boolean isAnimated) throws Exception {
        start(isEconomyEnabled, isAnimated);
        Research second = registerSecondResearch();

        click();
        second.purchase(player, true, null);
        finish();

        assertPaidOnce(isEconomyEnabled);
        Assertions.assertFalse(profile.hasUnlocked(second));
    }

    @ParameterizedTest
    @DisplayName("Test free unlocks do not wait for each other")
    @ValueSource(booleans = { true, false })
    void testFreeUnlocks(boolean isAnimated) throws Exception {
        start(true, isAnimated);
        Research second = registerSecondResearch();

        second.unlock(player, true);
        research.unlock(player, true);
        Assertions.assertFalse(isPending(), "a free instant unlock blocks others");
        finish();

        Assertions.assertTrue(profile.hasUnlocked(research));
        Assertions.assertTrue(profile.hasUnlocked(second));
        Assertions.assertEquals(BALANCE, economy.getBalance());
        Assertions.assertEquals(LEVEL, player.getLevel());
    }

    @ParameterizedTest
    @DisplayName("Test a research given before the payment is not paid for")
    @ValueSource(booleans = { true, false })
    void testGivenBeforePayment(boolean isEconomyEnabled) throws Exception {
        start(isEconomyEnabled, false);

        click();
        profile.setResearched(research, true);
        finish();

        Assertions.assertEquals(BALANCE, economy.getBalance());
        Assertions.assertEquals(LEVEL, player.getLevel());
        Assertions.assertFalse(isPending());
    }

    @ParameterizedTest
    @DisplayName("Test whoever spent it all before the payment gets no research")
    @ValueSource(booleans = { true, false })
    void testSpentBeforePayment(boolean isEconomyEnabled) throws Exception {
        start(isEconomyEnabled, false);

        click();
        economy.setBalance(PRICE - 1);
        player.setLevel(COST - 1);
        finish();

        Assertions.assertFalse(profile.hasUnlocked(research));
        Assertions.assertEquals(PRICE - 1, economy.getBalance());
        Assertions.assertEquals(COST - 1, player.getLevel());
        Assertions.assertFalse(isPending());
    }

    @ParameterizedTest
    @DisplayName("Test the callback may start the next unlock")
    @ValueSource(booleans = { true, false })
    void testPurchaseInCallback(boolean isAnimated) throws Exception {
        start(true, isAnimated);
        Research second = registerSecondResearch();

        research.purchase(player, !isAnimated, p -> second.purchase(p, true, null));
        finish();

        Assertions.assertTrue(profile.hasUnlocked(second));
        Assertions.assertEquals(BALANCE - PRICE - 1000, economy.getBalance());
        Assertions.assertFalse(isPending());
    }

    @ParameterizedTest
    @DisplayName("Test a callback that throws leaves nothing pending")
    @ValueSource(booleans = { true, false })
    void testThrowingCallback(boolean isAnimated) throws Exception {
        start(true, isAnimated);
        research.purchase(player, !isAnimated, p -> {
            throw new IllegalStateException("A broken callback");
        });

        Assertions.assertThrows(IllegalStateException.class, this::finish);

        assertPaidOnce(true);
    }

    @ParameterizedTest
    @DisplayName("Test an event that throws leaves nothing pending")
    @ValueSource(booleans = { true, false })
    void testThrowingEvent(boolean isAnimated) throws Exception {
        start(true, isAnimated);
        server.getPluginManager().registerEvents(new Listener() {

            @EventHandler
            public void onUnlock(ResearchUnlockEvent e) {
                throw new IllegalStateException("A broken listener");
            }
        }, plugin);

        Assertions.assertThrows(IllegalStateException.class, this::click);

        assertUntouched();
    }

    @Test
    @DisplayName("Test an unlock started off the main thread is paid on it")
    void testAsyncPurchase() throws Exception {
        start(true, true);
        Thread thread = new Thread(() -> research.purchase(player, false, null));

        thread.start();
        thread.join();
        Assertions.assertEquals(BALANCE, economy.getBalance(), "money was taken off the main thread");
        finish();
        finish();

        assertPaidOnce(true);
    }

    @ParameterizedTest
    @DisplayName("Test a stop during the animation gives what was paid for")
    @ValueSource(booleans = { true, false })
    void testStopDuringAnimation(boolean isEconomyEnabled) throws Exception {
        start(isEconomyEnabled, true);
        Set<Research> saved = new HashSet<>();
        Storage storage = Mockito.mock(Storage.class);
        Mockito.doAnswer(call -> saved.addAll(call.<PlayerData> getArgument(1).getResearches())).when(storage).savePlayerData(Mockito.eq(player.getUniqueId()), Mockito.any());
        setField("playerStorage", storage);

        click();
        server.getPluginManager().disablePlugin(plugin);

        Assertions.assertTrue(saved.contains(research), "the research was not saved");
        Assertions.assertEquals(isEconomyEnabled ? BALANCE - PRICE : BALANCE, economy.getBalance());
        Assertions.assertEquals(isEconomyEnabled ? LEVEL : LEVEL - COST, player.getLevel());
    }

    @Test
    @DisplayName("Test the profile is kept when the animation ends while it is saved")
    void testAnimationEndsDuringSave() throws Exception {
        start(true, true);
        boolean[] isEnding = { false };
        Field field = Slimefun.getRegistry().getClass().getDeclaredField("researchingPlayers");
        field.setAccessible(true);
        field.set(Slimefun.getRegistry(), new HashSet<UUID>() {

            @Override
            public boolean contains(Object o) {
                if (isEnding[0]) {
                    isEnding[0] = false;
                    finish();
                }

                return super.contains(o);
            }
        });

        click();
        player.disconnect();
        profile.markForDeletion();
        isEnding[0] = true;
        saveAllPlayers();

        Assertions.assertTrue(profile.hasUnlocked(research));
        Assertions.assertTrue(PlayerProfile.find(player).isPresent(), "the profile was dropped unsaved");
    }

    @Test
    @DisplayName("Test the economy which replaced another is charged")
    void testReplacedEconomy() throws Exception {
        start(true, false);
        Slimefun.getIntegrations().getVaultIntegration();
        MockEconomy replacement = new MockEconomy(BALANCE);
        economy.unregister(plugin);
        replacement.register(plugin);

        click();
        finish();

        Assertions.assertTrue(profile.hasUnlocked(research));
        Assertions.assertEquals(BALANCE, economy.getBalance());
        Assertions.assertEquals(BALANCE - PRICE, replacement.getBalance());
    }

    @ParameterizedTest
    @DisplayName("Test levels are only counted as spent when they are the price")
    @ValueSource(booleans = { true, false })
    void testStats(boolean isEconomyEnabled) throws Exception {
        start(isEconomyEnabled, false);
        LocalizationService localization = mockLocalization();

        profile.sendStats(player);

        Mockito.verify(localization, Mockito.times(isEconomyEnabled ? 0 : 1)).sendMessage(Mockito.eq(player), Mockito.eq("commands.stats.xp-spent"), Mockito.eq(false), Mockito.any());
    }

    @Test
    @DisplayName("Test an economy which registers late is used")
    void testLateEconomy() throws Exception {
        MockBukkit.createMockPlugin("Vault");
        startWithoutEconomy(true, false);
        economy.register(plugin);

        click();
        finish();

        assertPaidOnce(true);
    }

    @Test
    @DisplayName("Test levels are taken once the economy is gone")
    void testRemovedEconomy() throws Exception {
        start(true, false);
        economy.unregister(plugin);

        click();
        finish();

        assertPaidOnce(false);
    }

    @Test
    @DisplayName("Test levels are taken without Vault")
    void testWithoutVault() throws Exception {
        startWithoutEconomy(true, false);

        click();
        finish();

        assertPaidOnce(false);
    }

    @Test
    @DisplayName("Test a free research asks no economy")
    void testFreeResearch() throws Exception {
        start(true, false);
        research.setCost(0);

        click();
        finish();

        Assertions.assertTrue(profile.hasUnlocked(research));
        Mockito.verifyNoInteractions(economy.getProvider());
    }
}
