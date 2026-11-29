package io.github.thebusybiscuit.slimefun5.core.services.localization;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.TreeMap;

import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;

import io.github.thebusybiscuit.slimefun5.api.items.SlimefunItem;
import io.github.thebusybiscuit.slimefun5.api.items.SlimefunItemStack;
import io.github.thebusybiscuit.slimefun5.implementation.Slimefun;
import io.github.thebusybiscuit.slimefun5.implementation.setup.SlimefunItemSetup;
import io.github.thebusybiscuit.slimefun5.utils.compatibility.ItemMetaCompat;
import io.github.thebusybiscuit.slimefun5.utils.compatibility.PdcCompat;

/**
 * A resource pack keyed on custom model data must keep texturing an item after the per-viewer packet rewrite,
 * in the hotbar and in menus. The NMS conversion around the rewrite needs a real server, so this runs the
 * bukkit-side steps {@code PacketTranslationService#rewriteItem} performs, in the same order.
 */
class PacketTextureSurvivalTest {

    private static final int MODEL_DATA = 7421;
    private static final String ITEM_ID = "ELECTRIC_MOTOR";

    @BeforeAll
    public static void load() {
        MockBukkit.mock();
        Slimefun plugin = MockBukkit.load(Slimefun.class);
        SlimefunItemSetup.setup(plugin);
    }

    @AfterAll
    public static void unload() {
        MockBukkit.unmock();
    }

    private static void translateIntoGerman() {
        Slimefun.getItemTranslationService().loadTranslationsForTest("de", new ByteArrayInputStream(
            (ITEM_ID + ":\n  name: '&aElektromotor'\n  type: '&7Bauteil'\n").getBytes(StandardCharsets.UTF_8)));
        Slimefun.getItemTranslationService().clearRenderCache();
    }

    private static ItemStack textured(ItemStack item) {
        ItemMeta meta = item.getItemMeta();
        ItemMetaCompat.setCustomModelData(meta, MODEL_DATA);
        item.setItemMeta(meta);
        return item;
    }

    /** Everything the rewrite may legitimately change is removed, so what remains must be identical. */
    private static Map<String, Object> untranslatedState(ItemStack item) {
        Map<String, Object> state = new TreeMap<>(item.getItemMeta().serialize());
        state.remove("display-name");
        state.remove("lore");
        state.remove("PublicBukkitValues");
        state.put("type", item.getType());
        state.put("amount", item.getAmount());
        return state;
    }

    private static ItemStack rewrittenSlimefunItem(ItemStack server) {
        ItemStack shown = server.clone();
        ShownOriginal original = ShownOriginal.of(shown);
        PacketItemRewriter.applyPacketTranslation(shown, ITEM_ID, "de", TranslationConfig.FallbackMode.ENGLISH, true);
        original.stashOnto(shown);
        return shown;
    }

    private static ItemStack rewrittenMenuItem(ItemStack server, String presetId) {
        Slimefun.getMenuTranslationService().load("de", new ByteArrayInputStream(
            (presetId + ":\n  '1':\n    name: 'Brennstoff'\n").getBytes(StandardCharsets.UTF_8)));
        Slimefun.getMenuTranslationService().load("en", new ByteArrayInputStream(
            (presetId + ":\n  '1':\n    name: 'Fuel Slot'\n").getBytes(StandardCharsets.UTF_8)));
        ItemStack stamped = MenuSlotStamp.apply(server, presetId, 1);
        ShownOriginal original = ShownOriginal.of(stamped);
        ItemStack shown = Slimefun.getMenuTranslationService().rewriteStampedItem(stamped, "de");
        Assertions.assertNotNull(shown, "the slot must be rewritten, or this test proves nothing");
        original.stashOnto(shown);
        return shown;
    }

    private static ItemStack namedPaper(String name) {
        ItemStack item = new ItemStack(Material.PAPER);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(name);
        item.setItemMeta(meta);
        return item;
    }

    @Test
    void aSlimefunItemKeepsItsModelDataAndEveryOtherComponent() {
        translateIntoGerman();
        ItemStack server = textured(SlimefunItem.getById(ITEM_ID).getItem().clone());

        ItemStack shown = rewrittenSlimefunItem(server);

        Assertions.assertTrue(ItemMetaCompat.hasCustomModelData(shown.getItemMeta()));
        Assertions.assertEquals(MODEL_DATA, ItemMetaCompat.getCustomModelData(shown.getItemMeta()));
        Assertions.assertEquals(untranslatedState(server), untranslatedState(shown));
    }

    @Test
    void theRewriteReallyChangedTheNameSoTheComparisonIsNotVacuous() {
        translateIntoGerman();
        ItemStack server = textured(SlimefunItem.getById(ITEM_ID).getItem().clone());

        ItemStack shown = rewrittenSlimefunItem(server);

        Assertions.assertEquals("Elektromotor", ChatColor.stripColor(shown.getItemMeta().getDisplayName()));
        Assertions.assertNotNull(PdcCompat.getString(shown.getItemMeta(), Slimefun.getRegistry().getShownOriginalKey()));
    }

    @Test
    void aTranslatedMenuSlotKeepsItsModelDataAndEveryOtherComponent() {
        ItemStack server = textured(namedPaper("Fuel Slot"));

        ItemStack shown = rewrittenMenuItem(server, "TEXTURE_SURVIVAL_PRESET");

        Assertions.assertEquals("Brennstoff", shown.getItemMeta().getDisplayName());
        Assertions.assertEquals(MODEL_DATA, ItemMetaCompat.getCustomModelData(shown.getItemMeta()));
        Assertions.assertEquals(untranslatedState(server), untranslatedState(shown));
    }

    @Test
    void anInternalChromeStackIsLeftCompletelyUntouched() {
        ItemStack server = textured(new SlimefunItemStack("_UI_MENU", Material.COMPARATOR, "&eSettings").item());
        Map<String, Object> before = new TreeMap<>(server.getItemMeta().serialize());

        ItemStack shown = server.clone();
        PacketItemRewriter.applyPacketTranslation(shown, "_UI_MENU", "de", TranslationConfig.FallbackMode.ENGLISH, true);

        Assertions.assertEquals(before, new TreeMap<>(shown.getItemMeta().serialize()));
    }

    @Test
    void anOrphanedTemplateKeepsItsModelData() {
        ItemStack server = textured(new SlimefunItemStack("REMOVED_ADDON_ITEM", Material.STONE, "Placeholder").item());

        ItemStack shown = server.clone();
        PacketItemRewriter.applyPacketTranslation(shown, "REMOVED_ADDON_ITEM", "de", TranslationConfig.FallbackMode.ENGLISH, true);

        Assertions.assertEquals(MODEL_DATA, ItemMetaCompat.getCustomModelData(shown.getItemMeta()));
    }

    @Test
    void aStackSentBackFromTheClientRestoresToTheServersOwnStack() {
        translateIntoGerman();
        ItemStack server = textured(SlimefunItem.getById(ITEM_ID).getItem().clone());
        ItemStack shown = rewrittenSlimefunItem(server);

        Assertions.assertTrue(ShownOriginal.restore(shown));

        Assertions.assertEquals(MODEL_DATA, ItemMetaCompat.getCustomModelData(shown.getItemMeta()));
        Assertions.assertEquals(server.getItemMeta().serialize(), shown.getItemMeta().serialize());
    }
}
