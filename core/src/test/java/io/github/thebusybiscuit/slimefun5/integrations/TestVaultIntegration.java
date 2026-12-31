package io.github.thebusybiscuit.slimefun5.integrations;

import java.util.ArrayList;
import java.util.List;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;
import org.mockbukkit.mockbukkit.entity.PlayerMock;
import org.mockito.Mockito;

import io.github.thebusybiscuit.slimefun5.implementation.Slimefun;
import io.github.thebusybiscuit.slimefun5.test.mocks.MockEconomy;

class TestVaultIntegration {

    private static final int STARTUP_TICKS = 20 * 60;

    private final List<LogRecord> warnings = new ArrayList<>();
    private ServerMock server;
    private Slimefun plugin;
    private MockEconomy economy;

    @BeforeEach
    void load() {
        server = MockBukkit.mock();
        plugin = MockBukkit.load(Slimefun.class);
        economy = new MockEconomy(6000);
        Slimefun.logger().addHandler(new WarningCapture());
    }

    @AfterEach
    void unload() {
        MockBukkit.unmock();
    }

    private void start(boolean isEconomyEnabled) {
        Slimefun.getCfg().setValue("researches.enable-vault-economy", isEconomyEnabled);
        Slimefun.getRegistry().load(plugin, Slimefun.getCfg());
        Slimefun.getIntegrations().start();
        server.getScheduler().performOneTick();
    }

    private VaultIntegration startWithEconomy() {
        MockBukkit.createMockPlugin("Vault");
        economy.register(plugin);
        start(true);
        return Slimefun.getIntegrations().getVaultIntegration();
    }

    private long countWarnings(String text) {
        return warnings.stream().filter(warning -> warning.getMessage().contains(text)).count();
    }

    @ParameterizedTest
    @DisplayName("Test nothing is said while the option is off")
    @ValueSource(booleans = { true, false })
    void testNoWarningWhenDisabled(boolean isVaultInstalled) {
        if (isVaultInstalled) {
            MockBukkit.createMockPlugin("Vault");
        }

        start(false);
        server.getScheduler().performTicks(STARTUP_TICKS);

        Assertions.assertEquals(0, countWarnings("XP"));
    }

    @ParameterizedTest
    @DisplayName("Test a missing economy is named once")
    @CsvSource({ "true,no economy", "false,Vault is not installed" })
    void testWarningWhenEnabled(boolean isVaultInstalled, String reason) {
        if (isVaultInstalled) {
            MockBukkit.createMockPlugin("Vault");
        }

        start(true);
        server.getScheduler().performTicks(STARTUP_TICKS);

        Assertions.assertEquals(1, countWarnings("XP"));
        Assertions.assertEquals(1, countWarnings(reason));
    }

    @Test
    @DisplayName("Test an economy which registers late causes no warning")
    void testNoWarningForLateEconomy() {
        MockBukkit.createMockPlugin("Vault");
        start(true);
        server.getScheduler().performTicks(100);
        economy.register(plugin);
        server.getScheduler().performTicks(STARTUP_TICKS);

        Assertions.assertEquals(0, countWarnings("XP"));
    }

    @Test
    @DisplayName("Test the economy formats the price")
    void testFormat() {
        Assertions.assertEquals("$5000.0", startWithEconomy().formatResearchPrice(5));
    }

    @Test
    @DisplayName("Test the price is a plain number when the economy cannot format it")
    void testFormatFallback() {
        VaultIntegration integration = startWithEconomy();

        Mockito.when(economy.getProvider().format(Mockito.anyDouble())).thenReturn(null);
        Assertions.assertEquals("5000", integration.formatResearchPrice(5));

        Mockito.doThrow(new IllegalStateException("The database is gone")).when(economy.getProvider()).format(Mockito.anyDouble());
        Assertions.assertEquals("5000", integration.formatResearchPrice(5));
        Assertions.assertEquals("20000000", integration.formatResearchPrice(20000));
    }

    @Test
    @DisplayName("Test an economy that throws is logged once for each call")
    void testFailuresAreLoggedOnce() {
        startWithEconomy();
        PlayerMock player = server.addPlayer();
        economy.fail(new IllegalStateException("The database is gone"));

        for (int i = 0; i < 3; i++) {
            VaultIntegration integration = Slimefun.getIntegrations().getVaultIntegration();
            Assertions.assertFalse(integration.hasBalance(player, 5));
            Assertions.assertFalse(integration.withdraw(player, 5));
            integration.formatResearchPrice(5);
        }

        List<LogRecord> failures = new ArrayList<>(warnings);
        failures.removeIf(warning -> warning.getThrown() == null);
        Assertions.assertEquals(3, failures.size());
        Assertions.assertTrue(failures.stream().allMatch(failure -> failure.getMessage().contains("economy")));
    }

    @Test
    @DisplayName("Test each reason of a refused payment is logged once")
    void testRefusalIsLogged() {
        VaultIntegration integration = startWithEconomy();
        economy.refuse("The bank is closed");

        PlayerMock player = server.addPlayer();

        for (int i = 0; i < 3; i++) {
            Assertions.assertFalse(integration.withdraw(player, 5));
        }

        Assertions.assertEquals(1, countWarnings("The bank is closed"));

        economy.refuse("The account is frozen");
        Assertions.assertFalse(integration.withdraw(player, 5));
        Assertions.assertEquals(1, countWarnings("The account is frozen"));
    }

    private class WarningCapture extends Handler {

        @Override
        public void publish(LogRecord logged) {
            if (logged.getLevel().intValue() >= Level.WARNING.intValue()) {
                warnings.add(logged);
            }
        }

        @Override
        public void flush() {}

        @Override
        public void close() {}
    }
}
