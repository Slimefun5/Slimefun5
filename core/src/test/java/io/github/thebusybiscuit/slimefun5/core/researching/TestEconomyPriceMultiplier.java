package io.github.thebusybiscuit.slimefun5.core.researching;

import java.io.File;
import java.io.StringReader;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockbukkit.mockbukkit.MockBukkit;

import io.github.bakedlibs.dough.config.Config;
import io.github.thebusybiscuit.slimefun5.core.SlimefunRegistry;
import io.github.thebusybiscuit.slimefun5.implementation.Slimefun;

class TestEconomyPriceMultiplier {

    private static Slimefun plugin;

    @BeforeAll
    static void load() {
        MockBukkit.mock();
        plugin = MockBukkit.load(Slimefun.class);
    }

    @AfterAll
    static void unload() {
        MockBukkit.unmock();
    }

    private double read(String value) {
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(new StringReader("researches:\n  economy-price-multiplier: " + value + '\n'));
        SlimefunRegistry registry = new SlimefunRegistry();
        registry.load(plugin, new Config(new File("unused.yml"), yaml));
        return registry.getEconomyPriceMultiplier();
    }

    @ParameterizedTest
    @DisplayName("Test a number is used as it is")
    @CsvSource({ "250.5,250.5", "0,0", "3,3" })
    void testNumbers(String value, double expected) {
        Assertions.assertEquals(expected, read(value));
    }

    @ParameterizedTest
    @DisplayName("Test the default replaces what is no usable number")
    @ValueSource(strings = { "1,000", "1.000,0", "free", "'5'", "-1", ".nan", ".inf", "1.0e+305" })
    void testUnusableValues(String value) {
        Assertions.assertEquals(1000, read(value));
    }
}
