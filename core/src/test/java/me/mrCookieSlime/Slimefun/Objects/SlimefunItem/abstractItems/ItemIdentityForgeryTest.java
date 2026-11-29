package me.mrCookieSlime.Slimefun.Objects.SlimefunItem.abstractItems;

import java.util.Locale;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;

import io.github.bakedlibs.dough.items.CustomItemStack;
import io.github.bakedlibs.dough.items.ItemUtils;
import io.github.thebusybiscuit.slimefun5.api.items.ItemGroup;
import io.github.thebusybiscuit.slimefun5.api.items.SlimefunItem;
import io.github.thebusybiscuit.slimefun5.api.items.SlimefunItemStack;
import io.github.thebusybiscuit.slimefun5.api.recipes.RecipeType;
import io.github.thebusybiscuit.slimefun5.implementation.Slimefun;
import io.github.thebusybiscuit.slimefun5.libraries.keys.NamespacedKey;
import io.github.thebusybiscuit.slimefun5.utils.SlimefunUtils;
import io.github.thebusybiscuit.slimefun5.utils.itemstack.ItemStackWrapper;

import me.mrCookieSlime.Slimefun.api.inventory.BlockMenu;
import me.mrCookieSlime.Slimefun.api.inventory.BlockMenuPreset;
import me.mrCookieSlime.Slimefun.api.inventory.InventoryFit;

/**
 * A vanilla stack renamed to a Slimefun id (an anvil can type {@code FORGE_TEST_DUST}) must never pass as
 * that Slimefun item, in a comparison or in a stack merge.
 */
class ItemIdentityForgeryTest {

    private static final String DUST_ID = "FORGE_TEST_DUST";
    private static final String DISABLED_ID = "FORGE_TEST_DISABLED";
    private static final String UNREGISTERED_ID = "FORGE_TEST_UNREGISTERED";
    private static final int INPUT_SLOT = 19;

    private static World world;
    private static SlimefunItem dust;
    private static AContainer machine;
    private static AContainer dustMaker;

    @BeforeAll
    static void load() {
        ServerMock server = MockBukkit.mock();
        Slimefun plugin = MockBukkit.load(Slimefun.class);
        world = server.addSimpleWorld("forgery");

        ItemGroup itemGroup = new ItemGroup(new NamespacedKey(plugin, "forgery"), new ItemStack(Material.GUNPOWDER));
        dust = new SlimefunItem(itemGroup, new SlimefunItemStack(DUST_ID, Material.GUNPOWDER), RecipeType.NULL, new ItemStack[9]);
        dust.register(plugin);

        Slimefun.getItemCfg().setValue(DISABLED_ID + ".enabled", false);
        SlimefunItem disabled = new SlimefunItem(itemGroup, new SlimefunItemStack(DISABLED_ID, Material.GUNPOWDER), RecipeType.NULL, new ItemStack[9]);
        disabled.register(plugin);
        Assertions.assertTrue(disabled.isDisabled());

        machine = machine(plugin, "FORGE_TEST_MACHINE");
        dustMaker = machine(plugin, "FORGE_TEST_DUST_MAKER");
        dustMaker.registerRecipe(1, new ItemStack(Material.IRON_INGOT), dust.getItem());
    }

    @AfterAll
    static void unload() {
        MockBukkit.unmock();
    }

    private static ItemStack realDust(int amount) {
        ItemStack stack = dust.getItem().clone();
        stack.setAmount(amount);
        return stack;
    }

    private static ItemStack forgedDust(int amount) {
        ItemStack stack = new ItemStack(Material.GUNPOWDER, amount);
        ItemMeta meta = stack.getItemMeta();
        meta.setDisplayName(DUST_ID);
        stack.setItemMeta(meta);
        return stack;
    }

    /**
     * A gunpowder stack carrying {@code id} and named after the real item's id, as an anvil leaves it.
     */
    private static ItemStack namedWithForeignId(String id) {
        ItemStack stack = forgedDust(1);
        ItemMeta meta = stack.getItemMeta();
        Slimefun.getItemDataService().setItemData(meta, id);
        stack.setItemMeta(meta);
        return stack;
    }

    @Test
    @DisplayName("A stack with an unregistered or disabled id is not similar to an id-less stack of the same name")
    void foreignIdIsNotSimilarToIdlessStackOfTheSameName() {
        for (String id : new String[] { UNREGISTERED_ID, DISABLED_ID }) {
            ItemStack foreign = namedWithForeignId(id);
            Assertions.assertEquals(DUST_ID, foreign.getItemMeta().getDisplayName());

            Assertions.assertFalse(SlimefunUtils.isItemSimilar(foreign, forgedDust(1), true), id);
            Assertions.assertFalse(SlimefunUtils.isItemSimilar(forgedDust(1), foreign, true), id);
            Assertions.assertFalse(SlimefunUtils.isItemSimilar(ItemStackWrapper.wrap(foreign), ItemStackWrapper.wrap(forgedDust(1)), true, false), id);
            Assertions.assertFalse(SlimefunUtils.isItemSimilar(ItemStackWrapper.wrap(forgedDust(1)), ItemStackWrapper.wrap(foreign), true, false), id);
        }
    }

    @Test
    @DisplayName("The forged stack looks exactly like the template, so only the id tells them apart")
    void forgedStackCopiesTheTemplateMeta() {
        ItemMeta template = dust.getItem().getItemMeta();
        Assertions.assertEquals(DUST_ID, template.getDisplayName());
        Assertions.assertFalse(template.hasLore());
        Assertions.assertNull(SlimefunItem.getByItem(forgedDust(1)));
    }

    @Test
    @DisplayName("A renamed vanilla stack is not similar to the Slimefun template")
    void forgedIsNotSimilarToTemplate() {
        Assertions.assertFalse(SlimefunUtils.isItemSimilar(forgedDust(1), dust.getItem(), true));
        Assertions.assertFalse(SlimefunUtils.isItemSimilar(forgedDust(1), dust.getItem(), false));
    }

    @Test
    @DisplayName("A renamed vanilla stack is not similar to a wrapped real item (the cargo path)")
    void forgedIsNotSimilarToWrappedRealItem() {
        Assertions.assertFalse(SlimefunUtils.isItemSimilar(ItemStackWrapper.wrap(forgedDust(1)), ItemStackWrapper.wrap(realDust(1)), true, false));
        Assertions.assertFalse(SlimefunUtils.isItemSimilar(ItemStackWrapper.wrap(realDust(1)), ItemStackWrapper.wrap(forgedDust(1)), true, false));
    }

    @Test
    @DisplayName("A real Slimefun item is not similar to an id-less custom stack of the same name")
    void realIsNotSimilarToIdlessTemplate() {
        Assertions.assertFalse(SlimefunUtils.isItemSimilar(realDust(1), forgedDust(1), true));
    }

    @Test
    @DisplayName("Real items still match the template, by id, even when renamed")
    void realItemStillMatches() {
        Assertions.assertTrue(SlimefunUtils.isItemSimilar(realDust(1), dust.getItem(), true));
        Assertions.assertTrue(SlimefunUtils.isItemSimilar(ItemStackWrapper.wrap(realDust(1)), ItemStackWrapper.wrap(realDust(1)), true, false));

        ItemStack renamed = realDust(1);
        ItemMeta meta = renamed.getItemMeta();
        meta.setDisplayName("Bob");
        renamed.setItemMeta(meta);
        Assertions.assertTrue(SlimefunUtils.isItemSimilar(renamed, dust.getItem(), true));
    }

    @Test
    @DisplayName("Two id-less custom stacks with equal meta still match")
    void idlessStacksStillCompareByMeta() {
        ItemStack first = CustomItemStack.create(Material.LAVA_BUCKET, "&4SuperHot.exe", "", "&6Hello");
        ItemStack second = CustomItemStack.create(Material.LAVA_BUCKET, "&4SuperHot.exe", "", "&6Hello");
        ItemStack other = CustomItemStack.create(Material.LAVA_BUCKET, "&4Cold.exe", "", "&6Hello");

        Assertions.assertTrue(SlimefunUtils.isItemSimilar(first, second, true));
        Assertions.assertTrue(SlimefunUtils.isItemSimilar(ItemStackWrapper.wrap(first), ItemStackWrapper.wrap(second), true, false));
        Assertions.assertFalse(SlimefunUtils.isItemSimilar(first, other, true));
    }

    @Test
    @DisplayName("A machine recipe that takes the Slimefun item ignores the forged stack")
    void forgedStackDoesNotRunARecipe() {
        BlockMenu menu = menu();
        menu.replaceExistingItem(INPUT_SLOT, forgedDust(1));
        Assertions.assertNull(machine.findNextRecipe(menu));

        menu.replaceExistingItem(INPUT_SLOT, realDust(1));
        Assertions.assertNotNull(machine.findNextRecipe(menu));
    }

    @Test
    @DisplayName("A forged stack pushed into a menu never merges into the real item")
    void forgedStackDoesNotMergeIntoRealItem() {
        BlockMenu menu = menu();
        menu.replaceExistingItem(INPUT_SLOT, realDust(1));

        ItemStack leftover = menu.pushItem(forgedDust(5), INPUT_SLOT);

        Assertions.assertEquals(1, menu.getItemInSlot(INPUT_SLOT).getAmount());
        Assertions.assertNotNull(leftover);
        Assertions.assertEquals(5, leftover.getAmount());
    }

    @Test
    @DisplayName("A real stack pushed into a menu still merges into the real item")
    void realStackStillMerges() {
        BlockMenu menu = menu();
        menu.replaceExistingItem(INPUT_SLOT, realDust(1));

        Assertions.assertNull(menu.pushItem(realDust(5), INPUT_SLOT));
        Assertions.assertEquals(6, menu.getItemInSlot(INPUT_SLOT).getAmount());
        Assertions.assertSame(dust, SlimefunItem.getByItem(menu.getItemInSlot(INPUT_SLOT)));
    }

    @Test
    @DisplayName("Output does not fit onto a forged stack in the only output slot, and nothing is consumed")
    void realOutputDoesNotFitOntoForgedStack() {
        BlockMenu menu = menu();
        menu.replaceExistingItem(INPUT_SLOT, forgedDust(1));

        Assertions.assertTrue(ItemUtils.canStack(forgedDust(1), realDust(1)), "the plain stacking rule treats the forged stack as room");
        Assertions.assertFalse(menu.fits(realDust(1), INPUT_SLOT));
        Assertions.assertFalse(InventoryFit.fits(menu.toInventory(), realDust(1), INPUT_SLOT));
        Assertions.assertFalse(InventoryFit.fitAll(menu.toInventory(), new ItemStack[] { realDust(1), realDust(1) }, INPUT_SLOT));

        Assertions.assertEquals(1, menu.getItemInSlot(INPUT_SLOT).getAmount());
        Assertions.assertNull(SlimefunItem.getByItem(menu.getItemInSlot(INPUT_SLOT)));
    }

    @Test
    @DisplayName("A forged output does not fit onto a real stack either")
    void forgedOutputDoesNotFitOntoRealStack() {
        BlockMenu menu = menu();
        menu.replaceExistingItem(INPUT_SLOT, realDust(1));

        Assertions.assertFalse(menu.fits(forgedDust(1), INPUT_SLOT));
        Assertions.assertFalse(InventoryFit.fitAll(menu.toInventory(), new ItemStack[] { forgedDust(1), forgedDust(1) }, INPUT_SLOT));
    }

    @Test
    @DisplayName("Real output still fits onto the real item and into an empty slot")
    void realOutputStillFits() {
        BlockMenu menu = menu();
        menu.replaceExistingItem(INPUT_SLOT, realDust(1));

        Assertions.assertTrue(menu.fits(realDust(1), INPUT_SLOT));
        Assertions.assertTrue(InventoryFit.fitAll(menu.toInventory(), new ItemStack[] { realDust(1), realDust(1) }, INPUT_SLOT));
        Assertions.assertTrue(InventoryFit.fits(menu.toInventory(), forgedDust(1), INPUT_SLOT + 1));
    }

    @Test
    @DisplayName("Two id-less stacks with no meta are similar, one with meta and one without are not")
    void metaPresenceIsPartOfSimilarity() {
        Assertions.assertTrue(SlimefunUtils.isItemSimilar(new ItemStack(Material.GUNPOWDER), new ItemStack(Material.GUNPOWDER), true));
        Assertions.assertFalse(SlimefunUtils.isItemSimilar(new ItemStack(Material.GUNPOWDER), forgedDust(1), true));
        Assertions.assertFalse(SlimefunUtils.isItemSimilar(forgedDust(1), new ItemStack(Material.GUNPOWDER), true));
    }

    @Test
    @DisplayName("A machine whose output is the real item neither runs nor consumes its input when forged stacks fill the output slots")
    void machineKeepsItsInputWhenForgedStacksBlockTheOutput() {
        BlockMenu menu = menu(dustMaker);
        menu.replaceExistingItem(INPUT_SLOT, new ItemStack(Material.IRON_INGOT, 3));
        for (int slot : dustMaker.getOutputSlots()) {
            menu.replaceExistingItem(slot, forgedDust(1));
        }

        Assertions.assertNull(dustMaker.findNextRecipe(menu));

        Assertions.assertEquals(3, menu.getItemInSlot(INPUT_SLOT).getAmount());
        for (int slot : dustMaker.getOutputSlots()) {
            Assertions.assertEquals(1, menu.getItemInSlot(slot).getAmount());
            Assertions.assertNull(SlimefunItem.getByItem(menu.getItemInSlot(slot)));
        }
    }

    @Test
    @DisplayName("The same machine runs once a real output slot has room")
    void machineRunsWhenARealOutputSlotHasRoom() {
        BlockMenu menu = menu(dustMaker);
        menu.replaceExistingItem(INPUT_SLOT, new ItemStack(Material.IRON_INGOT, 3));
        int[] outputs = dustMaker.getOutputSlots();
        menu.replaceExistingItem(outputs[0], forgedDust(1));
        menu.replaceExistingItem(outputs[1], realDust(1));

        Assertions.assertNotNull(dustMaker.findNextRecipe(menu));
        Assertions.assertEquals(2, menu.getItemInSlot(INPUT_SLOT).getAmount());
    }

    private static BlockMenu menu() {
        return menu(machine);
    }

    private static BlockMenu menu(AContainer container) {
        return new BlockMenu(BlockMenuPreset.getPreset(container.getId()), new Location(world, 0, 64, 0));
    }

    private static AContainer machine(Slimefun plugin, String id) {
        ItemGroup itemGroup = new ItemGroup(new NamespacedKey(plugin, id.toLowerCase(Locale.ROOT)), new ItemStack(Material.IRON_BLOCK));
        AContainer container = new ForgeryProbeMachine(itemGroup, id);
        container.setCapacity(100).setEnergyConsumption(1).setProcessingSpeed(1);
        container.register(plugin);
        container.registerRecipe(1, dust.getItem(), new ItemStack(Material.IRON_INGOT));
        return container;
    }
}
