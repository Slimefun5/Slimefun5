package io.github.thebusybiscuit.slimefun5.implementation.items.multiblocks;

import org.bukkit.Material;
import org.bukkit.block.BlockFace;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

import io.github.thebusybiscuit.slimefun5.core.guide.options.SlimefunGuideSettings;
import io.github.thebusybiscuit.slimefun5.core.multiblocks.MultiBlockMachine;

/** A machine used by hand takes every input its recipe names, however many cells and items those are. */
class MultiBlockInputAmountTest extends DispenserMachineTestSetup {

    @Test
    void aSmelteryNeedsAnInputOncePerCell() {
        AbstractSmeltery smeltery = smeltery();
        smeltery.addRecipe(cells(2, new ItemStack(Material.SUGAR)), new ItemStack(Material.HONEYCOMB, 4));
        dispenser.setItem(0, new ItemStack(Material.SUGAR));

        smeltery.onInteract(player, clicked);

        assertInside(1, Material.SUGAR);
        assertInside(0, Material.HONEYCOMB);

        dispenser.setItem(0, new ItemStack(Material.SUGAR, 3));

        smeltery.onInteract(player, clicked);

        assertInside(1, Material.SUGAR);
        assertInside(4, Material.HONEYCOMB);
    }

    @Test
    void aGrindStoneNeedsEveryCellOfItsRecipe() {
        assertNeedsNine(registered(new GrindStone(itemGroup, named("TEST_GRIND_STONE"))));
    }

    @Test
    void anOreCrusherNeedsEveryCellOfItsRecipe() {
        assertNeedsNine(registered(new OreCrusher(itemGroup, named("TEST_ORE_CRUSHER"))));
    }

    @Test
    void aCompressorNeedsEveryCellOfItsRecipe() {
        assertNeedsNine(registered(new Compressor(itemGroup, named("TEST_COMPRESSOR"))));
    }

    @Test
    void aPressureChamberNeedsEveryCellOfItsRecipe() {
        PressureChamber chamber = registered(new PressureChamber(itemGroup, named("TEST_PRESSURE_CHAMBER")));
        clicked = dispenserBlock.getRelative(BlockFace.DOWN).getRelative(BlockFace.DOWN);

        assertNeedsNine(chamber);
    }

    @Test
    void aJuicerTakesTheAmountItsRecipeNames() {
        Juicer juicer = registered(new Juicer(itemGroup, named("TEST_JUICER")));
        juicer.addRecipe(new ItemStack[] {new ItemStack(Material.APPLE, 3)}, new ItemStack(Material.DIAMOND));
        dispenser.setItem(0, new ItemStack(Material.APPLE, 4));

        juicer.onInteract(player, clicked);

        assertInside(1, Material.APPLE);
        assertInside(1, Material.DIAMOND);
    }

    @Test
    void anArmorForgeWithoutRoomTakesTheAmountItsRecipeNames() {
        ArmorForge forge = registered(new ArmorForge(itemGroup, named("TEST_ARMOR_FORGE")));
        forge.addRecipe(cells(9, new ItemStack(Material.IRON_INGOT, 2)), new ItemStack(Material.IRON_CHESTPLATE));
        fillFrom(0, new ItemStack(Material.IRON_INGOT, 5));

        try (MockedStatic<SlimefunGuideSettings> silent = Mockito.mockStatic(SlimefunGuideSettings.class)) {
            forge.onInteract(player, clicked);
        }

        assertInside(27, Material.IRON_INGOT);
        Assertions.assertEquals(1, dropped(Material.IRON_CHESTPLATE), this::shown);
    }

    private void assertNeedsNine(MultiBlockMachine machine) {
        machine.addRecipe(cells(9, new ItemStack(Material.YELLOW_TERRACOTTA)), new ItemStack(Material.GLOWSTONE_DUST, 9));
        dispenser.setItem(0, new ItemStack(Material.YELLOW_TERRACOTTA, 8));

        machine.onInteract(player, clicked);
        server.getScheduler().performTicks(70);

        assertInside(8, Material.YELLOW_TERRACOTTA);
        assertInside(0, Material.GLOWSTONE_DUST);

        dispenser.setItem(0, new ItemStack(Material.YELLOW_TERRACOTTA, 10));

        machine.onInteract(player, clicked);
        server.getScheduler().performTicks(70);

        assertInside(1, Material.YELLOW_TERRACOTTA);
        assertInside(9, Material.GLOWSTONE_DUST);
    }

    private void assertInside(int expected, Material material) {
        Assertions.assertEquals(expected, inside(material), this::shown);
    }
}
