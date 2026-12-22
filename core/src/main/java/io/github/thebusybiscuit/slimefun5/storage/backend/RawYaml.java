package io.github.thebusybiscuit.slimefun5.storage.backend;

import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.LinkedHashMap;
import java.util.Map;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;

import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.error.YAMLException;

/**
 * Reads YAML without turning anything into items. Bukkit silently leaves out an item it cannot build, for instance one
 * from a newer Minecraft, and only this tells that the text has it.
 */
public final class RawYaml {

    private RawYaml() {}

    /**
     * The text as nested maps, which are empty when it holds none.
     *
     * @throws YAMLException
     *             When the text is no YAML
     */
    @Nonnull
    public static Map<String, Object> parse(@Nonnull String text) {
        return asMap(newParser().load(text));
    }

    /**
     * @implNote Newer parsers refuse a text of more than three million characters unless told otherwise, as Bukkit does.
     *           The class to tell them with is missing on older servers.
     */
    @Nonnull
    private static Yaml newParser() {
        try {
            Class<?> optionsClass = Class.forName("org.yaml.snakeyaml.LoaderOptions");
            Object options = optionsClass.getConstructor().newInstance();
            optionsClass.getMethod("setCodePointLimit", int.class).invoke(options, Integer.MAX_VALUE);
            return Yaml.class.getConstructor(optionsClass).newInstance(options);
        } catch (ReflectiveOperationException withoutLimit) {
            return new Yaml();
        }
    }

    /** The value as a map with text keys, or an empty one when it is none. */
    @Nonnull
    public static Map<String, Object> asMap(@Nullable Object value) {
        Map<String, Object> result = new LinkedHashMap<>();

        if (value instanceof Map) {
            ((Map<?, ?>) value).forEach((key, entry) -> result.put(String.valueOf(key), entry));
        }

        return result;
    }

    /**
     * @implNote Bukkit wrote its files in the platform's charset below 1.9, and in UTF-8 since. From Java 18 the default
     *           charset is UTF-8 everywhere and only the property still names the platform's.
     */
    @Nonnull
    public static String read(@Nonnull File file) throws IOException {
        byte[] bytes = Files.readAllBytes(file.toPath());

        try {
            return StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString();
        } catch (CharacterCodingException notUtf8) {
            return new String(bytes, System.getProperty("native.encoding", Charset.defaultCharset().name()));
        }
    }
}
