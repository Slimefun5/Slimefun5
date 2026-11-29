package io.github.thebusybiscuit.slimefun5.api.recipes;

import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;

import io.github.thebusybiscuit.slimefun5.implementation.Slimefun;
import io.github.thebusybiscuit.slimefun5.libraries.keys.NamespacedKey;

class RecipeTypeMarkerTest {

    @BeforeAll
    static void load() {
        MockBukkit.mock();
        MockBukkit.load(Slimefun.class);
    }

    @AfterAll
    static void unload() {
        MockBukkit.unmock();
    }

    @Test
    void coreWorldTypesAreMarked() {
        RecipeType[] worldTypes = {RecipeType.MOB_DROP, RecipeType.BARTER_DROP, RecipeType.INTERACT, RecipeType.GOLD_PAN,
            RecipeType.GEO_MINER, RecipeType.NUCLEAR_REACTOR, RecipeType.MULTIBLOCK, RecipeType.NULL};

        for (RecipeType type : worldTypes) {
            Assertions.assertTrue(type.isObtainedInWorld(), type.getKey() + " should be marked");
        }
    }

    @Test
    void craftingTypesAreNotMarked() {
        Assertions.assertFalse(RecipeType.ENHANCED_CRAFTING_TABLE.isObtainedInWorld());
        Assertions.assertFalse(RecipeType.ANCIENT_ALTAR.isObtainedInWorld());
        Assertions.assertFalse(RecipeType.FREEZER.isObtainedInWorld());
    }

    @Test
    void aNewTypeIsUnmarkedUntilMarked() {
        RecipeType type = new RecipeType(new NamespacedKey(Slimefun.instance(), "marker_test"), new ItemStack(Material.STONE));

        Assertions.assertFalse(type.isObtainedInWorld());
        Assertions.assertSame(type, type.markObtainedInWorld());
        Assertions.assertTrue(type.isObtainedInWorld());
    }

    @Test
    void machineIdIsTheNamedItem() {
        Assertions.assertEquals("ENHANCED_CRAFTING_TABLE", RecipeType.ENHANCED_CRAFTING_TABLE.getMachineId());
        Assertions.assertEquals("", RecipeType.NULL.getMachineId());
    }
}
