package io.github.thebusybiscuit.slimefun5.utils.compatibility;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

import org.bukkit.Material;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;

class MaterialCompatPresentTest {

    @BeforeEach
    void setUp() {
        MockBukkit.mock();
    }

    @AfterEach
    void tearDown() {
        MockBukkit.unmock();
    }

    @Test
    void aMaterialTheVersionLacksIsLeftOut() {
        Set<Material> present = MaterialCompat.present(Material.SOUL_SAND, null);

        Assertions.assertEquals(Collections.singleton(Material.SOUL_SAND), present);
    }

    @Test
    void everyPresentMaterialIsKept() {
        Set<Material> present = MaterialCompat.present(Material.SOUL_SAND, Material.GRAVEL);

        Assertions.assertEquals(new HashSet<>(Arrays.asList(Material.SOUL_SAND, Material.GRAVEL)), present);
    }
}
