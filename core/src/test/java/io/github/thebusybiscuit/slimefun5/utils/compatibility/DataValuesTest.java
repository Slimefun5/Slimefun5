package io.github.thebusybiscuit.slimefun5.utils.compatibility;

import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;

import io.github.thebusybiscuit.slimefun5.api.MinecraftVersion;
import io.github.thebusybiscuit.slimefun5.implementation.Slimefun;
import io.github.thebusybiscuit.slimefun5.utils.SlimefunUtils;

import me.mrCookieSlime.Slimefun.Objects.SlimefunItem.abstractItems.MachineFuel;

class DataValuesTest {

    @BeforeEach
    void setUp() {
        MockBukkit.mock();
        MockBukkit.load(Slimefun.class);
    }

    @AfterEach
    void tearDown() {
        MockBukkit.unmock();
    }

    @Test
    void variantsOfOneMaterialDifferBelow113() throws ReflectiveOperationException {
        SimulatedVersion.set(MinecraftVersion.MINECRAFT_1_8);

        Assertions.assertFalse(SlimefunUtils.isItemSimilar(variant(Material.SAND, 1), variant(Material.SAND, 0), true));
        Assertions.assertFalse(SlimefunUtils.isItemSimilar(variant(Material.SAND, 0), variant(Material.SAND, 1), true));
        Assertions.assertTrue(SlimefunUtils.isItemSimilar(variant(Material.SAND, 1), variant(Material.SAND, 1), true));
    }

    @Test
    void aDamagedToolStillMatchesBelow113() throws ReflectiveOperationException {
        SimulatedVersion.set(MinecraftVersion.MINECRAFT_1_12);

        Assertions.assertTrue(SlimefunUtils.isItemSimilar(variant(Material.DIAMOND_PICKAXE, 10), variant(Material.DIAMOND_PICKAXE, 0), true));
    }

    @Test
    void anAnyVariantIngredientMatchesEveryVariantBelow113() throws ReflectiveOperationException {
        SimulatedVersion.set(MinecraftVersion.MINECRAFT_1_8);
        ItemStack anyLog = DataValues.asAnyVariant(variant(Material.OAK_LOG, 0));

        Assertions.assertEquals(DataValues.ANY, anyLog.getDurability());
        Assertions.assertTrue(SlimefunUtils.isItemSimilar(variant(Material.OAK_LOG, 0), anyLog, true));
        Assertions.assertTrue(SlimefunUtils.isItemSimilar(variant(Material.OAK_LOG, 2), anyLog, true));
    }

    @Test
    void aDamageableIngredientIsNeverAWildcard() throws ReflectiveOperationException {
        SimulatedVersion.set(MinecraftVersion.MINECRAFT_1_8);

        Assertions.assertEquals(0, DataValues.asAnyVariant(variant(Material.DIAMOND_PICKAXE, 0)).getDurability());
    }

    @Test
    void aFuelKeepsItsDataValueBelow113() throws ReflectiveOperationException {
        SimulatedVersion.set(MinecraftVersion.MINECRAFT_1_8);
        MachineFuel charcoal = new MachineFuel(8, variant(Material.COAL, 1));
        MachineFuel anyLog = new MachineFuel(4, DataValues.asAnyVariant(variant(Material.OAK_LOG, 0)));

        Assertions.assertTrue(charcoal.test(variant(Material.COAL, 1)));
        Assertions.assertFalse(charcoal.test(variant(Material.COAL, 0)));
        Assertions.assertTrue(anyLog.test(variant(Material.OAK_LOG, 1)));
    }

    @Test
    void aShownWildcardHasDataValueZeroBelow113() throws ReflectiveOperationException {
        SimulatedVersion.set(MinecraftVersion.MINECRAFT_1_8);

        Assertions.assertEquals(0, DataValues.shown(variant(Material.OAK_LOG, DataValues.ANY)).getDurability());
        Assertions.assertEquals(2, DataValues.shown(variant(Material.OAK_LOG, 2)).getDurability());
    }

    @Test
    void nothingChangesFrom113() {
        Assertions.assertTrue(SlimefunUtils.isItemSimilar(variant(Material.SAND, 1), variant(Material.SAND, 0), true));
        Assertions.assertEquals(0, DataValues.asAnyVariant(variant(Material.OAK_LOG, 0)).getDurability());
        Assertions.assertEquals(new ItemStack(Material.OAK_LOG, 4), DataValues.anyVariant(Material.OAK_LOG, 4));
    }

    private static ItemStack variant(Material material, int dataValue) {
        return new LegacyDataValueStack(material, dataValue, 1);
    }
}
