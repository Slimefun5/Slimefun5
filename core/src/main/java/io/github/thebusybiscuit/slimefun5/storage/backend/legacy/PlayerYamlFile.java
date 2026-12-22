package io.github.thebusybiscuit.slimefun5.storage.backend.legacy;

import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.Collections;
import java.util.Map;
import java.util.Set;
import java.util.logging.Level;

import javax.annotation.Nonnull;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.yaml.snakeyaml.error.YAMLException;

import io.github.bakedlibs.dough.config.Config;
import io.github.thebusybiscuit.slimefun5.implementation.Slimefun;
import io.github.thebusybiscuit.slimefun5.storage.backend.RawYaml;

/** One flat file of a player, which a save replaces as a whole or not at all. */
final class PlayerYamlFile {

    private final File file;
    private final Config config;
    private final Map<String, Object> raw;

    PlayerYamlFile(@Nonnull String path) {
        file = new File(path);
        YamlConfiguration yaml = new YamlConfiguration();
        Map<String, Object> content = Collections.emptyMap();

        if (file.exists()) {
            try {
                String text = RawYaml.read(file);
                yaml.loadFromString(text);
                content = RawYaml.parse(text);
            } catch (IOException x) {
                throw new UncheckedIOException("Could not read " + file, x);
            } catch (InvalidConfigurationException | YAMLException x) {
                setAside(x);
            }
        }

        config = new Config(file, yaml);
        raw = content;
    }

    private void setAside(Exception reason) {
        File kept = new File(file.getParentFile(), file.getName() + ".unreadable-" + System.currentTimeMillis());

        try {
            Files.move(file.toPath(), kept.toPath());
            Slimefun.logger().log(Level.SEVERE, reason, () -> "The player data in " + file + " cannot be read. The file is kept as " + kept.getName() + " and the player starts without it.");
        } catch (IOException x) {
            throw new UncheckedIOException("Could not keep the unreadable " + file, x);
        }
    }

    @Nonnull
    Config config() {
        return config;
    }

    @Nonnull
    Map<String, Object> raw(@Nonnull String key) {
        return RawYaml.asMap(raw.get(key));
    }

    @Nonnull
    ConfigurationSection section(@Nonnull String path) {
        ConfigurationSection section = config.getConfiguration().getConfigurationSection(path);
        return section == null ? config.getConfiguration().createSection(path) : section;
    }

    @Nonnull
    Set<String> keys() {
        return config.getConfiguration().getKeys(false);
    }

    void save() {
        File temporary = new File(file.getParentFile(), file.getName() + ".tmp");

        try {
            config.getConfiguration().save(temporary);

            try {
                Files.move(temporary.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException x) {
                Files.move(temporary.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException x) {
            throw new UncheckedIOException("Could not save " + file, x);
        }
    }
}
