package io.github.thebusybiscuit.slimefun5.implementation.setup;

import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class DefaultConfigTest {

    @Test
    void theDefaultConfigHasNoLegacyOreGrinderOption() throws Exception {
        try (Reader reader = new InputStreamReader(DefaultConfigTest.class.getResourceAsStream("/config.yml"), StandardCharsets.UTF_8)) {
            YamlConfiguration config = YamlConfiguration.loadConfiguration(reader);

            Assertions.assertTrue(config.contains("options.legacy-ore-washer"), "the default config was not read");
            Assertions.assertFalse(config.contains("options.legacy-ore-grinder"));
        }
    }
}
