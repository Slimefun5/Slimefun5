package io.github.thebusybiscuit.slimefun5.core.checks.sandbox;

import java.util.ArrayList;
import java.util.List;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.inventory.PrepareItemCraftEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.ShapedRecipe;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;

import io.github.thebusybiscuit.slimefun5.api.items.ItemGroup;
import io.github.thebusybiscuit.slimefun5.api.items.SlimefunItem;
import io.github.thebusybiscuit.slimefun5.api.items.SlimefunItemStack;
import io.github.thebusybiscuit.slimefun5.api.recipes.RecipeType;
import io.github.thebusybiscuit.slimefun5.implementation.Slimefun;
import io.github.thebusybiscuit.slimefun5.implementation.listeners.crafting.CraftingTableListener;
import io.github.thebusybiscuit.slimefun5.libraries.keys.NamespacedKey;

class SandboxCraftingViewTest {

    private Slimefun plugin;
    private ShapedRecipe sticks;

    @BeforeEach
    void setUp() {
        MockBukkit.mock();
        plugin = MockBukkit.load(Slimefun.class);
        sticks = new ShapedRecipe(new org.bukkit.NamespacedKey(plugin, "sandbox_sticks"), new ItemStack(Material.STICK, 4));
        sticks.shape("P", "P");
        sticks.setIngredient('P', Material.OAK_PLANKS);
    }

    @AfterEach
    void tearDown() {
        Sandbox.closeOpen();
        MockBukkit.unmock();
    }

    @Test
    void aVanillaCraftKeepsItsResult() {
        try (Sandbox sandbox = Sandbox.open(true)) {
            new CraftingTableListener(plugin);
            SandboxPlayer crafter = sandbox.join("crafter", "en_us");

            ItemStack result = crafter.prepareCraft(planksMatrix(new ItemStack(Material.OAK_PLANKS)), sticks);

            Assertions.assertEquals(new ItemStack(Material.STICK, 4), result);
            Assertions.assertFalse(crafter.hasWindowOpen(), "the crafting table is closed again");
            Assertions.assertEquals(List.of(), sandbox.gaps().recorded());
        }
    }

    @Test
    void aSlimefunIngredientInAVanillaRecipeIsRefused() {
        try (Sandbox sandbox = Sandbox.open(true)) {
            new CraftingTableListener(plugin);
            ItemGroup group = new ItemGroup(new NamespacedKey(plugin, "sandbox_crafting"), new ItemStack(Material.EMERALD));
            SlimefunItem planks = new SlimefunItem(group, new SlimefunItemStack("SANDBOX_CRAFTING_PLANKS", Material.OAK_PLANKS), RecipeType.NULL, new ItemStack[9]);
            planks.register(plugin);
            SandboxPlayer crafter = sandbox.join("crafter", "en_us");

            ItemStack result = crafter.prepareCraft(planksMatrix(planks.getItem().clone()), sticks);

            Assertions.assertNull(result);
            Assertions.assertEquals(List.of(), sandbox.gaps().recorded());
        }
    }

    @Test
    void listenersSeeTheMatrixAndRecipe() {
        try (Sandbox sandbox = Sandbox.open(true)) {
            SandboxPlayer crafter = sandbox.join("crafter", "en_us");
            List<PrepareItemCraftEvent> seen = new ArrayList<>();
            List<ItemStack[]> matrices = new ArrayList<>();
            Bukkit.getPluginManager().registerEvent(PrepareItemCraftEvent.class, new Listener() {}, EventPriority.MONITOR, (listener, event) -> {
                PrepareItemCraftEvent craft = (PrepareItemCraftEvent) event;
                seen.add(craft);
                matrices.add(craft.getInventory().getMatrix());
            }, plugin);
            ItemStack[] matrix = planksMatrix(new ItemStack(Material.OAK_PLANKS));

            crafter.prepareCraft(matrix, sticks);

            Assertions.assertEquals(1, seen.size(), "the craft is prepared once");
            PrepareItemCraftEvent event = seen.get(0);
            Assertions.assertSame(sticks, event.getRecipe());
            Assertions.assertSame(sticks, event.getInventory().getRecipe());
            Assertions.assertEquals(InventoryType.WORKBENCH, event.getInventory().getType());
            Assertions.assertEquals(InventoryType.WORKBENCH, event.getView().getType());
            Assertions.assertSame(crafter.player(), event.getView().getPlayer());
            Assertions.assertArrayEquals(matrix, matrices.get(0));
            Assertions.assertFalse(event.isRepair());
        }
    }

    private static ItemStack[] planksMatrix(ItemStack top) {
        ItemStack[] matrix = new ItemStack[9];
        matrix[0] = top;
        matrix[3] = new ItemStack(Material.OAK_PLANKS);
        return matrix;
    }
}
