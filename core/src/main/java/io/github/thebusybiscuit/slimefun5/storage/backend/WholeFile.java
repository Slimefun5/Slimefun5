package io.github.thebusybiscuit.slimefun5.storage.backend;

import java.io.File;
import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;

import javax.annotation.ParametersAreNonnullByDefault;

import org.bukkit.configuration.file.FileConfiguration;

/** Replaces a file as a whole or not at all, so that a write that breaks off leaves the old one. */
public final class WholeFile {

    private WholeFile() {}

    @ParametersAreNonnullByDefault
    public static void replace(File file, FileConfiguration content) throws IOException {
        File temporary = new File(file.getParentFile(), file.getName() + ".tmp");
        content.save(temporary);

        try {
            Files.move(temporary.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (AtomicMoveNotSupportedException x) {
            Files.move(temporary.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING);
        }
    }
}
