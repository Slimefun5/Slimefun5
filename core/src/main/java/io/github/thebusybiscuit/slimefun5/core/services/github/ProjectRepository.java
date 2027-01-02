package io.github.thebusybiscuit.slimefun5.core.services.github;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;

import javax.annotation.Nonnull;

import com.google.gson.JsonParser;

/**
 * Knows where the source of this very build is hosted, as the bundled addon manifest states it.
 */
public final class ProjectRepository {

    private static final String MANIFEST = "/addons.json";

    private ProjectRepository() {}

    /**
     * Returns the owner and name of the core repository.
     *
     * @return The repository as {@code owner/name}
     */
    @SuppressWarnings("deprecation")
    public static @Nonnull String read() {
        try (InputStream manifest = ProjectRepository.class.getResourceAsStream(MANIFEST)) {
            if (manifest == null) {
                throw new IllegalStateException("This build of Slimefun is broken: it has no " + MANIFEST);
            }

            return new JsonParser().parse(new InputStreamReader(manifest, StandardCharsets.UTF_8))
                .getAsJsonObject().getAsJsonObject("core").get("repo").getAsString();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
