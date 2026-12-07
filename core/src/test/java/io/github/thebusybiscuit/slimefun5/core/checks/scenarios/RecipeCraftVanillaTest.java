package io.github.thebusybiscuit.slimefun5.core.checks.scenarios;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;
import java.util.logging.Handler;
import java.util.logging.LogRecord;

import org.bukkit.Material;
import org.bukkit.inventory.FurnaceRecipe;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.ShapedRecipe;
import org.bukkit.inventory.ShapelessRecipe;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;

import io.github.bakedlibs.dough.recipes.MinecraftRecipe;
import io.github.thebusybiscuit.slimefun5.api.items.ItemGroup;
import io.github.thebusybiscuit.slimefun5.api.items.SlimefunItem;
import io.github.thebusybiscuit.slimefun5.api.items.SlimefunItemStack;
import io.github.thebusybiscuit.slimefun5.api.recipes.RecipeType;
import io.github.thebusybiscuit.slimefun5.core.checks.Check;
import io.github.thebusybiscuit.slimefun5.core.checks.CheckContext;
import io.github.thebusybiscuit.slimefun5.core.checks.CheckRunner;
import io.github.thebusybiscuit.slimefun5.core.checks.CheckStep;
import io.github.thebusybiscuit.slimefun5.core.checks.Findings;
import io.github.thebusybiscuit.slimefun5.core.checks.Stage;
import io.github.thebusybiscuit.slimefun5.core.checks.sandbox.Sandbox;
import io.github.thebusybiscuit.slimefun5.implementation.Slimefun;
import io.github.thebusybiscuit.slimefun5.implementation.listeners.crafting.CraftingTableListener;
import io.github.thebusybiscuit.slimefun5.libraries.keys.NamespacedKey;

/**
 * @implNote The check is harness-only, so it runs here wrapped as a live-safe check, as in
 *           {@link RecipeCraftTypesTest}. A unit test server starts with no listeners and no recipes, so the
 *           crafting table's listener and every server recipe are registered here.
 */
class RecipeCraftVanillaTest {

    private ServerMock server;
    private ItemGroup itemGroup;
    private final List<String> logged = new ArrayList<>();
    private final Handler logCapture = new Handler() {

        @Override
        public void publish(LogRecord record) {
            logged.add(record.getMessage());
        }

        @Override
        public void flush() {}

        @Override
        public void close() {}
    };

    @BeforeEach
    void setUp() {
        server = MockBukkit.mock();
        MockBukkit.load(Slimefun.class);
        Slimefun.getRegistry().getEnabledSlimefunItems().clear();
        Slimefun.logger().addHandler(logCapture);
        itemGroup = new ItemGroup(new NamespacedKey(Slimefun.instance(), "recipe_craft_vanilla"), new ItemStack(Material.STONE));
        new CraftingTableListener(Slimefun.instance());
    }

    @AfterEach
    void tearDown() {
        Slimefun.logger().removeHandler(logCapture);
        Sandbox.closeOpen();
        MockBukkit.unmock();
    }

    @Test
    void aRegisteredShapedRecipePasses() {
        server.addRecipe(sticksRecipe());
        item("SHAPED_STICKS", new RecipeType(MinecraftRecipe.SHAPED_CRAFTING), grid(new ItemStack(Material.OAK_PLANKS), null, null, new ItemStack(Material.OAK_PLANKS)), new ItemStack(Material.STICK, 4));

        assertCraftedWithoutFindings();
    }

    @Test
    void aShapedRecipeLaidOutElsewhereOrMirroredPasses() {
        ShapedRecipe torch = new ShapedRecipe(bukkitKey("vanilla_torch"), new ItemStack(Material.TORCH, 4));
        torch.shape("C ", "SS");
        torch.setIngredient('C', Material.COAL);
        torch.setIngredient('S', Material.STICK);
        server.addRecipe(torch);
        item("MIRRORED_TORCH", new RecipeType(MinecraftRecipe.SHAPED_CRAFTING), grid(null, null, null, null, null, new ItemStack(Material.COAL), null, new ItemStack(Material.STICK), new ItemStack(Material.STICK)), new ItemStack(Material.TORCH, 4));

        assertCraftedWithoutFindings();
    }

    @Test
    void aRegisteredShapelessRecipePasses() {
        ShapelessRecipe coarseDirt = new ShapelessRecipe(bukkitKey("vanilla_coarse_dirt"), new ItemStack(Material.COARSE_DIRT, 2));
        coarseDirt.addIngredient(Material.DIRT);
        coarseDirt.addIngredient(Material.GRAVEL);
        server.addRecipe(coarseDirt);
        item("SHAPELESS_DIRT", new RecipeType(MinecraftRecipe.SHAPELESS_CRAFTING), grid(null, null, new ItemStack(Material.GRAVEL), null, null, null, new ItemStack(Material.DIRT)), new ItemStack(Material.COARSE_DIRT, 2));

        assertCraftedWithoutFindings();
    }

    @Test
    void aRegisteredFurnaceRecipePasses() {
        server.addRecipe(new FurnaceRecipe(bukkitKey("vanilla_glass"), new ItemStack(Material.GLASS), Material.SAND, 0.1F, 200));
        item("FURNACE_GLASS", new RecipeType(MinecraftRecipe.FURNACE), grid(null, null, null, null, new ItemStack(Material.SAND)), new ItemStack(Material.GLASS));

        assertCraftedWithoutFindings();
    }

    @Test
    void aMissingServerRecipeIsReported() {
        server.addRecipe(sticksRecipe());
        item("MISSING_DIRT", new RecipeType(MinecraftRecipe.SHAPED_CRAFTING), grid(new ItemStack(Material.DIAMOND), new ItemStack(Material.DIAMOND)), new ItemStack(Material.DIRT, 3));
        item("MISSING_GLASS", new RecipeType(MinecraftRecipe.FURNACE), grid(null, null, null, null, new ItemStack(Material.SAND)), new ItemStack(Material.GLASS));

        Findings findings = run();

        Assertions.assertEquals(List.of("[check:recipe-craft] MISSING_DIRT via minecraft:shaped: no server recipe yields 3 DIRT from its declared ingredients", "[check:recipe-craft] MISSING_GLASS via minecraft:furnace: no server recipe yields 1 GLASS from its declared ingredients"), findings.lines());
        Assertions.assertTrue(summary().startsWith("Recipes crafted through their real type: 0 crafted,"), summary());
    }

    @Test
    void aRecipeTheCraftingTableRefusesIsReported() {
        server.addRecipe(sticksRecipe());
        SlimefunItem planks = new SlimefunItem(itemGroup, new SlimefunItemStack("SLIMEFUN_PLANKS", Material.OAK_PLANKS), RecipeType.NULL, new ItemStack[9]);
        planks.register(Slimefun.instance());
        item("REFUSED_STICKS", new RecipeType(MinecraftRecipe.SHAPED_CRAFTING), grid(planks.getItem().clone(), null, null, new ItemStack(Material.OAK_PLANKS)), new ItemStack(Material.STICK, 4));

        Findings findings = run();

        Assertions.assertEquals(Collections.singletonList("[check:recipe-craft] REFUSED_STICKS via minecraft:shaped: the crafting table refuses it, leaving nothing"), findings.lines());
        Assertions.assertTrue(summary().startsWith("Recipes crafted through their real type: 0 crafted,"), summary());
    }

    @Test
    void aVanillaTypeThisCheckDoesNotReadIsCountedAsAFinding() {
        RecipeType stonecutting = new RecipeType(NamespacedKey.minecraft("stonecutting"), new ItemStack(Material.STONECUTTER));
        item("CUT_ONE", stonecutting, grid(new ItemStack(Material.STONE)), new ItemStack(Material.STONE_BRICKS));
        item("CUT_TWO", stonecutting, grid(new ItemStack(Material.STONE)), new ItemStack(Material.STONE_SLAB, 2));

        Findings findings = run();

        Assertions.assertEquals(Collections.singletonList("[check:recipe-craft] minecraft:stonecutting: 2 items use this type, whose server recipes this check does not read"), findings.lines());
    }

    @Test
    void belowOneThirteenAWildcardDurabilityMatchesAnyDurability() {
        ItemStack wornSword = swordOf(1);

        Assertions.assertTrue(VanillaRecipes.isSameIngredient(wornSword, swordOf(32767), true));
        Assertions.assertTrue(VanillaRecipes.isSameIngredient(wornSword, swordOf(-1), true));
        Assertions.assertTrue(VanillaRecipes.isSameIngredient(swordOf(32767), wornSword, true));
        Assertions.assertTrue(VanillaRecipes.isSameIngredient(wornSword, swordOf(1), true));
        Assertions.assertFalse(VanillaRecipes.isSameIngredient(wornSword, swordOf(2), true));
        Assertions.assertTrue(VanillaRecipes.isSameIngredient(wornSword, swordOf(2), false));
        Assertions.assertFalse(VanillaRecipes.isSameIngredient(wornSword, new ItemStack(Material.STONE), false));
    }

    /** A sword reading as a legacy stack does: this API clamps a damage the sword cannot take, such as 32767. */
    private static ItemStack swordOf(int durability) {
        return new ItemStack(Material.IRON_SWORD) {

            @Override
            public short getDurability() {
                return (short) durability;
            }
        };
    }

    private void assertCraftedWithoutFindings() {
        Findings findings = run();

        Assertions.assertEquals(0, findings.count(), () -> findings.lines().toString());
        Assertions.assertTrue(summary().startsWith("Recipes crafted through their real type: 1 crafted, 0 problem(s);"), summary());
    }

    private static ShapedRecipe sticksRecipe() {
        ShapedRecipe sticks = new ShapedRecipe(bukkitKey("vanilla_sticks"), new ItemStack(Material.STICK, 4));
        sticks.shape("P", "P");
        sticks.setIngredient('P', Material.OAK_PLANKS);
        return sticks;
    }

    private static org.bukkit.NamespacedKey bukkitKey(String name) {
        return new org.bukkit.NamespacedKey(Slimefun.instance(), name);
    }

    private static ItemStack[] grid(ItemStack... cells) {
        ItemStack[] grid = new ItemStack[9];
        System.arraycopy(cells, 0, grid, 0, cells.length);
        return grid;
    }

    private Findings run() {
        Findings findings = new Findings(line -> {});
        CheckContext context = new CheckContext(findings, Stage.MAX, true);
        new CheckRunner(Collections.singletonList(liveSafe(new RecipeCraftCheck()))).runBlocking(Stage.MAX, context, ticks -> server.getScheduler().performTicks(ticks));
        return findings;
    }

    private String summary() {
        for (String line : logged) {
            if (line != null && line.startsWith("Recipes crafted through their real type: ")) {
                return line;
            }
        }
        return "no summary in " + logged;
    }

    private static Check liveSafe(Check check) {
        return new Check() {

            @Override
            public String name() {
                return check.name();
            }

            @Override
            public Stage stage() {
                return check.stage();
            }

            @Override
            public Iterator<CheckStep> steps(CheckContext context) throws Exception {
                return check.steps(context);
            }
        };
    }

    private SlimefunItem item(String id, RecipeType type, ItemStack[] recipe, ItemStack output) {
        SlimefunItem item = new SlimefunItem(itemGroup, new SlimefunItemStack(id, Material.PAPER), type, recipe, output);
        item.register(Slimefun.instance());
        return item;
    }
}
