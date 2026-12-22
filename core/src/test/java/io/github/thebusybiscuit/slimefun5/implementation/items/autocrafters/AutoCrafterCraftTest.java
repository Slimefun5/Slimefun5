package io.github.thebusybiscuit.slimefun5.implementation.items.autocrafters;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.function.Predicate;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.EnchantmentStorageMeta;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockito.Mockito;

import io.github.thebusybiscuit.slimefun5.api.items.ItemGroup;
import io.github.thebusybiscuit.slimefun5.api.items.SlimefunItem;
import io.github.thebusybiscuit.slimefun5.api.items.SlimefunItemStack;
import io.github.thebusybiscuit.slimefun5.api.recipes.RecipeType;
import io.github.thebusybiscuit.slimefun5.implementation.Slimefun;
import io.github.thebusybiscuit.slimefun5.implementation.tasks.AsyncRecipeChoiceTask;
import io.github.thebusybiscuit.slimefun5.libraries.keys.NamespacedKey;

import me.mrCookieSlime.CSCoreLibPlugin.general.Inventory.ChestMenu;

class AutoCrafterCraftTest {

    private EnhancedAutoCrafter crafter;
    private Inventory chest;

    @BeforeEach
    void setUp() {
        MockBukkit.mock();
        MockBukkit.load(Slimefun.class);
        ItemGroup itemGroup = new ItemGroup(new NamespacedKey(Slimefun.instance(), "auto_crafter_craft"), new ItemStack(Material.STONE));
        crafter = new EnhancedAutoCrafter(itemGroup, new SlimefunItemStack("TEST_AUTO_CRAFTER", Material.PLAYER_HEAD), RecipeType.NULL, new ItemStack[9]);
        chest = Bukkit.createInventory(null, 9);
    }

    @AfterEach
    void tearDown() {
        MockBukkit.unmock();
    }

    @Test
    void resultsThatDoNotStackAreCraftedOnlyWithRoomForAll() {
        chest.setItem(0, new ItemStack(Material.SUGAR));
        fillFrom(2);

        Assertions.assertFalse(crafter.craft(chest, recipe(new ItemStack(Material.POTION, 4), Material.SUGAR)), this::shown);

        assertInside(1, Material.SUGAR);
        assertInside(0, Material.POTION);

        for (int slot = 2; slot < 4; slot++) {
            chest.setItem(slot, null);
        }

        Assertions.assertTrue(crafter.craft(chest, recipe(new ItemStack(Material.POTION, 4), Material.SUGAR)), this::shown);

        assertInside(0, Material.SUGAR);
        assertInside(4, Material.POTION);
    }

    @Test
    void emptiedContainersNeedRoomToo() {
        chest.setItem(0, new ItemStack(Material.HONEY_BOTTLE, 2));
        fillFrom(2);

        Assertions.assertFalse(crafter.craft(chest, recipe(new ItemStack(Material.DIAMOND), Material.HONEY_BOTTLE)), this::shown);

        assertInside(2, Material.HONEY_BOTTLE);
        assertInside(0, Material.DIAMOND);
    }

    @Test
    void theRoomTheIngredientsLeaveIsUsed() {
        chest.setItem(0, new ItemStack(Material.MILK_BUCKET));
        chest.setItem(1, new ItemStack(Material.MILK_BUCKET));
        fillFrom(3);

        Assertions.assertTrue(crafter.craft(chest, recipe(new ItemStack(Material.DIAMOND), Material.MILK_BUCKET, Material.MILK_BUCKET)), this::shown);

        assertInside(1, Material.DIAMOND);
        assertInside(2, Material.BUCKET);
    }

    @Test
    void theLastIngredientIsTakenWhereAStackIsNoLiveMirror() {
        chest.setItem(0, new ItemStack(Material.SUGAR));

        Assertions.assertTrue(crafter.craft(legacyMirror(), recipe(new ItemStack(Material.DIAMOND), Material.SUGAR)), this::shown);

        assertInside(0, Material.SUGAR);
        assertInside(1, Material.DIAMOND);
    }

    @Test
    void anotherEnchantedBookIsNoIngredientOfARecipeThatNamesOne() {
        ItemGroup itemGroup = new ItemGroup(new NamespacedKey(Slimefun.instance(), "auto_crafter_books"), new ItemStack(Material.STONE));
        ItemStack[] recipe = {book(Enchantment.UNBREAKING, 3), null, null, null, null, null, null, null, null};
        SlimefunItem item = new SlimefunItem(itemGroup, new SlimefunItemStack("BOUND_CORE", Material.DIAMOND), RecipeType.MAGIC_WORKBENCH, recipe);
        item.register(Slimefun.instance());
        AbstractRecipe bookRecipe = AbstractRecipe.of(item, RecipeType.MAGIC_WORKBENCH);

        chest.setItem(0, book(Enchantment.MENDING, 1));
        Assertions.assertFalse(crafter.craft(chest, bookRecipe), this::shown);

        chest.setItem(0, book(Enchantment.UNBREAKING, 3));
        Assertions.assertTrue(crafter.craft(chest, bookRecipe), this::shown);
    }

    private static ItemStack book(Enchantment enchantment, int level) {
        ItemStack book = new ItemStack(Material.ENCHANTED_BOOK);
        EnchantmentStorageMeta meta = (EnchantmentStorageMeta) book.getItemMeta();
        meta.addStoredEnchant(enchantment, level, true);
        book.setItemMeta(meta);
        return book;
    }

    /** Hands out copies, as emptying a stack handed out on 1.8 to 1.10 does not empty its slot. */
    private Inventory legacyMirror() {
        Inventory mirror = Mockito.mock(Inventory.class, call -> call.getMethod().invoke(chest, call.getRawArguments()));
        Mockito.doAnswer(call -> copy(chest.getItem(call.getArgument(0)))).when(mirror).getItem(Mockito.anyInt());
        Mockito.doAnswer(call -> Arrays.stream(chest.getContents()).map(AutoCrafterCraftTest::copy).toArray(ItemStack[]::new)).when(mirror).getContents();
        return mirror;
    }

    private static ItemStack copy(ItemStack item) {
        return item == null ? null : item.clone();
    }

    private static AbstractRecipe recipe(ItemStack result, Material... ingredients) {
        List<Predicate<ItemStack>> predicates = Arrays.stream(ingredients).<Predicate<ItemStack>> map(type -> stack -> stack.getType() == type).toList();

        return new AbstractRecipe(Collections.unmodifiableList(predicates), result) {

            @Override
            public void show(ChestMenu menu, AsyncRecipeChoiceTask task) {}
        };
    }

    private void fillFrom(int firstSlot) {
        for (int slot = firstSlot; slot < chest.getSize(); slot++) {
            chest.setItem(slot, new ItemStack(Material.STONE, 64));
        }
    }

    private void assertInside(int expected, Material material) {
        int inside = Arrays.stream(chest.getContents()).filter(item -> item != null && item.getType() == material).mapToInt(ItemStack::getAmount).sum();
        Assertions.assertEquals(expected, inside, this::shown);
    }

    private String shown() {
        return Arrays.toString(chest.getContents());
    }
}
