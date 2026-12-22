package io.github.thebusybiscuit.slimefun5.core.services.localization;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.logging.Level;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;

import org.bukkit.ChatColor;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.java.JavaPlugin;

import com.cryptomorin.xseries.XMaterial;

import io.github.thebusybiscuit.slimefun5.api.items.SlimefunItem;
import io.github.thebusybiscuit.slimefun5.api.player.PlayerBackpack;
import io.github.thebusybiscuit.slimefun5.implementation.Slimefun;
import io.github.thebusybiscuit.slimefun5.implementation.items.VanillaItem;

/**
 * Translates Slimefun item names and lore per language. Translations live in
 * {@code languages/<lang>/items.yml} (keyed by item id -> name + lore), shipped by core and by
 * addons. The current hardcoded names remain the built-in English fallback, so a missing translation
 * simply shows English. Used by the Guide and other Slimefun UIs to display items in the viewing
 * player's language; the coverage map powers the per-plugin translation percentage in the UI.
 */
public class ItemTranslationService {

    /** A single item's translated name and lore. Either field may be empty/null (partial entry). */
    public static final class ItemTranslation {

        private final String name;
        private final List<String> lore;
        private final List<String> description;
        private final List<String> type;
        private final List<String> stats;
        private final List<String> usage;

        ItemTranslation(@Nullable String name, @Nonnull List<String> lore, @Nonnull List<String> description,
                        @Nonnull List<String> type, @Nonnull List<String> stats, @Nonnull List<String> usage) {
            this.name = name;
            this.lore = lore;
            this.description = description;
            this.type = type;
            this.stats = stats;
            this.usage = usage;
        }
    }

    /**
     * @implNote renderForPacket() runs on the Netty thread and reads this map + its per-language submaps
     *           concurrently with ensureEnglishBaseline() (called from getCoverage()/dumpUntranslated() on the
     *           main thread post-boot), which structurally mutates both the outer map (computeIfAbsent("en", ...))
     *           and the "en" submap (map.put). The outer map must therefore be a ConcurrentHashMap (it holds no
     *           null values - keys are language ids, values are submaps), and every submap must itself be a
     *           synchronized wrapper (see the two computeIfAbsent creation sites below), so both the read side and
     *           the write side go through thread-safe collections.
     */
    private final Map<String, Map<String, ItemTranslation>> byLanguage = new java.util.concurrent.ConcurrentHashMap<>();

    /**
     * A dynamic item family: an item id that matches {@link #pattern} (compiled from a key that used the
     * capture token {@code %ENTITY%} (or its alias {@code %MOB%}) or {@code %MATERIAL%}, e.g. {@code "%MOB%_SOUL_JAR"}) resolves to
     * {@link #template} with the matching value placeholder ({@code %entity%}, {@code %mob%} or {@code %material%}) replaced
     * by the captured segment's name from {@link VanillaTranslationService} for the family's {@link #kind}
     * (a viewer-language name, humanized only when no table knows it). This lets an addon localize a
     * whole family of runtime-generated items (per entity type, etc.) from a single template entry.
     */
    private static final class Family {

        private final java.util.regex.Pattern pattern;
        private final ItemTranslation template;
        /**
         * Count of literal (non-capture) characters; families are tried most-specific-first so that e.g.
         * FILLED_%MOB%_SOUL_JAR wins over %MOB%_SOUL_JAR for "FILLED_ZOMBIE_SOUL_JAR".
         */
        private final int specificity;
        private final VanillaTranslationService.Kind kind;
        private final String valuePlaceholder;

        Family(java.util.regex.Pattern pattern, ItemTranslation template, int specificity,
               VanillaTranslationService.Kind kind, String valuePlaceholder) {
            this.pattern = pattern;
            this.template = template;
            this.specificity = specificity;
            this.kind = kind;
            this.valuePlaceholder = valuePlaceholder;
        }
    }

    /**
     * The id-capture tokens a family key may use, and the value placeholders they substitute.
     *
     * @implNote The kind is declared rather than guessed because 49 names are BOTH a {@link org.bukkit.Material}
     *           and an {@link org.bukkit.entity.EntityType} - CHICKEN and RABBIT among them, and both are in SoulJars'
     *           configured mob list - so resolving by trial order would render "Soul Jar (Raw Chicken)".
     *           {@code %MOB%} is kept as an alias for {@code %ENTITY%} so existing families keep working.
     */
    private static final String[][] FAMILY_TOKENS = {
        { "%ENTITY%", "%entity%" },
        { "%MATERIAL%", "%material%" },
        { "%MOB%", "%mob%" },
    };

    /**
     * @implNote renderForPacket() reads this on the Netty thread (via resolveFamily) concurrently with load()
     *           (addon registerTranslations() can run post-boot on the main thread), so this must be a
     *           ConcurrentHashMap, and each per-language {@code List<Family>} must be published as an immutable,
     *           fully-built copy (see load()) rather than mutated in place.
     */
    private final Map<String, List<Family>> familiesByLanguage = new java.util.concurrent.ConcurrentHashMap<>();

    /**
     * Memoizes family resolution per (language, id); a null value means "checked, no family matches".
     *
     * @implNote renderForPacket() runs on the Netty thread and can call this concurrently with other viewers, so
     *           this must be thread-safe. Wrapped (not a ConcurrentHashMap) because it stores null values to
     *           memoize negative results, which ConcurrentHashMap forbids; synchronizedMap makes every individual
     *           get/put/containsKey atomic, and the resulting check-then-act race (two threads both miss the cache
     *           and both recompute) is benign since resolveFamily() is a pure, deterministic function of its input.
     */
    private final Map<String, ItemTranslation> familyResolveCache = Collections.synchronizedMap(new HashMap<>());

    /**
     * Pre-bake (English) copies of items whose physical template was re-skinned to the server default.
     * Lets the Guide still show English to a player whose language has no translation.
     *
     * @implNote Read by renderForPacket() on the Netty thread, so this must be thread-safe.
     */
    private final Map<String, ItemStack> englishBaseline = new java.util.concurrent.ConcurrentHashMap<>();

    /**
     * Ids that have an explicit {@code name:} entry loaded from some language's items.yml (NOT the authored-name
     * baseline that ensureEnglishBaseline() injects into the "en" map). The boot audit uses this to tell a
     * genuinely localized name from an item that merely keeps its hardcoded English display name.
     *
     * @implNote Written on the main thread during load(); read by the audit on the main thread post-boot.
     */
    private final Set<String> explicitNameIds = java.util.concurrent.ConcurrentHashMap.newKeySet();

    private final ItemTiers tiers = new ItemTiers();

    /** Loads the bundled core translations for every supported language. */
    public void loadBundled() {
        for (Language language : Slimefun.getLocalization().getLanguages()) {
            InputStream stream = Slimefun.class.getResourceAsStream("/languages/" + language.getId() + "/items.yml");

            if (stream != null) {
                load(language.getId(), stream);
            }
        }

        Slimefun plugin = Slimefun.instance();

        if (plugin != null) {
            tiers.loadDeclared(plugin.getName(), Slimefun.class.getResourceAsStream("/" + ItemTiers.FILE_NAME));
            tiers.loadOverrides(new java.io.File(plugin.getDataFolder(), ItemTiers.FILE_NAME));
        }
    }

    /** The name exactly as the language file writes it, codes included, or {@code null} if it has none. */
    @Nullable
    public String getAuthoredName(@Nonnull String language, @Nonnull String itemId) {
        ItemTranslation translation = lookup(language, itemId);
        return translation == null ? null : translation.name;
    }

    @Nonnull
    public ItemTiers getTiers() {
        return tiers;
    }

    @Nonnull
    private String styledName(@Nullable SlimefunItem item, @Nonnull String name) {
        return tiers.isStyled(item) ? ItemNameStyle.render(tiers.tierOf(item.getId()), name) : name;
    }

    /**
     * Lets an addon contribute its own {@code languages/<lang>/items.yml} translations. Call this from
     * the addon's {@code onEnable} after its items are registered. The addon's items are then also
     * canonicalized to their id-name (the packet layer renders the per-viewer translated display).
     */
    public void registerTranslations(@Nonnull JavaPlugin addon) {
        for (Language language : Slimefun.getLocalization().getLanguages()) {
            InputStream stream = addon.getResource("languages/" + language.getId() + "/items.yml");

            if (stream != null) {
                load(language.getId(), stream);
            }
        }

        tiers.loadDeclared(addon.getName(), addon.getResource(ItemTiers.FILE_NAME));
        canonicalizeToId();

        // New translations just became available; drop any renders cached before this addon loaded (an
        // item shown - and cached - as its raw id, or with only-English lore) so they re-render fresh.
        clearRenderCache();
    }

    private void load(@Nonnull String language, @Nonnull InputStream stream) {
        try {
            YamlConfiguration config = YamlConfiguration.loadConfiguration(new InputStreamReader(stream, StandardCharsets.UTF_8));
            // Synchronized (not plain HashMap): renderForPacket() on the Netty thread reads this same
            // submap concurrently with this load() call (addon registerTranslations() can run post-boot).
            Map<String, ItemTranslation> map = byLanguage.computeIfAbsent(language, k -> Collections.synchronizedMap(new HashMap<>()));

            // Derive item ids from the leaf ".name"/".lore" paths. Item ids may contain dots (e.g. a
            // SlimeTinker trait ending in "."), which YAML treats as path separators - getKeys(false)
            // would only see the section before the first dot, so those items never resolve.
            Set<String> ids = new HashSet<>();
            for (String path : config.getKeys(true)) {
                for (String leaf : new String[] { ".name", ".lore", ".description", ".type", ".stats", ".usage" }) {
                    if (path.endsWith(leaf)) {
                        ids.add(path.substring(0, path.length() - leaf.length()));
                    }
                }
            }

            for (String id : ids) {
                String name = config.getString(id + ".name");
                List<String> lore = config.getStringList(id + ".lore");
                List<String> description = config.getStringList(id + ".description");
                List<String> type = config.getStringList(id + ".type");
                List<String> stats = config.getStringList(id + ".stats");
                List<String> usage = config.getStringList(id + ".usage");

                if (name != null || !lore.isEmpty() || !description.isEmpty() || !type.isEmpty() || !stats.isEmpty() || !usage.isEmpty()) {
                    ItemTranslation translation = new ItemTranslation(name, lore, description, type, stats, usage);

                    String[] token = familyTokenIn(id);

                    if (token != null) {
                        String idToken = token[0];
                        String valuePlaceholder = token[1];
                        VanillaTranslationService.Kind kind = "%MATERIAL%".equals(idToken)
                            ? VanillaTranslationService.Kind.MATERIAL
                            : VanillaTranslationService.Kind.ENTITY;

                        // A family template: turn "%MOB%_SOUL_JAR" into a regex "(.+)_SOUL_JAR" and store it
                        // so any concrete id (ZOMBIE_SOUL_JAR) resolves through it (see resolveFamily).
                        // Copy-on-write: build a new list (old contents + the new Family), sort it, then
                        // publish it as a single immutable replacement - the Netty thread (resolveFamily)
                        // only ever sees a fully-built, stable list, never one being mutated in place.
                        String regex = java.util.regex.Pattern.quote(id).replace(idToken, "\\E(.+)\\Q");
                        int specificity = id.replace(idToken, "").length();
                        List<Family> existing = familiesByLanguage.get(language);
                        List<Family> updated = new ArrayList<>(existing != null ? existing : Collections.<Family>emptyList());
                        updated.add(new Family(java.util.regex.Pattern.compile("^" + regex + "$"),
                            translation, specificity, kind, valuePlaceholder));
                        updated.sort((a, b) -> Integer.compare(b.specificity, a.specificity));
                        familiesByLanguage.put(language, Collections.unmodifiableList(updated));
                        familyResolveCache.clear();
                    } else {
                        map.put(id, translation);

                        if (name != null) {
                            explicitNameIds.add(id);
                        }
                    }
                }
            }
        } catch (RuntimeException e) {
            Slimefun.logger().log(Level.WARNING, "Failed to load item translations for {0}: {1}", new Object[] { language, e.getMessage() });
        }
    }

    /**
     * Bakes every registered item's template to id-only: display name = the raw id, no lore. No baked
     * text may ever show on a surface the packet layer does not reach (dropped items, item frames, entity
     * equipment, villager trades, unsupported server versions, or {@code translation.packets=false}) - the
     * packet layer is the only place a translated/composed display is produced, per viewer, at send time.
     */
    public void canonicalizeToId() {
        for (SlimefunItem item : Slimefun.getRegistry().getEnabledSlimefunItems()) {
            if (item instanceof VanillaItem) {
                continue; // deliberately no custom name/lore so the vanilla client localizes it
            }

            try {
                // Snapshotted before the bake call below (which rewrites the name to the id and strips
                // the lore), so renderForPacket's fallback chain, the coverage UI and the lore audit keep a
                // stable per-id reference to whatever text the addon shipped.
                englishBaseline.putIfAbsent(item.getId(), item.getItem().clone());

                item.bakeTranslatedDisplay(item.getId(), Collections.<String>emptyList());
            } catch (Exception | LinkageError ignored) {
                // a single broken item must not abort the pass
            }
        }

        try {
            ensureEnglishBaseline();
        } catch (Exception | LinkageError ignored) {
            // must not abort boot
        }
    }

    /** Package-private seams for headless tests of the item-family resolver. */
    void loadTranslationsForTest(@Nonnull String language, @Nonnull InputStream stream) {
        load(language, stream);
    }

    @Nullable
    String resolveNameForTest(@Nonnull String language, @Nonnull String itemId) {
        ItemTranslation translation = lookup(language, itemId);
        return translation == null ? null : translation.name;
    }

    @Nullable
    private ItemTranslation lookup(@Nullable String language, @Nonnull String itemId) {
        if (language == null) {
            return null;
        }

        Map<String, ItemTranslation> map = byLanguage.get(language);

        if (map != null) {
            ItemTranslation exact = map.get(itemId);

            if (exact != null) {
                return exact;
            }
        }

        return resolveFamily(language, itemId);
    }

    /**
     * Resolves an id against the language's item families (see {@link Family}). On a match, the captured
     * segment is resolved through {@link VanillaTranslationService} for the family's declared kind and the
     * viewer's language ({@code ZOMBIE_PIGMAN -> "Zombie Pigman"} in English) and substituted for every
     * placeholder of that kind in the template. Memoized per (language, id), including negative results.
     */
    @Nullable
    private ItemTranslation resolveFamily(@Nonnull String language, @Nonnull String itemId) {
        List<Family> families = familiesByLanguage.get(language);

        if (families == null || families.isEmpty()) {
            return null;
        }

        String cacheKey = language + '|' + itemId;

        if (familyResolveCache.containsKey(cacheKey)) {
            return familyResolveCache.get(cacheKey);
        }

        ItemTranslation resolved = null;

        for (Family family : families) {
            java.util.regex.Matcher matcher = family.pattern.matcher(itemId);

            if (matcher.matches()) {
                String captured = vanillaName(language, family.kind, matcher.group(1));
                ItemTranslation t = family.template;
                resolved = new ItemTranslation(
                    substitute(t.name, family.valuePlaceholder, captured),
                    substitute(t.lore, family.valuePlaceholder, captured),
                    substitute(t.description, family.valuePlaceholder, captured),
                    substitute(t.type, family.valuePlaceholder, captured),
                    substitute(t.stats, family.valuePlaceholder, captured),
                    substitute(t.usage, family.valuePlaceholder, captured));
                break;
            }
        }

        familyResolveCache.put(cacheKey, resolved);
        return resolved;
    }

    /**
     * The family template one language names an id through, or {@code null} when that language names the id
     * itself or no family covers it. Two ids of one family share a name only where the vanilla names they
     * insert are identical.
     */
    @Nullable
    public String familyOf(@Nonnull String language, @Nonnull String itemId) {
        Map<String, ItemTranslation> exact = byLanguage.get(language);

        if (exact != null && exact.containsKey(itemId)) {
            return null;
        }

        List<Family> families = familiesByLanguage.get(language);

        if (families == null) {
            return null;
        }

        for (Family family : families) {
            if (family.pattern.matcher(itemId).matches()) {
                return family.pattern.pattern();
            }
        }

        return null;
    }

    /** Title-cases an enum-style name: {@code ZOMBIE_PIGMAN -> "Zombie Pigman"}. */
    @Nonnull
    private static String humanize(@Nonnull String raw) {
        String[] words = raw.toLowerCase(java.util.Locale.ROOT).split("_");
        StringBuilder sb = new StringBuilder(raw.length());

        for (String word : words) {
            if (word.isEmpty()) {
                continue;
            }

            if (sb.length() > 0) {
                sb.append(' ');
            }

            sb.append(Character.toUpperCase(word.charAt(0))).append(word.substring(1));
        }

        return sb.toString();
    }

    /**
     * @implNote {@link Slimefun#getVanillaTranslationService()} throws once the plugin instance is gone
     *           (before onEnable, after onDisable, under a unit test). The humanize fallback is the same text
     *           that service itself ends at, so a family still renders correctly without it.
     */
    @Nonnull
    private static String vanillaName(@Nullable String language, @Nonnull VanillaTranslationService.Kind kind, @Nonnull String raw) {
        return Slimefun.instance() == null
            ? humanize(raw)
            : Slimefun.getVanillaTranslationService().name(language, kind, raw);
    }

    /**
     * @implNote Keyed by the stack's {@link XMaterial}, not the item id: the ids are Slimefun's own
     *           ({@code CHAIN_HELMET}), and on 1.8 the enchanted golden apple is {@code GOLDEN_APPLE} with data 1.
     */
    @Nonnull
    private static String vanillaItemName(@Nullable String language, @Nonnull SlimefunItem item) {
        return vanillaName(language, VanillaTranslationService.Kind.MATERIAL, XMaterial.matchXMaterial(item.getItem()).name());
    }

    @Nullable
    private static String[] familyTokenIn(@Nonnull String id) {
        for (String[] token : FAMILY_TOKENS) {
            if (id.contains(token[0])) {
                return token;
            }
        }

        return null;
    }

    @Nullable
    private static String substitute(@Nullable String value, @Nonnull String placeholder, @Nonnull String captured) {
        return value == null ? null : value.replace(placeholder, captured);
    }

    @Nonnull
    private static List<String> substitute(@Nonnull List<String> lines, @Nonnull String placeholder, @Nonnull String captured) {
        List<String> out = new ArrayList<>(lines.size());

        for (String line : lines) {
            out.add(line.replace(placeholder, captured));
        }

        return out;
    }

    private interface BlockSelector { List<String> select(ItemTranslation t); }

    private static final BlockSelector SEL_TYPE = new BlockSelector() { public List<String> select(ItemTranslation t) { return t.type; } };
    private static final BlockSelector SEL_DESCRIPTION = new BlockSelector() { public List<String> select(ItemTranslation t) { return t.description; } };
    private static final BlockSelector SEL_STATS = new BlockSelector() { public List<String> select(ItemTranslation t) { return t.stats; } };
    private static final BlockSelector SEL_USAGE = new BlockSelector() { public List<String> select(ItemTranslation t) { return t.usage; } };
    private static final BlockSelector[] COVERAGE_BLOCKS = { SEL_TYPE, SEL_DESCRIPTION, SEL_STATS, SEL_USAGE };

    /**
     * Resolve a block for a specific primary language: that language's block, else {@code fallbackLanguage}'s,
     * else empty. The holder path passes the server default language as the fallback; the packet path passes
     * english, so its lore falls back through the same chain as its name (see renderForPacket).
     */
    @Nonnull
    private List<String> blockForLanguage(@Nullable String language, @Nullable String fallbackLanguage, @Nonnull SlimefunItem item, @Nonnull BlockSelector selector) {
        ItemTranslation primary = lookup(language, item.getId());
        if (primary != null) {
            List<String> block = selector.select(primary);
            if (!block.isEmpty()) {
                return block;
            }
        }
        if (fallbackLanguage != null && !fallbackLanguage.equals(language)) {
            ItemTranslation def = lookup(fallbackLanguage, item.getId());
            if (def != null) {
                return selector.select(def);
            }
        }
        return Collections.<String>emptyList();
    }

    /** Thin delegate: fallback language is the server default (unchanged behavior for the holder path). */
    @Nonnull
    private List<String> blockForLanguage(@Nullable String language, @Nonnull SlimefunItem item, @Nonnull BlockSelector selector) {
        Language defaultLanguage = Slimefun.getLocalization().getDefaultLanguage();
        return blockForLanguage(language, defaultLanguage != null ? defaultLanguage.getId() : null, item, selector);
    }

    /** [type, description, stats, usage] for a primary language, each falling back to {@code fallbackLanguage}. */
    @Nonnull
    private List<List<String>> resolveBlocks(@Nullable String language, @Nullable String fallbackLanguage, @Nonnull SlimefunItem item) {
        List<List<String>> blocks = new ArrayList<>(4);
        blocks.add(blockForLanguage(language, fallbackLanguage, item, SEL_TYPE));
        blocks.add(blockForLanguage(language, fallbackLanguage, item, SEL_DESCRIPTION));
        blocks.add(blockForLanguage(language, fallbackLanguage, item, SEL_STATS));
        blocks.add(blockForLanguage(language, fallbackLanguage, item, SEL_USAGE));
        return blocks;
    }

    /** Thin delegate: fallback language is the server default (unchanged behavior for the holder path). */
    @Nonnull
    private List<List<String>> resolveBlocks(@Nullable String language, @Nonnull SlimefunItem item) {
        Language defaultLanguage = Slimefun.getLocalization().getDefaultLanguage();
        return resolveBlocks(language, defaultLanguage != null ? defaultLanguage.getId() : null, item);
    }

    /**
     * Returns the item's display name in the player's language (without colour-stripping), falling back
     * to the English baseline and then the item's built-in name. Useful where only the name string is
     * needed (e.g. locked/not-researched guide entries) rather than a full display ItemStack.
     */
    @Nonnull
    public String getName(@Nonnull Player p, @Nonnull SlimefunItem item) {
        String name = getNameForLanguage(languageOf(p), item.getId());
        return name != null ? name : styledName(item, item.getItemName());
    }

    /**
     * The {@link Player}-independent half of {@link #getName(Player, SlimefunItem)}: the translated
     * display name for a bare (language, item id) pair, or {@code null} if the id is not a registered
     * {@link SlimefunItem}. Lets callers that only have an id and a viewer language - e.g.
     * {@link MenuTranslationService} falling a machine's GUI title back to its item name - resolve a
     * name without needing a live {@link Player}/{@link SlimefunItem} instance.
     */
    @Nullable
    public String getNameForLanguage(@Nullable String language, @Nonnull String itemId) {
        String name = unstyledNameForLanguage(language, itemId);
        return name != null ? styledName(SlimefunItem.getById(itemId), name) : null;
    }

    @Nullable
    private String unstyledNameForLanguage(@Nullable String language, @Nonnull String itemId) {
        ItemTranslation translation = lookup(language, itemId);

        if (translation != null && translation.name != null) {
            return ChatColor.translateAlternateColorCodes('&', translation.name);
        }

        ItemStack baseline = englishBaseline.get(itemId);

        if (baseline != null) {
            ItemMeta meta = baseline.getItemMeta();

            if (meta != null && meta.hasDisplayName()) {
                return meta.getDisplayName();
            }
        }

        SlimefunItem item = SlimefunItem.getById(itemId);
        return item != null ? item.getItemName() : null;
    }

    @Nullable
    private String languageOf(@Nonnull Player p) {
        Language language = Slimefun.getLocalization().getLanguage(p);
        return language != null ? language.getId() : null;
    }

    /** A rendered per-viewer display: translated name + composed block lore. */
    public static final class RenderedDisplay {
        public final String name;
        public final List<String> lore;

        RenderedDisplay(String name, List<String> lore) {
            this.name = name;
            // Defensive unmodifiable copy: this instance is cached and handed out to every caller that
            // hits the cache, so a downstream mutation of a plain mutable list would corrupt the shared
            // copy for every other viewer.
            this.lore = Collections.unmodifiableList(new ArrayList<>(lore));
        }
    }

    /**
     * Consulted (in registration order) by renderForPacket when no explicit items.yml entry/family
     * covers an id, before the english/raw-id fallback - the hook for runtime-generated item displays.
     *
     * @implNote CopyOnWriteArrayList: written on the main thread (addon onEnable) and read on the Netty thread.
     */
    private final List<ItemTextResolver> resolvers = new java.util.concurrent.CopyOnWriteArrayList<>();

    /**
     * Registers a dynamic {@link ItemTextResolver} for runtime-generated items. Consulted only for ids
     * with no explicit {@code items.yml} entry or {@code %MOB%} family, ahead of the english/raw-id
     * fallback. Drops the render cache so any id previously shown as a raw-id re-renders through it.
     */
    public void registerResolver(@Nonnull ItemTextResolver resolver) {
        resolvers.add(resolver);
        clearRenderCache();
    }

    private final Map<String, RenderedDisplay> renderCache = new java.util.concurrent.ConcurrentHashMap<>();
    private final Map<String, Set<String>> templateLineCache = new java.util.concurrent.ConcurrentHashMap<>();

    /** Empties the memoized family resolutions (call when a vanilla name table loads). */
    public void clearFamilyCache() {
        familyResolveCache.clear();
    }

    /** Empties the per-(id,language,fallback) render cache (call on reload). */
    public void clearRenderCache() {
        renderCache.clear();
        templateLineCache.clear();
    }

    /**
     * Renders an item's per-viewer display (name + composed lore) for the given language. Pure and
     * thread-safe: reads only the loaded translation data (populated once at boot, read-only afterward)
     * plus the thread-safe render cache, so it is safe to call from the Netty thread. Returns null only
     * when nothing at all is known about the id - neither a registered item nor an items.yml entry - which
     * is the caller's signal to humanize the raw id.
     *
     * <p>The viewer's language is resolved ONCE, up front, into a single effective language: the given
     * {@code languageId} if non-null, otherwise the server's default language id (or null if there is
     * no default language). That single effective language is then used for BOTH the name lookup and
     * the lore blocks, so the two can never resolve against different languages. Only once that lookup
     * comes back empty does the {@code fallback} mode decide the missing label (the raw id, or the
     * English baseline name/lore).
     *
     * <p>A registered {@link ItemTextResolver} is asked first, without a stack, and wins over an authored
     * entry exactly as in {@link #renderForPacketWithItem}, so the wiki page and the guide search show the
     * same live text as the item itself.
     *
     * @param id         the Slimefun item id
     * @param languageId the viewer's language id, or null to use the server's default language
     * @param fallback   what a missing label becomes (ENGLISH or ID)
     */
    public RenderedDisplay renderForPacket(@Nonnull String id, @Nullable String languageId, @Nonnull TranslationConfig.FallbackMode fallback, boolean includeDescription) {
        SlimefunItem item = SlimefunItem.getById(id);

        String cacheKey = id + '|' + languageId + '|' + fallback + '|' + includeDescription;
        RenderedDisplay cached = renderCache.get(cacheKey);
        if (cached != null) {
            return cached;
        }

        if (item == null) {
            RenderedDisplay unregistered = renderUnregistered(id, resolveEffectiveLanguage(languageId));

            if (unregistered != null) {
                renderCache.put(cacheKey, unregistered);
            }

            return unregistered;
        }

        // Resolve once so the name and the lore blocks below can never disagree about which language
        // they rendered (previously: a null languageId made the name skip straight to the ENGLISH/ID
        // fallback while the lore, via resolveBlocks -> blockForLanguage, still fell back to the server
        // default language - an inconsistent pair of displays for the exact same render call).
        String effectiveLanguage = resolveEffectiveLanguage(languageId);
        ItemTranslation translation = lookup(effectiveLanguage, id);

        ItemTextBlocks contributed = tryResolvers(null, id, effectiveLanguage);
        boolean authored = translation != null || lookup("en", id) != null;

        if (contributed != null && (contributed.getName() != null || !authored)) {
            RenderedDisplay resolved = composeResolved(item, id, contributed, effectiveLanguage, includeDescription);
            renderCache.put(cacheKey, resolved);
            return resolved;
        }

        ItemStack english = englishBaseline.get(id);

        // Name: language label -> (missing) fallback english baseline or raw id.
        String name;
        if (translation != null && translation.name != null) {
            name = ChatColor.translateAlternateColorCodes('&', translation.name);
        } else if (item instanceof VanillaItem) {
            name = vanillaItemName(effectiveLanguage, item);
        } else if (fallback == TranslationConfig.FallbackMode.ID) {
            name = id;
        } else {
            ItemTranslation en = lookup("en", id);
            if (en != null && en.name != null) {
                name = ChatColor.translateAlternateColorCodes('&', en.name);
            } else {
                ItemMeta englishNameMeta = english != null ? english.getItemMeta() : item.getItem().getItemMeta();
                String baseline = (englishNameMeta != null && englishNameMeta.hasDisplayName()) ? englishNameMeta.getDisplayName() : id;
                // Under the id-only rule a template's baked name IS the id, so this baseline is the raw id
                // whenever the english baseline was never captured - and a player must never be shown one.
                // Humanize it, the same last resort the packet layer applies to an orphaned template.
                name = id.equals(baseline) ? humanizeId(id) : baseline;
            }
        }

        // Lore: composed blocks in the SAME effective language, falling back to ENGLISH - never the
        // server default - so a missing label can't show an english name with server-default lore.
        List<List<String>> blocks = resolveBlocks(effectiveLanguage, "en", item);
        ItemMeta englishMeta = english != null ? english.getItemMeta() : null;
        List<String> englishLore = (englishMeta != null && englishMeta.getLore() != null) ? englishMeta.getLore() : new ArrayList<String>();
        ItemTranslation englishTranslation = (translation == null) ? lookup("en", id) : null;
        List<String> fallbackBase = (translation != null && !translation.lore.isEmpty()) ? translation.lore
            : (englishTranslation != null && !englishTranslation.lore.isEmpty()) ? englishTranslation.lore
            : englishLore;
        List<String> lore = contributed != null
            ? composeResolved(item, id, contributed, effectiveLanguage, includeDescription).lore
            : LoreComposer.compose(item, blocks.get(0), blocks.get(1), blocks.get(2), blocks.get(3), fallbackBase, includeDescription, effectiveLanguage);

        RenderedDisplay result = new RenderedDisplay(name.equals(id) ? name : styledName(item, name), lore);

        // The raw id is only ever a fallback signal: no real translation (or English baseline name) was
        // resolvable yet - e.g. a packet rendered the item during boot, before an addon's translations
        // loaded. Never memoize that: a cached raw id would stick for that (id, language) until a full
        // restart (clearRenderCache is not called at runtime), which is exactly the "item intermittently
        // shows its raw id" bug. Leaving it uncached lets the next packet re-render it correctly the moment
        // the translation/baseline becomes available.
        if (!name.equals(id)) {
            renderCache.put(cacheKey, result);
        }

        return result;
    }

    /**
     * Renders an id that has no registered {@link SlimefunItem} but does have an items.yml entry - a
     * {@link io.github.thebusybiscuit.slimefun5.api.recipes.RecipeType} icon or other GUI decoration built
     * as a {@link io.github.thebusybiscuit.slimefun5.api.items.SlimefunItemStack}. Only the plain
     * {@code name}/{@code lore} apply; the type/description/stats/usage blocks are composed against a
     * {@link SlimefunItem} and have nothing to describe here.
     *
     * @implNote Without this such an icon fell straight through to
     *           {@code PacketItemRewriter#applyOrphanedTemplateName}, which humanized the raw id - so
     *           SlimeTinker's recipe-type icons rendered as "Dummy Tinkers Smeltery" on 1311 guide pages
     *           even though the addon ships proper translations for them.
     *
     * @return the rendered display, or null if no language knows this id (the caller then humanizes it)
     */
    @Nullable
    private RenderedDisplay renderUnregistered(@Nonnull String id, @Nullable String effectiveLanguage) {
        ItemTranslation translation = lookup(effectiveLanguage, id);

        if (translation == null || translation.name == null) {
            ItemTranslation english = lookup("en", id);
            translation = (english != null && english.name != null) ? english : translation;
        }

        if (translation == null || translation.name == null) {
            return null;
        }

        List<String> lore = new ArrayList<>();

        for (String line : translation.lore) {
            lore.add(ChatColor.translateAlternateColorCodes('&', line));
        }

        return new RenderedDisplay(ChatColor.translateAlternateColorCodes('&', translation.name), lore);
    }

    /**
     * Packet-path render that has the actual {@link ItemStack}. Tries per-instance {@link ItemTextResolver}s
     * first (passing the stack, e.g. for SlimeTinker tools whose name depends on their PDC parts); those
     * results are NOT cached since they vary per stack. Falls back to {@link #renderForPacket} (which
     * handles static entries, id-keyed resolvers and the english/raw fallback, and caches).
     */
    public RenderedDisplay renderForPacketWithItem(@Nonnull ItemStack item, @Nonnull String id, @Nullable String languageId, @Nonnull TranslationConfig.FallbackMode fallback, boolean includeDescription) {
        SlimefunItem slimefunItem = SlimefunItem.getById(id);
        RenderedDisplay display = null;
        ItemTextBlocks contributed = null;

        // Item-aware resolvers get first crack: they inspect the actual stack and MAY override even a
        // static items.yml entry for the specific instances they claim - e.g. an assembled SlimeTinker
        // tool whose id (TOOL_PICKAXE) also backs a static guide-display entry. Resolvers return null for
        // stacks they don't handle, so ordinary items fall straight through to the static/id path below.
        // Every item is translatable through this one path; no addon re-skins outside it.
        if (!resolvers.isEmpty() && slimefunItem != null) {
            String effectiveLanguage = resolveEffectiveLanguage(languageId);
            contributed = tryResolvers(item, id, effectiveLanguage);

            if (contributed != null) {
                display = composeResolved(slimefunItem, id, contributed, effectiveLanguage, includeDescription);
            }
        }

        if (display == null) {
            display = renderForPacket(id, languageId, fallback, includeDescription);
        }

        if (display == null) {
            return null;
        }

        // Fills any %charge%/%max_charge%/%uses%/%max_uses% token left literal in the (id, language)-cached
        // template with this specific stack's live state - see DynamicLoreValues for why this must happen
        // outside the cache above rather than inside it.
        display = DynamicLoreValues.substitute(slimefunItem, item, display);

        // A guide slot cycling a VariantGroup marks its display copies with "n/total"; append that after the
        // name resolves so the counter follows the translation instead of being baked into it.
        display = appendVariantCounter(item, display);

        // A resolver describes the stack itself, so whatever lore the stack carries is what it replaced.
        return contributed != null ? display : appendRuntimeLore(item, id, display);
    }

    /**
     * Shows the lore the server wrote onto this one stack at runtime beneath the composed lore, which
     * would otherwise replace it. See {@link RuntimeLore} for which lines count as runtime.
     */
    @Nonnull
    private RenderedDisplay appendRuntimeLore(@Nonnull ItemStack item, @Nonnull String id, @Nonnull RenderedDisplay display) {
        ItemMeta meta = item.getItemMeta();

        if (meta == null || !meta.hasLore()) {
            return display;
        }

        Set<String> known = new HashSet<>(templateLines(id));
        known.addAll(RuntimeLore.normalizeAll(display.lore));
        List<String> extra = RuntimeLore.extraLines(meta.getLore(), known, PlayerBackpack::isLegacyIdentityLine);

        if (extra.isEmpty()) {
            return display;
        }

        List<String> lore = new ArrayList<>(display.lore);
        if (!lore.isEmpty()) {
            lore.add("");
        }
        lore.addAll(extra);
        return new RenderedDisplay(display.name, lore);
    }

    /**
     * Every line any rendering of {@code id}'s template can produce, normalized: the captured English
     * baseline, the English {@code items.yml} entry and the composed English display.
     *
     * @implNote Not cached while the English render is still missing (an addon whose translations have not
     *           loaded yet), for the same reason {@link #renderForPacket} never caches a raw id.
     */
    @Nonnull
    private Set<String> templateLines(@Nonnull String id) {
        Set<String> cached = templateLineCache.get(id);

        if (cached != null) {
            return cached;
        }

        List<String> lines = new ArrayList<>();
        ItemStack baseline = englishBaseline.get(id);
        ItemMeta baselineMeta = baseline != null ? baseline.getItemMeta() : null;

        if (baselineMeta != null && baselineMeta.getLore() != null) {
            lines.addAll(baselineMeta.getLore());
        }

        ItemTranslation english = lookup("en", id);

        if (english != null) {
            lines.addAll(english.lore);
        }

        RenderedDisplay englishDisplay = renderForPacket(id, "en", TranslationConfig.fallback(), true);

        if (englishDisplay != null) {
            lines.addAll(englishDisplay.lore);
        }

        Set<String> normalized = Collections.unmodifiableSet(RuntimeLore.normalizeAll(lines));

        if (englishDisplay != null) {
            templateLineCache.put(id, normalized);
        }

        return normalized;
    }

    /**
     * Appends a {@code (6/14)} counter to {@code display}'s name when {@code item} is a guide display copy
     * marked by {@link io.github.thebusybiscuit.slimefun5.core.guide.variants.VariantDisplayMarker}.
     */
    @Nonnull
    private RenderedDisplay appendVariantCounter(@Nonnull ItemStack item, @Nonnull RenderedDisplay display) {
        String position = io.github.thebusybiscuit.slimefun5.core.guide.variants.VariantDisplayMarker.read(item.getItemMeta());

        if (position == null || position.isEmpty()) {
            return display;
        }

        return new RenderedDisplay(display.name + ChatColor.DARK_GRAY + " (" + position + ")", display.lore);
    }

    /**
     * Whether a registered {@link ItemTextResolver} composes this item's display, in which case it has no
     * items.yml entry by design and the audit must not report it as untranslated.
     *
     * @implNote Needed once addons register a variant per material: SlimeTinker's part variants are named
     *           per viewer from their persistent data, so 304 of them showed up as "untranslated name" the
     *           moment they became real registered items.
     */
    private boolean isRenderedByResolver(@Nonnull SlimefunItem item) {
        if (resolvers.isEmpty()) {
            return false;
        }

        try {
            return tryResolvers(item.getItem(), item.getId(), "en") != null;
        } catch (Exception | LinkageError ignored) {
            return false;
        }
    }

    /**
     * Composes a resolver's contribution into a finished display, keeping the item's authored
     * {@code items.yml} value for every block the resolver left {@code null}.
     *
     * @implNote Routed through {@link LoreComposer} exactly like a static entry, so a runtime-generated
     *           display cannot diverge from the house layout or colours - a resolver supplies content,
     *           never structure. The fallback base is empty on purpose: a resolver that contributes any
     *           block is describing the item itself, so falling back to its legacy baked lore would
     *           reintroduce the very text the blocks replace.
     */
    @Nonnull
    private RenderedDisplay composeResolved(@Nonnull SlimefunItem item, @Nonnull String id, @Nonnull ItemTextBlocks contributed,
            @Nullable String effectiveLanguage, boolean includeDescription) {
        List<List<String>> authored = resolveBlocks(effectiveLanguage, "en", item);

        List<String> type = contributed.getType() != null ? contributed.getType() : authored.get(0);
        List<String> description = contributed.getDescription() != null ? contributed.getDescription() : authored.get(1);
        List<String> stats = contributed.getStats() != null ? contributed.getStats() : authored.get(2);
        List<String> usage = contributed.getUsage() != null ? contributed.getUsage() : authored.get(3);

        List<String> lore = LoreComposer.compose(item, type, description, stats, usage,
            Collections.<String>emptyList(), includeDescription, effectiveLanguage);

        String contributedName = contributed.getName();

        if (contributedName != null) {
            return new RenderedDisplay(styledName(item, ChatColor.translateAlternateColorCodes('&', contributedName)), lore);
        }

        String authoredName = getNameForLanguage(effectiveLanguage, id);
        return new RenderedDisplay(authoredName != null ? authoredName : styledName(item, item.getItemName()), lore);
    }

    /**
     * Whether an id-keyed resolver names this item differently in {@code language} than in English, which
     * is the audit's only evidence that a runtime-generated item is translated at all.
     */
    private boolean isResolverTranslated(@Nonnull String id, @Nonnull String language) {
        ItemTextBlocks translated = tryResolvers(null, id, language);
        ItemTextBlocks english = tryResolvers(null, id, "en");

        return translated != null && english != null && translated.getName() != null
            && !translated.getName().equals(english.getName());
    }

    /** First non-null resolver contribution for {@code (item, id, language)}, or null if none handles it. */
    @Nullable
    private ItemTextBlocks tryResolvers(@Nullable ItemStack item, @Nonnull String id, @Nullable String languageId) {
        for (ItemTextResolver resolver : resolvers) {
            try {
                ItemTextBlocks blocks = resolver.resolve(item, id, languageId);

                if (blocks != null) {
                    return blocks;
                }
            } catch (Exception | LinkageError ignored) {
                // A broken resolver must not break packet rendering for the item.
            }
        }

        return null;
    }

    /** The given language id, or - when null - the server default language's id (or null if there is none). */
    @Nullable
    private String resolveEffectiveLanguage(@Nullable String languageId) {
        if (languageId != null) {
            return languageId;
        }

        Language defaultLanguage = Slimefun.getLocalization().getDefaultLanguage();
        return defaultLanguage != null ? defaultLanguage.getId() : null;
    }

    /**
     * Whether the item's author marked its enchantment(s) hidden ({@code ItemFlag.HIDE_ENCHANTS}) on the
     * original, pre-bake template - the standard "glow only" trick, where a meaningless enchant is added
     * purely for the enchanted glint. Read from the English baseline (captured before our own bake adds
     * HIDE_ENCHANTS to re-render enchants) so the re-render pass never mistakes its own flag for the
     * author's intent. {@link EnchantDisplay} keeps such enchants hidden (no lore line), leaving only the glint.
     */
    public boolean wasAuthorEnchantHidden(@Nonnull String id) {
        if (io.github.thebusybiscuit.slimefun5.utils.compatibility.VersionedItemFlag.HIDE_ENCHANTS == null) {
            return false;
        }

        ItemStack baseline = englishBaseline.get(id);

        if (baseline == null || !baseline.hasItemMeta()) {
            return false;
        }

        ItemMeta meta = baseline.getItemMeta();
        return meta != null
            && meta.hasItemFlag(io.github.thebusybiscuit.slimefun5.utils.compatibility.VersionedItemFlag.HIDE_ENCHANTS);
    }

    /**
     * Whether the item has been migrated to the block lore system: any shipped language has a non-empty
     * type/description/stats/usage block for it. An item with only plain/hardcoded lore is NOT migrated.
     */
    private boolean hasAnyBlock(@Nonnull String itemId) {
        for (Map<String, ItemTranslation> perLanguage : byLanguage.values()) {
            ItemTranslation t = perLanguage.get(itemId);

            if (t != null && hasBlockContent(t)) {
                return true;
            }
        }

        // Family-covered ids (e.g. ZOMBIE_SOUL_JAR resolved from a %MOB%_SOUL_JAR template) have no direct
        // map entry - their blocks come from the template, so check families too or they read as unmigrated.
        for (String language : familiesByLanguage.keySet()) {
            ItemTranslation t = resolveFamily(language, itemId);

            if (t != null && hasBlockContent(t)) {
                return true;
            }
        }

        // A dynamic resolver supplies the whole display (name + lore), so a resolver-covered id is not
        // an un-migrated hardcoded-lore item either.
        return isResolverCovered(itemId);
    }

    private static boolean hasBlockContent(@Nonnull ItemTranslation t) {
        return !t.type.isEmpty() || !t.description.isEmpty() || !t.stats.isEmpty() || !t.usage.isEmpty();
    }

    /**
     * Whether the item has an explicit translated name: either a direct {@code name:} entry loaded from
     * some language's items.yml, or a family template that resolves a name for this id. The authored
     * English baseline injected by {@link #ensureEnglishBaseline()} does NOT count - an item that merely
     * keeps its hardcoded English display name is still an un-localized gap the audit should surface.
     */
    private boolean hasNameTranslation(@Nonnull String itemId) {
        if (explicitNameIds.contains(itemId)) {
            return true;
        }

        for (String language : familiesByLanguage.keySet()) {
            ItemTranslation t = resolveFamily(language, itemId);

            if (t != null && t.name != null) {
                return true;
            }
        }

        return isResolverCovered(itemId);
    }

    /**
     * Whether a registered id-keyed {@link ItemTextResolver} composes a display for this id. Checked with
     * {@code item == null}, so per-instance resolvers (SlimeTinker) report false here - those items carry
     * their own {@code items.yml} entries for audit purposes.
     */
    private boolean isResolverCovered(@Nonnull String itemId) {
        return tryResolvers(null, itemId, "en") != null;
    }

    /**
     * Boot audit of translation coverage: for every enabled item (except {@link VanillaItem}), flags two
     * independent gaps and writes the full per-addon breakdown to {@code out}. Runs each launch so the
     * migration to the unified name/lore system stays visible.
     *
     * <ul>
     *   <li><b>untranslated-name</b> - no explicit {@code name:} entry in any language's items.yml (and not
     *       deliberately English-everywhere via {@link FallbackSafe}). Such an item shows its hardcoded
     *       English name, or - if it has none - the raw vanilla/id name to every viewer. This is why e.g.
     *       SlimeTinker's assembled tools look untranslated even though the addon ships an items.yml: the
     *       registered id simply isn't a key in it.</li>
     *   <li><b>hardcoded-lore</b> - the template still carries hardcoded lore and has no
     *       type/description/stats/usage block, so its lore can't be localized.</li>
     * </ul>
     *
     * Both checks are family-aware (an id resolved from a {@code %MOB%} template counts as covered), so
     * runtime-generated item families are not false-positived.
     */
    public void auditUnmigratedLore(@Nonnull java.io.File out) {
        Set<String> fallbackSafe = FallbackSafe.itemIds();
        Map<String, List<String>> nameGaps = new java.util.TreeMap<>();
        Map<String, List<String>> loreGaps = new java.util.TreeMap<>();
        int totalName = 0;
        int totalLore = 0;

        for (SlimefunItem item : Slimefun.getRegistry().getEnabledSlimefunItems()) {
            try {
                if (item instanceof VanillaItem) {
                    continue; // deliberately no custom name/lore - the vanilla client localizes it
                }

                String id = item.getId();
                String addon = item.getAddon().getName();

                if (!hasNameTranslation(id) && !fallbackSafe.contains(id) && !isRenderedByResolver(item)) {
                    nameGaps.computeIfAbsent(addon, k -> new ArrayList<>()).add(id);
                    totalName++;
                }

                if (!hasAnyBlock(id)) {
                    // The live template is stripped to id-only at boot, so the addon's own lore only
                    // survives in the pre-bake baseline - read that or the audit always reports zero.
                    ItemStack template = englishBaseline.containsKey(id) ? englishBaseline.get(id) : item.getItem();
                    List<String> lore = (template != null && template.hasItemMeta()) ? template.getItemMeta().getLore() : null;

                    if (lore != null && !lore.isEmpty()) {
                        loreGaps.computeIfAbsent(addon, k -> new ArrayList<>()).add(id);
                        totalLore++;
                    }
                }
            } catch (Exception | LinkageError ignored) {
                // A single broken item must not abort the audit.
            }
        }

        if (totalName == 0 && totalLore == 0) {
            return;
        }

        Slimefun.logger().log(Level.WARNING, "[lore] {0} item(s) with an untranslated name and {1} item(s) still using hardcoded lore (move both to en/items.yml: name + type/description/stats/usage). Full list: {2}", new Object[] { totalName, totalLore, out.getName() });

        Set<String> auditedAddons = new java.util.TreeSet<>();
        auditedAddons.addAll(nameGaps.keySet());
        auditedAddons.addAll(loreGaps.keySet());

        for (String addon : auditedAddons) {
            int names = nameGaps.getOrDefault(addon, Collections.<String>emptyList()).size();
            int lores = loreGaps.getOrDefault(addon, Collections.<String>emptyList()).size();
            Slimefun.logger().log(Level.WARNING, "[lore]   {0}: {1} untranslated-name, {2} hardcoded-lore", new Object[] { addon, names, lores });
        }

        org.bukkit.configuration.file.YamlConfiguration config = new org.bukkit.configuration.file.YamlConfiguration();
        config.options().pathSeparator('');

        char sep = config.options().pathSeparator();

        for (String addon : auditedAddons) {
            List<String> names = nameGaps.get(addon);
            List<String> lores = loreGaps.get(addon);

            if (names != null) {
                config.set(addon + sep + "untranslated_name", names);
            }

            if (lores != null) {
                config.set(addon + sep + "hardcoded_lore", lores);
            }
        }

        try {
            config.save(out);
        } catch (java.io.IOException e) {
            Slimefun.logger().log(Level.WARNING, "Failed to write translation-coverage audit: {0}", e.getMessage());
        }
    }

    /**
     * Development helper: writes, per language, every enabled item id that has no translation, grouped
     * by addon - the exact remaining gap to fill. Used to audit localization coverage across all loaded
     * addons in one pass.
     */
    public void dumpUntranslated(@Nonnull java.io.File out, @Nonnull List<String> languages) {
        org.bukkit.configuration.file.YamlConfiguration config = new org.bukkit.configuration.file.YamlConfiguration();
        config.options().pathSeparator('\u001F'); // dot-safe separator for addon/id keys

        for (String language : languages) {
            if ("en".equalsIgnoreCase(language)) {
                ensureEnglishBaseline();
            }

            Map<String, List<String>> byAddon = new java.util.TreeMap<>();
            int total = 0;

            for (SlimefunItem item : Slimefun.getRegistry().getEnabledSlimefunItems()) {
                try {
                    // lookup(), not a direct map hit: an id covered by a %MOB% family template (e.g. every
                    // GHOST_BLOCK_<MATERIAL>) has no entry of its own and would otherwise fill the audit
                    // with hundreds of false gaps.
                    // Skip items deliberately tagged English-everywhere - the dump lists only real gaps.
                    if (lookup(language, item.getId()) == null && !FallbackSafe.itemIds().contains(item.getId())
                            && !isResolverTranslated(item.getId(), language)) {
                        byAddon.computeIfAbsent(item.getAddon().getName(), k -> new ArrayList<>())
                            .add(item.getId() + "\t" + englishName(item).replace('§', '&'));
                        total++;
                    }
                } catch (Exception | LinkageError ignored) {
                    // A broken item must not break the audit.
                }
            }

            config.set(language + "_total_untranslated", total);

            for (Map.Entry<String, List<String>> entry : byAddon.entrySet()) {
                config.set(language + "\u001F" + entry.getKey(), entry.getValue());
            }
        }

        try {
            config.save(out);
            Slimefun.logger().log(Level.INFO, "Dumped untranslated-item audit to {0}", out.getPath());
        } catch (java.io.IOException e) {
            Slimefun.logger().log(Level.WARNING, "Failed to dump untranslated audit: {0}", e.getMessage());
        }
    }

    /**
     * Last-resort display for an id no translation covers: "GHOST_BLOCK_BEEHIVE" -> "Ghost Block Beehive".
     * Mirrors {@code PacketItemRewriter.humanizeId}, which does the same for a template with no item at all.
     */
    @Nonnull
    static String humanizeId(@Nonnull String id) {
        String bare = id.contains(":") ? id.substring(id.indexOf(':') + 1) : id;
        StringBuilder out = new StringBuilder(bare.length());

        for (String word : bare.replace('-', '_').split("_")) {
            if (word.isEmpty()) {
                continue;
            }

            if (out.length() > 0) {
                out.append(' ');
            }

            out.append(Character.toUpperCase(word.charAt(0)));

            if (word.length() > 1) {
                out.append(word.substring(1).toLowerCase(Locale.ROOT));
            }
        }

        return out.length() == 0 ? id : out.toString();
    }

    private static boolean nonEmpty(@Nullable String s) {
        return s != null && !s.trim().isEmpty();
    }

    private static boolean nonEmpty(@Nonnull List<String> lines) {
        return !lines.isEmpty();
    }

    /**
     * Leaf-based coverage of a language per plugin: pluginName -> [coveredUnits, totalUnits], over all
     * enabled items grouped by their addon. A unit is one of an item's translatable leaves: {@code name}
     * (if English has one) plus each of {@code type}/{@code description}/{@code stats}/{@code usage} that
     * English defines non-empty. This counts real block coverage (not mere entry presence), so a language
     * with translated names but untranslated lore blocks scores well below 100%. An item id tagged in
     * {@link FallbackSafe#itemIds()} counts every one of its English units as covered (deliberately
     * English-everywhere). Items with zero English units contribute nothing (they can't inflate or
     * deflate the percentage). Powers the translation-percentage UI.
     */
    @Nonnull
    public Map<String, int[]> getItemUnitCoverage(@Nonnull String language) {
        // English units are the yardstick for every language (including English itself), so the baseline
        // must exist regardless of which language's coverage is being computed.
        ensureEnglishBaseline();

        boolean isEnglish = "en".equalsIgnoreCase(language);
        Map<String, ItemTranslation> englishMap = byLanguage.getOrDefault("en", Collections.<String, ItemTranslation>emptyMap());
        Map<String, ItemTranslation> langMap = isEnglish ? englishMap : byLanguage.getOrDefault(language, Collections.<String, ItemTranslation>emptyMap());
        Set<String> fallbackSafe = FallbackSafe.itemIds();
        Map<String, int[]> coverage = new LinkedHashMap<>();

        for (SlimefunItem item : Slimefun.getRegistry().getEnabledSlimefunItems()) {
            try {
                String id = item.getId();
                ItemTranslation english = englishMap.get(id);

                if (english == null) {
                    continue;
                }

                boolean safe = isEnglish || fallbackSafe.contains(id);
                ItemTranslation lang = langMap.get(id);

                int englishUnits = 0;
                int coveredUnits = 0;

                if (nonEmpty(english.name)) {
                    englishUnits++;

                    if (safe || (lang != null && nonEmpty(lang.name))) {
                        coveredUnits++;
                    }
                }

                for (BlockSelector selector : COVERAGE_BLOCKS) {
                    if (nonEmpty(selector.select(english))) {
                        englishUnits++;

                        if (safe || (lang != null && nonEmpty(selector.select(lang)))) {
                            coveredUnits++;
                        }
                    }
                }

                if (englishUnits == 0) {
                    continue;
                }

                int[] counts = coverage.computeIfAbsent(item.getAddon().getName(), k -> new int[2]);
                counts[0] += coveredUnits;
                counts[1] += englishUnits;
            } catch (Exception | LinkageError ignored) {
                // A broken item should not break the coverage report.
            }
        }

        return coverage;
    }

    /**
     * Tops up the "en" translation map with every enabled item's built-in (authored) English name,
     * without overwriting any explicit en/items.yml entry. Items register over time, so this runs lazily
     * and idempotently. After it, English is just another fully data-backed language - an item with no
     * resolvable English name is genuinely counted as untranslated, rather than English being assumed 100%.
     */
    private void ensureEnglishBaseline() {
        // Synchronized (not plain HashMap): this runs post-boot on the main thread (from getCoverage()/
        // dumpUntranslated()) while renderForPacket() may concurrently read this same "en" submap on the
        // Netty thread.
        Map<String, ItemTranslation> map = byLanguage.computeIfAbsent("en", k -> Collections.synchronizedMap(new HashMap<>()));

        for (SlimefunItem item : Slimefun.getRegistry().getEnabledSlimefunItems()) {
            try {
                if (map.containsKey(item.getId())) {
                    continue;
                }

                if (shouldStoreEnglishBaseline(item.getId(), englishName(item))) {
                    map.put(item.getId(), new ItemTranslation(englishName(item), new ArrayList<>(), new ArrayList<>(), new ArrayList<>(), new ArrayList<>(), new ArrayList<>()));
                }
            } catch (Exception | LinkageError ignored) {
                // A broken item must not break the English baseline.
            }
        }
    }

    /**
     * Whether an item's current display name is worth recording as its English baseline.
     *
     * @implNote Two ids must be refused, because a baseline is an EXACT entry and exact entries beat
     *           family templates in {@link #lookup}:
     *           <ul>
     *           <li>a name that is just the id - under the "name is always the id" rule that is what every
     *           un-translated template carries, so storing it pins the raw id as the item's English name;</li>
     *           <li>an id a {@code %MOB%} family already covers - the family is the translation, and a
     *           baseline entry would shadow it for every language.</li>
     *           </ul>
     *           Together these were why every family-covered item (SoulJars' per-mob jars, FoxyMachines'
     *           per-material ghost blocks) rendered its raw id: the baseline ran post-boot and shadowed
     *           the family for the rest of the session.
     */
    boolean shouldStoreEnglishBaseline(@Nonnull String id, @Nullable String name) {
        if (name == null || ChatColor.stripColor(name).trim().isEmpty()) {
            return false;
        }

        if (id.equals(ChatColor.stripColor(name).trim())) {
            return false;
        }

        for (String language : familiesByLanguage.keySet()) {
            if (resolveFamily(language, id) != null) {
                return false;
            }
        }

        return true;
    }

    /** The authored English name of an item: its pre-bake baseline if it was re-skinned, else its current name. */
    @Nullable
    private String englishName(@Nonnull SlimefunItem item) {
        ItemStack english = englishBaseline.containsKey(item.getId()) ? englishBaseline.get(item.getId()) : item.getItem();

        if (english != null && english.hasItemMeta() && english.getItemMeta().hasDisplayName()) {
            return english.getItemMeta().getDisplayName();
        }

        return item.getItemName();
    }
}
