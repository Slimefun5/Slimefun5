package io.github.thebusybiscuit.slimefun5.core.checks.scenarios;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumMap;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.logging.Handler;
import java.util.logging.LogRecord;

import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;

import com.cryptomorin.xseries.XMaterial;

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
import io.github.thebusybiscuit.slimefun5.core.multiblocks.MultiBlockMachine;
import io.github.thebusybiscuit.slimefun5.implementation.Slimefun;
import io.github.thebusybiscuit.slimefun5.libraries.keys.NamespacedKey;
import io.github.thebusybiscuit.slimefun5.utils.compatibility.StandIns;

import me.mrCookieSlime.Slimefun.Objects.SlimefunItem.abstractItems.AContainer;
import me.mrCookieSlime.Slimefun.Objects.SlimefunItem.abstractItems.MachineRecipe;
import me.mrCookieSlime.Slimefun.api.inventory.BlockMenuPreset;
import me.mrCookieSlime.Slimefun.api.item_transport.ItemTransportFlow;

/**
 * @implNote The check is harness-only, so it runs here wrapped as a live-safe check, as in
 *           {@link MachineClockCheckTest}.
 */
class RecipeCraftTypesTest {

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
        Slimefun.getRegistry().getMenuPresets().clear();
        Slimefun.getCfg().setValue("URID.enable-tickers", true);
        Slimefun.getRegistry().getEnabledSlimefunItems().clear();
        Slimefun.logger().addHandler(logCapture);
        itemGroup = new ItemGroup(new NamespacedKey(Slimefun.instance(), "recipe_craft_types"), new ItemStack(Material.STONE));
    }

    @AfterEach
    void tearDown() {
        Slimefun.logger().removeHandler(logCapture);
        Sandbox.closeOpen();
        MockBukkit.unmock();
    }

    @Test
    void everyItemIsRoutedOnce() {
        List<SlimefunItem> items = new ArrayList<>();
        items.add(item("ROUTE_WORLD", worldType("route_world")));
        items.add(item("ROUTE_VANILLA", new RecipeType(MinecraftRecipe.SHAPED_CRAFTING)));
        items.add(item("ROUTE_ALTAR", RecipeType.ANCIENT_ALTAR));
        items.add(item("ROUTE_UNCRAFTED", displayType("route_uncrafted")));
        items.add(item("ROUTE_UNREGISTERED", machineType("route_unregistered", "GHOST_MACHINE")));
        items.add(item("ROUTE_DISABLED", machineType("route_disabled", disabledMachine("OFF_MACHINE"))));
        items.add(item("ROUTE_MULTIBLOCK", machineType("route_multiblock", multiBlock("TEST_MULTIBLOCK"))));
        items.add(item("ROUTE_MACHINE", machineType("route_machine", container("TEST_CONTAINER"))));
        items.add(item("ROUTE_MENU", machineType("route_menu", menuMachine("MENU_MACHINE"))));
        items.add(item("ROUTE_OUTSIDE", machineType("route_outside", plainMachine("PLAIN_MACHINE"))));
        items.add(item("ROUTE_NOT_ON_VERSION", machineType("route_not_on_version", "GHOST_MACHINE"), standInRecipe(), null));

        Map<RecipeTypeRoute, Map<RecipeType, List<SlimefunItem>>> routes = RecipeCraftCheck.route(items);

        Map<RecipeTypeRoute, String> expected = new EnumMap<>(RecipeTypeRoute.class);
        expected.put(RecipeTypeRoute.WORLD, "ROUTE_WORLD");
        expected.put(RecipeTypeRoute.VANILLA, "ROUTE_VANILLA");
        expected.put(RecipeTypeRoute.ALTAR, "ROUTE_ALTAR");
        expected.put(RecipeTypeRoute.UNCRAFTED, "ROUTE_UNCRAFTED");
        expected.put(RecipeTypeRoute.UNREGISTERED_MACHINE, "ROUTE_UNREGISTERED");
        expected.put(RecipeTypeRoute.DISABLED_MACHINE, "ROUTE_DISABLED");
        expected.put(RecipeTypeRoute.MULTIBLOCK, "ROUTE_MULTIBLOCK");
        expected.put(RecipeTypeRoute.MACHINE_RECIPES, "ROUTE_MACHINE");
        expected.put(RecipeTypeRoute.MENU, "ROUTE_MENU");
        expected.put(RecipeTypeRoute.OUTSIDE, "ROUTE_OUTSIDE");
        expected.put(RecipeTypeRoute.NOT_ON_THIS_VERSION, "ROUTE_NOT_ON_VERSION");
        Assertions.assertEquals(expected.keySet(), routes.keySet());
        int routed = 0;
        for (Map.Entry<RecipeTypeRoute, String> route : expected.entrySet()) {
            List<String> ids = idsIn(routes.get(route.getKey()));
            Assertions.assertEquals(Collections.singletonList(route.getValue()), ids, route.getKey().name());
            routed += ids.size();
        }
        Assertions.assertEquals(items.size(), routed);
    }

    @Test
    void theRouteCountsAddUpToEveryEnabledItem() {
        item("SUM_WORLD", worldType("sum_world"));
        item("SUM_VANILLA", new RecipeType(MinecraftRecipe.SHAPED_CRAFTING));
        item("SUM_ALTAR", RecipeType.ANCIENT_ALTAR);
        item("SUM_UNCRAFTED", displayType("sum_uncrafted"));
        item("SUM_UNREGISTERED", machineType("sum_unregistered", "GHOST_MACHINE"));
        item("SUM_DISABLED", machineType("sum_disabled", disabledMachine("OFF_MACHINE")));
        item("SUM_MULTIBLOCK", machineType("sum_multiblock", multiBlock("TEST_MULTIBLOCK")));
        item("SUM_MACHINE", machineType("sum_machine", container("TEST_CONTAINER")));
        item("SUM_MENU", machineType("sum_menu", menuMachine("MENU_MACHINE")));
        item("SUM_OUTSIDE", machineType("sum_outside", plainMachine("PLAIN_MACHINE")));
        item("SUM_NOT_ON_VERSION", machineType("sum_not_on_version", "GHOST_MACHINE"), standInRecipe(), null);

        run();

        Matcher counts = Pattern.compile("; ([0-9]+) items: (.*); types outside").matcher(summary());
        Assertions.assertTrue(counts.find(), summary());
        int sum = 0;
        for (String count : counts.group(2).split(", ")) {
            int routed = Integer.parseInt(count.substring(0, count.indexOf(' ')));
            Assertions.assertTrue(routed > 0, () -> "a route holds nothing: " + summary());
            sum += routed;
        }
        Assertions.assertEquals(RecipeTypeRoute.values().length, counts.group(2).split(", ").length, summary());
        Assertions.assertEquals(Slimefun.getRegistry().getEnabledSlimefunItems().size(), Integer.parseInt(counts.group(1)), summary());
        Assertions.assertEquals(Slimefun.getRegistry().getEnabledSlimefunItems().size(), sum, summary());
    }

    @Test
    void anItemThatCannotBeMadeOnThisVersionIsCountedNotReported() {
        item("NOT_HERE", machineType("not_here_type", "GHOST_MACHINE"), standInRecipe(), null);
        item("FOUND_HERE", worldType("found_here_type"), standInRecipe(), null);

        Findings findings = run();

        Assertions.assertEquals(0, findings.count(), () -> findings.lines().toString());
        Assertions.assertTrue(summary().contains(" 1 obtained in the world,"), summary());
        Assertions.assertTrue(summary().contains(" 1 cannot be made on this version;"), summary());
    }

    @Test
    void aMinecraftRecipeTypeIsCraftedOnTheVanillaWorkbench() {
        RecipeType shaped = new RecipeType(MinecraftRecipe.SHAPED_CRAFTING);
        RecipeType missingOnThisVersion = new RecipeType((MinecraftRecipe<?>) null);

        Assertions.assertFalse(shaped.isObtainedInWorld());
        Assertions.assertEquals("", shaped.getMachineId());
        Assertions.assertEquals(RecipeTypeRoute.VANILLA, RecipeTypeRoute.of(shaped));
        Assertions.assertEquals(RecipeTypeRoute.VANILLA, RecipeTypeRoute.of(missingOnThisVersion));
    }

    @Test
    void theNullTypeIsObtainedInTheWorld() {
        Assertions.assertEquals(RecipeTypeRoute.WORLD, RecipeTypeRoute.of(RecipeType.NULL));
    }

    @Test
    void anUnmarkedTypeNothingCraftsIsReportedOnce() {
        RecipeType type = displayType("display_only");
        item("DISPLAY_ONE", type);
        item("DISPLAY_TWO", type);
        item("DISPLAY_THREE", type);

        Findings findings = run();

        Assertions.assertEquals(Collections.singletonList("[check:recipe-craft] slimefun:display_only: 3 items use this type, which no machine crafts and which is not marked obtained in the world"), findings.lines());
    }

    @Test
    void aMarkedTypeIsCountedNotReported() {
        RecipeType type = worldType("dropped");
        item("DROPPED_ONE", type);
        item("DROPPED_TWO", type);

        Findings findings = run();

        Assertions.assertEquals(0, findings.count(), () -> findings.lines().toString());
        Assertions.assertTrue(summary().contains(" 2 obtained in the world,"), summary());
    }

    @Test
    void aMenuMachineTypeIsReportedAsMenuCrafted() {
        RecipeType type = machineType("menu_crafted", menuMachine("MENU_WORKBENCH"));
        item("MENU_ONE", type);
        item("MENU_TWO", type);

        Findings findings = run();

        Assertions.assertEquals(Collections.singletonList("[check:recipe-craft] slimefun:menu_crafted: 2 items use this type, crafted in MENU_WORKBENCH's menu, which declares no crafting contract"), findings.lines());
    }

    @Test
    void outsideTypesAreNamedInTheSummary() {
        item("MASHED", machineType("masher", plainMachine("MASHER")));
        item("FERMENTED", machineType("fermenter", plainMachine("FERMENTER")));

        Findings findings = run();

        Assertions.assertEquals(0, findings.count(), () -> findings.lines().toString());
        Assertions.assertTrue(summary().contains("0 problem(s);") && summary().contains(" 2 outside Slimefun's machine classes,") && summary().endsWith("; types outside Slimefun's machine classes: slimefun:fermenter, slimefun:masher; multiblocks not crafted by this check: none"), summary());
    }

    @Test
    void theSummaryNamesNoOutsideTypeAsNone() {
        item("DROPPED_ALONE", worldType("dropped_alone"));

        run();

        Assertions.assertEquals("Recipes crafted through their real type: 0 crafted, 0 problem(s); 1 items: 1 obtained in the world, 0 crafted by a vanilla recipe, 0 crafted at the ancient altar, 0 of a type no machine crafts, 0 naming an unregistered machine, 0 naming a disabled machine, 0 crafted in a multiblock, 0 crafted in a machine, 0 crafted in a menu, 0 outside Slimefun's machine classes, 0 cannot be made on this version; types outside Slimefun's machine classes: none; multiblocks not crafted by this check: none", summary());
    }

    @Test
    void aDisabledMachineIsNamed() {
        item("FROM_OFF", machineType("off_type", disabledMachine("OFF_MACHINE")));

        Findings findings = run();

        Assertions.assertEquals(Collections.singletonList("[check:recipe-craft] FROM_OFF via slimefun:off_type: names OFF_MACHINE, which is disabled"), findings.lines());
    }

    @Test
    void anUnregisteredMachineIsNamed() {
        item("FROM_GHOST", machineType("ghost_type", "GHOST_MACHINE"));

        Findings findings = run();

        Assertions.assertEquals(Collections.singletonList("[check:recipe-craft] FROM_GHOST via slimefun:ghost_type: names GHOST_MACHINE, which is not registered"), findings.lines());
    }

    @Test
    void anAContainerTypeMustLeadToAMachineRecipe() {
        RecipeType type = machineType("container_type", container("STONE_MAKER"));
        item("SMOOTH", type, new ItemStack[] {new ItemStack(Material.COBBLESTONE), null, null, null, null, null, null, null, null}, new ItemStack(Material.STONE));
        item("NOT_SMOOTH", type, new ItemStack[] {new ItemStack(Material.GRAVEL), null, null, null, null, null, null, null, null}, new ItemStack(Material.STONE));

        Findings findings = run();

        Assertions.assertEquals(Collections.singletonList("[check:recipe-craft] NOT_SMOOTH via slimefun:container_type: is not among STONE_MAKER's recipes"), findings.lines());
        Assertions.assertTrue(summary().startsWith("Recipes crafted through their real type: 1 crafted,"), summary());
    }

    @Test
    void anOutputBesideWhichTheMachineGivesItsEmptyContainerIsAmongItsRecipes() {
        AContainer machine = (AContainer) container("OBSIDIAN_MAKER");
        machine.registerRecipe(1, new ItemStack[] {new ItemStack(Material.LAVA_BUCKET)}, new ItemStack[] {new ItemStack(Material.OBSIDIAN), new ItemStack(Material.BUCKET)});
        item("POURED", machineType("pouring_type", machine), new ItemStack[] {new ItemStack(Material.LAVA_BUCKET), null, null, null, null, null, null, null, null}, new ItemStack(Material.OBSIDIAN));

        Findings findings = run();

        Assertions.assertEquals(0, findings.count(), () -> findings.lines().toString());
        Assertions.assertTrue(summary().startsWith("Recipes crafted through their real type: 1 crafted,"), summary());
    }

    @Test
    void anOutputTheMachineGivesTwiceIsNotAmongItsRecipes() {
        assertNotAmongRecipes(new ItemStack(Material.OBSIDIAN), new ItemStack(Material.OBSIDIAN));
    }

    @Test
    void anEmptyContainerTooManyIsNotAmongTheRecipes() {
        assertNotAmongRecipes(new ItemStack(Material.OBSIDIAN), new ItemStack(Material.BUCKET, 2));
        assertNotAmongRecipes(new ItemStack(Material.OBSIDIAN), new ItemStack(Material.BUCKET), new ItemStack(Material.BUCKET));
    }

    @Test
    void theEmptyContainerOfAnotherInputIsNotAmongTheRecipes() {
        assertNotAmongRecipes(new ItemStack(Material.OBSIDIAN), new ItemStack(Material.GLASS_BOTTLE));
    }

    private static void assertNotAmongRecipes(ItemStack... outputs) {
        ItemStack[] lava = {new ItemStack(Material.LAVA_BUCKET)};
        ItemStack[] declared = {new ItemStack(Material.OBSIDIAN)};

        Assertions.assertFalse(RecipeCraftCheck.isAmongRecipes(lava, declared, Collections.singletonList(new MachineRecipe(1, lava, outputs))), () -> Arrays.toString(outputs));
    }

    @Test
    void findingsPerMachineStopAtFiveAndCount() {
        RecipeType type = machineType("ghost_many", "GHOST_MACHINE");
        for (int index = 1; index <= 7; index++) {
            item("GHOSTED_" + index, type);
        }

        Findings findings = run();

        List<String> lines = findings.lines();
        Assertions.assertEquals(6, lines.size(), lines::toString);
        for (int index = 0; index < 5; index++) {
            Assertions.assertEquals("[check:recipe-craft] GHOSTED_" + (index + 1) + " via slimefun:ghost_many: names GHOST_MACHINE, which is not registered", lines.get(index));
        }
        Assertions.assertEquals("[check:recipe-craft] GHOST_MACHINE: 2 more recipe(s) with problems like the ones above", lines.get(5));
        Assertions.assertTrue(summary().contains(" 7 problem(s);"), summary());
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

    private static List<String> idsIn(Map<RecipeType, List<SlimefunItem>> types) {
        List<String> ids = new ArrayList<>();
        for (List<SlimefunItem> items : types.values()) {
            for (SlimefunItem item : items) {
                ids.add(item.getId());
            }
        }
        return ids;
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

    private SlimefunItem item(String id, RecipeType type) {
        return item(id, type, new ItemStack[9], null);
    }

    private SlimefunItem item(String id, RecipeType type, ItemStack[] recipe, ItemStack output) {
        SlimefunItem item = new SlimefunItem(itemGroup, new SlimefunItemStack(id, Material.PAPER), type, recipe, output);
        item.register(Slimefun.instance());
        return item;
    }

    private static ItemStack[] standInRecipe() {
        return new ItemStack[] {StandIns.of(XMaterial.SWEET_BERRIES, 1), null, null, null, null, null, null, null, null};
    }

    private static NamespacedKey key(String name) {
        return new NamespacedKey(Slimefun.instance(), name);
    }

    private static RecipeType worldType(String name) {
        return displayType(name).markObtainedInWorld();
    }

    private static RecipeType displayType(String name) {
        return new RecipeType(key(name), new ItemStack(Material.BOOK));
    }

    private static RecipeType machineType(String name, String machineId) {
        return new RecipeType(key(name), new SlimefunItemStack(machineId, Material.FURNACE));
    }

    private static RecipeType machineType(String name, SlimefunItem machine) {
        return machineType(name, machine.getId());
    }

    private SlimefunItem plainMachine(String id) {
        return item(id, RecipeType.NULL);
    }

    private SlimefunItem disabledMachine(String id) {
        Slimefun.getItemCfg().setValue(id + ".enabled", false);
        return plainMachine(id);
    }

    private SlimefunItem menuMachine(String id) {
        SlimefunItem machine = plainMachine(id);
        new BlockMenuPreset(id, "Menu workbench") {

            @Override
            public void init() {}

            @Override
            public boolean canOpen(Block block, Player player) {
                return true;
            }

            @Override
            public int[] getSlotsAccessedByItemTransport(ItemTransportFlow flow) {
                return new int[0];
            }
        };
        return machine;
    }

    private SlimefunItem multiBlock(String id) {
        ItemStack[] structure = {null, null, null, null, new ItemStack(Material.CRAFTING_TABLE), null, null, new ItemStack(Material.DISPENSER), null};
        MultiBlockMachine machine = new MultiBlockMachine(itemGroup, new SlimefunItemStack(id, Material.CRAFTING_TABLE), structure, BlockFace.SELF) {

            @Override
            public void onInteract(Player player, Block block) {}
        };
        machine.register(Slimefun.instance());
        return machine;
    }

    /** A machine of one recipe, cobblestone to stone. */
    private SlimefunItem container(String id) {
        AContainer machine = new AContainer(itemGroup, new SlimefunItemStack(id, Material.IRON_BLOCK), RecipeType.NULL, new ItemStack[9]) {

            @Override
            public ItemStack getProgressBar() {
                return new ItemStack(Material.FLINT_AND_STEEL);
            }

            @Override
            public String getMachineIdentifier() {
                return id.toLowerCase(Locale.ROOT);
            }

            @Override
            protected void registerDefaultRecipes() {
                registerRecipe(1, new ItemStack(Material.COBBLESTONE), new ItemStack(Material.STONE));
            }
        };
        machine.setCapacity(100).setEnergyConsumption(1).setProcessingSpeed(1);
        machine.register(Slimefun.instance());
        machine.load();
        return machine;
    }
}
