package io.github.thebusybiscuit.slimefun5.storage.backend;

import java.io.File;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import java.util.TreeSet;
import java.util.logging.Level;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import javax.annotation.ParametersAreNonnullByDefault;

import org.bukkit.Location;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.inventory.ItemStack;
import org.yaml.snakeyaml.error.YAMLException;

import com.google.common.primitives.Ints;

import io.github.bakedlibs.dough.config.Config;
import io.github.thebusybiscuit.slimefun5.implementation.Slimefun;

import me.mrCookieSlime.Slimefun.api.BlockStorage;
import me.mrCookieSlime.Slimefun.api.inventory.BlockMenu;
import me.mrCookieSlime.Slimefun.api.inventory.BlockMenuPreset;
import me.mrCookieSlime.Slimefun.api.inventory.DirtyChestMenu;
import me.mrCookieSlime.Slimefun.api.inventory.UniversalBlockMenu;

/**
 * A menu in the form a {@code .sfi} file and a database row share. An item this server cannot read is not in the menu but
 * is written back as it was, beside the slots, and returns to the menu once a server can read it.
 */
public final class StoredMenu {

    private static final String UNREADABLE = "unreadable";
    private static final int MAX_SIZE = 54;
    private static final Pattern STORED_ITEMS = Pattern.compile("^'?(\\d+|" + UNREADABLE + ")'?:", Pattern.MULTILINE);

    /** Never written to: only what a {@link Config} holds is used here. */
    private static final File NO_FILE = new File("");

    private final YamlConfiguration parsed;
    private final Map<String, Object> raw;
    private final Map<Integer, Object> unreadable = new HashMap<>();
    private final Config items = new Config(NO_FILE, new YamlConfiguration());

    private StoredMenu(@Nullable YamlConfiguration parsed, @Nonnull Map<String, Object> raw) {
        this.parsed = parsed;
        this.raw = raw;
    }

    /**
     * @throws InvalidConfigurationException
     *             When the text is no YAML
     */
    @Nonnull
    public static StoredMenu parse(@Nonnull String text) throws InvalidConfigurationException {
        YamlConfiguration parsed = parseWhole(text);

        try {
            return new StoredMenu(parsed, parsed != null && isComplete(text, parsed) ? parsed.getValues(false) : RawYaml.parse(text));
        } catch (YAMLException x) {
            throw new InvalidConfigurationException(x);
        }
    }

    /** @implNote One item of a class this server lacks makes Bukkit refuse the whole text, with either exception. */
    @Nullable
    private static YamlConfiguration parseWhole(String text) {
        try {
            YamlConfiguration yaml = new YamlConfiguration();
            yaml.loadFromString(text);
            return yaml;
        } catch (InvalidConfigurationException | YAMLException x) {
            return null;
        }
    }

    /** Spares parsing the text of nearly every menu a second time. */
    private static boolean isComplete(String text, YamlConfiguration parsed) {
        Matcher stored = STORED_ITEMS.matcher(text);

        while (stored.find()) {
            if (parsed.getItemStack(stored.group(1)) == null) {
                return false;
            }
        }

        return true;
    }

    @Nullable
    public String getPreset() {
        Object preset = raw.get("preset");
        return preset == null ? null : preset.toString();
    }

    @Nonnull
    @ParametersAreNonnullByDefault
    public BlockMenu toBlockMenu(BlockMenuPreset preset, Location location) {
        readItems(preset);
        BlockMenu menu = new BlockMenu(preset, location, items);
        keepUnreadable(menu, preset.getID() + " at " + BlockStorage.serializeLocation(location));
        return menu;
    }

    @Nonnull
    public UniversalBlockMenu toUniversalMenu(@Nonnull BlockMenuPreset preset) {
        readItems(preset);
        UniversalBlockMenu menu = new UniversalBlockMenu(preset, items);
        keepUnreadable(menu, preset.getID());
        return menu;
    }

    private void keepUnreadable(DirtyChestMenu menu, String description) {
        if (!unreadable.isEmpty()) {
            menu.getUnreadableItems().putAll(unreadable);
            Slimefun.logger().log(Level.WARNING, "The menu of {0} holds {1} item(s) this server cannot read. They are kept and return once it can.", new Object[] { description, unreadable.size() });
        }
    }

    private void readItems(BlockMenuPreset preset) {
        for (int slot = 0; slot < MAX_SIZE; slot++) {
            String path = String.valueOf(slot);
            Object value = raw.get(path);
            ItemStack item = value == null ? null : readItem(path, value);

            if (item != null) {
                items.setValue(path, item);
            } else if (value != null) {
                unreadable.put(slot, value);
            }
        }

        RawYaml.asMap(raw.get(UNREADABLE)).forEach((slot, value) -> returnOrKeep(preset, slot, value));
    }

    private void returnOrKeep(BlockMenuPreset preset, String key, Object value) {
        Integer slot = Ints.tryParse(key);
        ItemStack item = readItem(UNREADABLE + '.' + key, value);
        Integer free = item == null ? null : freeSlot(preset, slot);

        if (free != null) {
            items.setValue(String.valueOf(free), item);
        } else {
            int kept = slot == null ? 0 : slot;

            while (unreadable.containsKey(kept)) {
                kept++;
            }

            unreadable.put(kept, value);
        }
    }

    /** The slot the item was in, or else the first one that is free. */
    @Nullable
    private Integer freeSlot(BlockMenuPreset preset, @Nullable Integer wanted) {
        TreeSet<Integer> free = new TreeSet<>(preset.getInventorySlots());
        free.removeIf(slot -> items.contains(String.valueOf(slot)) || unreadable.containsKey(slot));

        if (wanted != null && free.contains(wanted)) {
            return wanted;
        }

        return free.isEmpty() ? null : free.first();
    }

    @Nullable
    private ItemStack readItem(String path, Object value) {
        if (parsed != null) {
            return parsed.getItemStack(path);
        }

        YamlConfiguration single = new YamlConfiguration();
        single.set("item", value);
        YamlConfiguration parsedAlone = parseWhole(single.saveToString());
        return parsedAlone == null ? null : parsedAlone.getItemStack("item");
    }

    @Nonnull
    public static String toYaml(@Nonnull DirtyChestMenu menu) {
        YamlConfiguration yaml = new YamlConfiguration();
        write(menu, yaml);
        return yaml.saveToString();
    }

    /**
     * Changes only what the menu holds, so a slot its machine does not have any more stays in the file.
     *
     * @return Whether it is saved
     */
    @ParametersAreNonnullByDefault
    public static boolean save(DirtyChestMenu menu, File file) {
        try {
            YamlConfiguration stored = file.exists() ? parseWhole(RawYaml.read(file)) : null;
            YamlConfiguration yaml = stored == null ? new YamlConfiguration() : stored;
            write(menu, yaml);
            WholeFile.replace(file, yaml);
            WriteOutage.FILES.worked(file.getPath());
            return true;
        } catch (IOException x) {
            WriteOutage.FILES.failed(file.getPath(), x);
            return false;
        }
    }

    private static void write(DirtyChestMenu menu, YamlConfiguration yaml) {
        yaml.set("preset", menu.getPreset().getID());

        for (int slot : menu.getPreset().getInventorySlots()) {
            yaml.set(String.valueOf(slot), menu.getItemInSlot(slot));
        }

        yaml.set(UNREADABLE, null);
        menu.getUnreadableItems().forEach((slot, value) -> yaml.set(UNREADABLE + '.' + slot, value));
    }
}
