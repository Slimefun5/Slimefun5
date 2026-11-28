package io.github.thebusybiscuit.slimefun5.core.checks.sandbox;

import java.util.Collections;

import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;

class ItemTallyTest {

    @BeforeEach
    void setUp() {
        MockBukkit.mock();
    }

    @AfterEach
    void tearDown() {
        MockBukkit.unmock();
    }

    @Test
    void itemsMovedIntoACountedStoreAreConserved() {
        ItemTally before = new ItemTally()
            .add(new ItemStack(Material.IRON_INGOT, 8))
            .addAll(Collections.singletonMap(new ItemStack(Material.IRON_INGOT), 3_000_000_000L));
        ItemTally after = new ItemTally()
            .addAll(Collections.singletonMap(new ItemStack(Material.IRON_INGOT), 3_000_000_008L));

        Assertions.assertEquals(Collections.emptyList(), after.changesSince(before));
    }

    @Test
    void aCountThatGrowsWithoutAnySourceIsAChange() {
        ItemTally before = new ItemTally().add(new ItemStack(Material.IRON_INGOT, 8));
        ItemTally after = new ItemTally()
            .add(new ItemStack(Material.IRON_INGOT, 8))
            .add(new ItemStack(Material.IRON_INGOT), 5);

        Assertions.assertEquals(Collections.singletonList("+5 IRON_INGOT"), after.changesSince(before));
    }
}
