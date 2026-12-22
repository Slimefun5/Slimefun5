package io.github.thebusybiscuit.slimefun5.implementation.items.multiblocks;

import java.util.function.Consumer;

import org.bukkit.Material;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.inventory.meta.EnchantmentStorageMeta;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.PotionMeta;
import org.bukkit.potion.PotionType;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import io.github.thebusybiscuit.slimefun5.api.MinecraftVersion;
import io.github.thebusybiscuit.slimefun5.implementation.SlimefunItems;
import io.github.thebusybiscuit.slimefun5.utils.compatibility.DataValues;
import io.github.thebusybiscuit.slimefun5.utils.compatibility.LegacyDataValueStack;
import io.github.thebusybiscuit.slimefun5.utils.compatibility.SimulatedVersion;

/** Which vanilla items fill a recipe cell of a crafting table that they do not match exactly. */
class CraftingTableStandInTest extends DispenserMachineTestSetup {

    private EnhancedCraftingTable table;

    @BeforeEach
    void setUpTable() {
        table = registered(new EnhancedCraftingTable(itemGroup, named("STAND_IN_TABLE")));
    }

    @Test
    void aPlainItemDoesNotFillACellThatAsksForASpecialOne() {
        ItemStack special = with(Material.PAPER, meta -> {
            meta.setDisplayName("Special paper");
            meta.addEnchant(Enchantment.UNBREAKING, 3, true);
        });

        assertRefuses(new ItemStack(Material.PAPER), special);
        assertFills(special.clone(), special);
    }

    @Test
    void aWaterBottleDoesNotFillACellThatAsksForAnotherPotion() {
        ItemStack weakness = with(Material.POTION, meta -> ((PotionMeta) meta).setBasePotionType(PotionType.WEAKNESS));

        assertRefuses(with(Material.POTION, meta -> ((PotionMeta) meta).setBasePotionType(PotionType.WATER)), weakness);
        assertFills(weakness.clone(), weakness);
    }

    @Test
    void aWornRenamedOrEnchantedItemStillFillsAPlainCell() {
        ItemStack plain = new ItemStack(Material.IRON_PICKAXE);

        assertFills(with(Material.IRON_PICKAXE, meta -> ((Damageable) meta).setDamage(20)), plain);
        assertFills(with(Material.IRON_PICKAXE, meta -> meta.setDisplayName("Old friend")), plain);
        assertFills(with(Material.IRON_PICKAXE, meta -> meta.addEnchant(Enchantment.UNBREAKING, 3, true)), plain);
    }

    @Test
    void anyWoodStillFillsAPlainWoodCell() {
        assertFills(new ItemStack(Material.BIRCH_PLANKS), new ItemStack(Material.OAK_PLANKS));
        assertFills(new ItemStack(Material.STRIPPED_SPRUCE_LOG), new ItemStack(Material.OAK_LOG));
        assertRefuses(new ItemStack(Material.OAK_LOG), new ItemStack(Material.OAK_PLANKS));
    }

    @Test
    void aSlimefunItemNeverStandsInForItsMaterial() {
        assertRefuses(SlimefunItems.MAGIC_SUGAR.item(), new ItemStack(Material.SUGAR));
        assertRefuses(new ItemStack(Material.SUGAR), SlimefunItems.MAGIC_SUGAR.item());
    }

    @Test
    void belowDataValueRemovalAVariantIsASpecialItem() throws ReflectiveOperationException {
        SimulatedVersion.set(MinecraftVersion.MINECRAFT_1_12);
        ItemStack plain = new LegacyDataValueStack(Material.PAPER, 0, 1);
        ItemStack variant = new LegacyDataValueStack(Material.PAPER, 4, 1);

        Assertions.assertFalse(AbstractCraftingTable.standsInFor(plain, variant));
        Assertions.assertTrue(AbstractCraftingTable.standsInFor(variant, plain));
        Assertions.assertTrue(AbstractCraftingTable.standsInFor(new LegacyDataValueStack(Material.OAK_PLANKS, 0, 1), new LegacyDataValueStack(Material.OAK_PLANKS, 2, 1)));
    }

    @Test
    void aRenamedVariantFillsACellThatNamesItsDataValueOrAny() throws ReflectiveOperationException {
        SimulatedVersion.set(MinecraftVersion.MINECRAFT_1_12);
        ItemStack renamed = new LegacyDataValueStack(Material.PAPER, 14, 1);
        ItemMeta meta = renamed.getItemMeta();
        meta.setDisplayName("Mine");
        renamed.setItemMeta(meta);

        Assertions.assertTrue(AbstractCraftingTable.standsInFor(renamed, new LegacyDataValueStack(Material.PAPER, 14, 1)));
        Assertions.assertTrue(AbstractCraftingTable.standsInFor(renamed, new LegacyDataValueStack(Material.PAPER, DataValues.ANY, 1)));
        Assertions.assertFalse(AbstractCraftingTable.standsInFor(renamed, new LegacyDataValueStack(Material.PAPER, 4, 1)));
    }

    @Test
    void everyLogBelowDataValueRemovalFillsALogCell() {
        Assertions.assertTrue(AbstractCraftingTable.isSameWoodForm("LOG", "LOG_2"));
        Assertions.assertTrue(AbstractCraftingTable.isSameWoodForm("LOG_2", "LOG"));
        Assertions.assertTrue(AbstractCraftingTable.isSameWoodForm("WOOD", "WOOD"));
        Assertions.assertFalse(AbstractCraftingTable.isSameWoodForm("LOG", "WOOD"));
        Assertions.assertTrue(AbstractCraftingTable.isSameWoodForm("BIRCH_LOG", "OAK_LOG"));
        Assertions.assertFalse(AbstractCraftingTable.isSameWoodForm("BIRCH_LOG", "OAK_PLANKS"));
    }

    @Test
    void anotherEnchantedBookDoesNotFillACellThatNamesOne() {
        ItemStack unbreaking = book(Enchantment.UNBREAKING, 3);

        assertRefuses(book(Enchantment.MENDING, 1), unbreaking);
        assertRefuses(book(Enchantment.UNBREAKING, 2), unbreaking);
        assertFills(book(Enchantment.UNBREAKING, 3), unbreaking);
    }

    @Test
    void aBookWithMoreThanTheNamedEnchantmentFillsItsCell() {
        ItemStack both = with(Material.ENCHANTED_BOOK, meta -> {
            ((EnchantmentStorageMeta) meta).addStoredEnchant(Enchantment.UNBREAKING, 3, true);
            ((EnchantmentStorageMeta) meta).addStoredEnchant(Enchantment.MENDING, 1, true);
        });

        assertFills(both, book(Enchantment.UNBREAKING, 3));
    }

    @Test
    void anyEnchantedBookFillsACellThatStoresNoEnchantment() {
        assertFills(book(Enchantment.MENDING, 1), new ItemStack(Material.ENCHANTED_BOOK));
        assertFills(book(Enchantment.MENDING, 1), with(Material.ENCHANTED_BOOK, meta -> meta.addEnchant(Enchantment.UNBREAKING, 3, true)));
    }

    private static ItemStack book(Enchantment enchantment, int level) {
        return with(Material.ENCHANTED_BOOK, meta -> ((EnchantmentStorageMeta) meta).addStoredEnchant(enchantment, level, true));
    }

    private void assertFills(ItemStack held, ItemStack cell) {
        Assertions.assertTrue(crafts(held, cell), () -> held + " fills " + cell);
    }

    private void assertRefuses(ItemStack held, ItemStack cell) {
        Assertions.assertFalse(crafts(held, cell), () -> held + " does not fill " + cell);
    }

    private boolean crafts(ItemStack held, ItemStack cell) {
        table.getRecipes().clear();
        table.addRecipe(cells(1, cell), new ItemStack(Material.DIAMOND));
        dispenser.setItem(0, held);
        return table.findRecipe(dispenser) != null;
    }

    private static ItemStack with(Material type, Consumer<ItemMeta> change) {
        ItemStack item = new ItemStack(type);
        ItemMeta meta = item.getItemMeta();
        change.accept(meta);
        item.setItemMeta(meta);
        return item;
    }
}
