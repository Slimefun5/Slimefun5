package io.github.thebusybiscuit.slimefun5.core.machines;

import java.util.Arrays;
import java.util.Collections;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;

import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;
import org.mockbukkit.mockbukkit.entity.PlayerMock;
import org.mockito.Mockito;

import com.cryptomorin.xseries.XMaterial;

import io.github.thebusybiscuit.slimefun5.api.items.ItemGroup;
import io.github.thebusybiscuit.slimefun5.api.items.SlimefunItem;
import io.github.thebusybiscuit.slimefun5.api.items.SlimefunItemStack;
import io.github.thebusybiscuit.slimefun5.api.player.PlayerProfile;
import io.github.thebusybiscuit.slimefun5.api.recipes.RecipeType;
import io.github.thebusybiscuit.slimefun5.core.guide.GuideHistory;
import io.github.thebusybiscuit.slimefun5.core.guide.SlimefunGuideImplementation;
import io.github.thebusybiscuit.slimefun5.core.guide.SlimefunGuideMode;
import io.github.thebusybiscuit.slimefun5.implementation.Slimefun;
import io.github.thebusybiscuit.slimefun5.implementation.setup.SlimefunItemSetup;
import io.github.thebusybiscuit.slimefun5.libraries.keys.NamespacedKey;
import io.github.thebusybiscuit.slimefun5.utils.compatibility.StandIns;

class UncraftableItemsTest {

    private static ServerMock server;
    private static Slimefun plugin;

    @BeforeAll
    static void setUp() {
        server = MockBukkit.mock();
        plugin = MockBukkit.load(Slimefun.class);
        SlimefunItemSetup.setup(plugin);
    }

    @AfterAll
    static void tearDown() {
        MockBukkit.unmock();
    }

    @Test
    void aCraftedItemWhoseRecipeHoldsAStandInIsUncraftable() {
        SlimefunItem standIn = item("UNCRAFTABLE_STAND_IN", RecipeType.ENHANCED_CRAFTING_TABLE, StandIns.of(XMaterial.SWEET_BERRIES, 1), new ItemStack(Material.PAPER));
        SlimefunItem real = item("UNCRAFTABLE_REAL", RecipeType.ENHANCED_CRAFTING_TABLE, new ItemStack(Material.PAPER), new ItemStack(Material.PAPER));

        Assertions.assertEquals(Collections.singleton(standIn), UncraftableItems.find(Arrays.asList(standIn, real)));
    }

    @Test
    void anItemObtainedInTheWorldIsNotAffected() {
        SlimefunItem drop = item("UNCRAFTABLE_MOB_DROP", RecipeType.MOB_DROP, StandIns.of(XMaterial.SWEET_BERRIES, 1));
        SlimefunItem built = item("UNCRAFTABLE_MULTIBLOCK", RecipeType.MULTIBLOCK, StandIns.of(XMaterial.BLACKSTONE, 1));
        SlimefunItem panned = item("UNCRAFTABLE_GOLD_PAN", RecipeType.GOLD_PAN, StandIns.of(XMaterial.SWEET_BERRIES, 1));

        Assertions.assertTrue(UncraftableItems.find(Arrays.asList(drop, built, panned)).isEmpty());
    }

    @Test
    void anItemMadeFromAnUncraftableItemIsUncraftableToo() {
        SlimefunItem first = item("UNCRAFTABLE_FIRST", RecipeType.FREEZER, StandIns.of(XMaterial.BLUE_ICE, 1));
        SlimefunItem second = item("UNCRAFTABLE_SECOND", RecipeType.ENHANCED_CRAFTING_TABLE, new ItemStack(Material.IRON_INGOT), first.getItem());
        SlimefunItem third = item("UNCRAFTABLE_THIRD", RecipeType.MAGIC_WORKBENCH, second.getItem());
        SlimefunItem unrelated = item("UNCRAFTABLE_UNRELATED", RecipeType.MAGIC_WORKBENCH, new ItemStack(Material.IRON_INGOT));

        Set<SlimefunItem> uncraftable = UncraftableItems.find(Arrays.asList(third, unrelated, second, first));

        Assertions.assertEquals(new TreeSet<>(Arrays.asList("UNCRAFTABLE_FIRST", "UNCRAFTABLE_SECOND", "UNCRAFTABLE_THIRD")), ids(uncraftable));
    }

    @Test
    void anItemMadeFromAWorldItemStaysCraftable() {
        SlimefunItem drop = item("UNCRAFTABLE_WORLD_INGREDIENT", RecipeType.MOB_DROP, StandIns.of(XMaterial.SWEET_BERRIES, 1));
        SlimefunItem made = item("UNCRAFTABLE_FROM_WORLD", RecipeType.ENHANCED_CRAFTING_TABLE, drop.getItem());

        Assertions.assertTrue(UncraftableItems.find(Arrays.asList(drop, made)).isEmpty());
    }

    @Test
    void anUncraftableItemIsHiddenFromTheGuideAndANormalOneIsNot() {
        SlimefunItem standIn = registered("HIDDEN_STAND_IN", StandIns.of(XMaterial.SWEET_BERRIES, 1));
        SlimefunItem real = registered("SHOWN_REAL", new ItemStack(Material.PAPER));

        Set<SlimefunItem> hidden = UncraftableItems.hideFromGuide(Arrays.asList(standIn, real));

        Assertions.assertEquals(Collections.singleton(standIn), hidden);
        Assertions.assertTrue(standIn.isHidden());
        Assertions.assertFalse(standIn.getItemGroup().getItems().contains(standIn));
        Assertions.assertFalse(real.isHidden());
        Assertions.assertTrue(real.getItemGroup().getItems().contains(real));
        Assertions.assertFalse(Slimefun.getItemCfg().getBoolean("HIDDEN_STAND_IN.hide-in-guide"));
    }

    @Test
    void aHiddenItemIsNoIngredientLinkInTheGuide() {
        SlimefunItem hidden = registered("HIDDEN_INGREDIENT", new ItemStack(Material.PAPER));
        SlimefunItem shown = registered("SHOWN_INGREDIENT", new ItemStack(Material.PAPER));
        hidden.setHidden(true);

        PlayerMock player = server.addPlayer();
        GuideHistory history = Mockito.mock(GuideHistory.class);
        PlayerProfile profile = Mockito.mock(PlayerProfile.class);
        Mockito.when(profile.getPlayer()).thenReturn(player);
        Mockito.when(profile.getGuideHistory()).thenReturn(history);
        SlimefunGuideImplementation guide = Slimefun.getRegistry().getSlimefunGuide(SlimefunGuideMode.SURVIVAL_MODE);

        guide.displayItem(profile, hidden.getItem(), 0, true);
        Mockito.verify(history, Mockito.never()).add(hidden);

        guide.displayItem(profile, shown.getItem(), 0, true);
        Mockito.verify(history).add(shown);
    }

    /**
     * The catalogue on the mock server's version, with every Slimefun item registered: what the pass hides there.
     */
    @Test
    void theCatalogueHidesNothingTheMockVersionCanMake() {
        Set<String> uncraftable = ids(UncraftableItems.find(Slimefun.getRegistry().getEnabledSlimefunItems()));
        System.out.println("Uncraftable on the mock version: " + uncraftable.size() + " " + uncraftable);

        for (String id : uncraftable) {
            SlimefunItem item = SlimefunItem.getById(id);
            boolean holdsStandIn = !VersionItemForms.exists(item.getRecipe());
            boolean holdsUncraftable = Arrays.stream(item.getRecipe())
                    .map(SlimefunItem::getByItem)
                    .anyMatch(ingredient -> ingredient != null && uncraftable.contains(ingredient.getId()));

            Assertions.assertTrue(holdsStandIn || holdsUncraftable, id + " was hidden with a recipe that runs");
        }
    }

    private static Set<String> ids(Set<SlimefunItem> items) {
        return items.stream().map(SlimefunItem::getId).collect(Collectors.toCollection(TreeSet::new));
    }

    private static SlimefunItem registered(String id, ItemStack ingredient) {
        SlimefunItem item = item(id, RecipeType.ENHANCED_CRAFTING_TABLE, ingredient);
        item.load();
        return item;
    }

    private static SlimefunItem item(String id, RecipeType recipeType, ItemStack... ingredients) {
        ItemStack[] recipe = Arrays.copyOf(ingredients, 9);
        ItemGroup group = new ItemGroup(new NamespacedKey(plugin, id.toLowerCase(Locale.ROOT)), new ItemStack(Material.IRON_BLOCK));
        SlimefunItem item = new SlimefunItem(group, new SlimefunItemStack(id, Material.IRON_BLOCK), recipeType, recipe);
        item.register(plugin);
        return item;
    }
}
