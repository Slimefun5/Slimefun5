package io.github.thebusybiscuit.slimefun5.utils.compatibility;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import java.util.function.Predicate;

import org.bukkit.Material;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;

class MaterialCompatItemFormTest {

    /**
     * 1.8.8's materials as the tests need them: the item materials, everything else being block-only or absent.
     */
    private static final Set<String> LEGACY_ITEMS = new HashSet<>(Arrays.asList("WOOD_DOOR", "SPRUCE_DOOR_ITEM", "BIRCH_DOOR_ITEM", "JUNGLE_DOOR_ITEM", "ACACIA_DOOR_ITEM", "DARK_OAK_DOOR_ITEM", "SIGN", "CARROT_ITEM", "POTATO_ITEM", "SKULL_ITEM"));
    private static final Predicate<String> IS_LEGACY_ITEM = LEGACY_ITEMS::contains;

    @BeforeEach
    void setUp() {
        MockBukkit.mock();
    }

    @AfterEach
    void tearDown() {
        MockBukkit.unmock();
    }

    @Test
    void anItemIsItsOwnItemForm() {
        Assertions.assertEquals(Material.OAK_DOOR, MaterialCompat.itemForm(Material.OAK_DOOR));
    }

    @Test
    void aBlockWithNoItemOnThisVersionHasNoItemForm() {
        Assertions.assertNull(MaterialCompat.itemForm(Material.WATER));
        Assertions.assertNull(MaterialCompat.itemForm(Material.LAVA));
    }

    @Test
    void aBlockOnlyDoorTakesItsItemMaterial() {
        Assertions.assertEquals("WOOD_DOOR", MaterialCompat.itemFormName("WOODEN_DOOR", IS_LEGACY_ITEM));
        Assertions.assertEquals("SPRUCE_DOOR_ITEM", MaterialCompat.itemFormName("SPRUCE_DOOR", IS_LEGACY_ITEM));
        Assertions.assertEquals("ACACIA_DOOR_ITEM", MaterialCompat.itemFormName("ACACIA_DOOR", IS_LEGACY_ITEM));
        Assertions.assertEquals("DARK_OAK_DOOR_ITEM", MaterialCompat.itemFormName("DARK_OAK_DOOR", IS_LEGACY_ITEM));
    }

    @Test
    void aBlockOnlySignTakesItsItemMaterial() {
        Assertions.assertEquals("SIGN", MaterialCompat.itemFormName("SIGN_POST", IS_LEGACY_ITEM));
    }

    @Test
    void aBlockOnlyCropTakesItsItemMaterial() {
        Assertions.assertEquals("CARROT_ITEM", MaterialCompat.itemFormName("CARROT", IS_LEGACY_ITEM));
        Assertions.assertEquals("POTATO_ITEM", MaterialCompat.itemFormName("POTATO", IS_LEGACY_ITEM));
    }

    @Test
    void aBlockWithNoItemAtAllHasNoItemForm() {
        Assertions.assertNull(MaterialCompat.itemFormName("WATER", IS_LEGACY_ITEM));
        Assertions.assertNull(MaterialCompat.itemFormName("NOT_A_MATERIAL", IS_LEGACY_ITEM));
    }
}
