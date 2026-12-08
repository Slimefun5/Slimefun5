package io.github.thebusybiscuit.slimefun5.core.checks.scenarios;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import java.util.logging.Handler;
import java.util.logging.LogRecord;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.Dispenser;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;

import io.github.thebusybiscuit.slimefun5.api.events.MultiBlockCraftEvent;
import io.github.thebusybiscuit.slimefun5.api.items.ItemGroup;
import io.github.thebusybiscuit.slimefun5.api.items.SlimefunItem;
import io.github.thebusybiscuit.slimefun5.api.items.SlimefunItemStack;
import io.github.thebusybiscuit.slimefun5.api.recipes.RecipeType;
import io.github.thebusybiscuit.slimefun5.core.attributes.DistinctiveItem;
import io.github.thebusybiscuit.slimefun5.core.checks.Check;
import io.github.thebusybiscuit.slimefun5.core.checks.CheckContext;
import io.github.thebusybiscuit.slimefun5.core.checks.CheckRunner;
import io.github.thebusybiscuit.slimefun5.core.checks.CheckStep;
import io.github.thebusybiscuit.slimefun5.core.checks.Findings;
import io.github.thebusybiscuit.slimefun5.core.checks.Stage;
import io.github.thebusybiscuit.slimefun5.core.checks.sandbox.Sandbox;
import io.github.thebusybiscuit.slimefun5.core.checks.sandbox.SandboxWorld;
import io.github.thebusybiscuit.slimefun5.core.multiblocks.MultiBlockMachine;
import io.github.thebusybiscuit.slimefun5.implementation.Slimefun;
import io.github.thebusybiscuit.slimefun5.implementation.listeners.BlockListener;
import io.github.thebusybiscuit.slimefun5.implementation.listeners.MultiBlockListener;
import io.github.thebusybiscuit.slimefun5.libraries.keys.NamespacedKey;
import io.github.thebusybiscuit.slimefun5.utils.compatibility.HandCompat;

/**
 * @implNote The check is harness-only, so it runs here wrapped as a live-safe check, as in
 *           {@link RecipeCraftTypesTest}. A unit test server starts with no listeners, so the two a multiblock
 *           craft goes through are registered here.
 */
class RecipeCraftMultiBlockTest {

    private ServerMock server;
    private CheckContext running;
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

    /** What a test machine does when it is right-clicked. */
    @FunctionalInterface
    private interface Behaviour {

        void interact(TestMachine machine, Player player, Block clicked);
    }

    private class TestMachine extends MultiBlockMachine {

        private final Behaviour behaviour;

        TestMachine(String id, ItemStack[] structure, Behaviour behaviour) {
            super(itemGroup, new SlimefunItemStack(id, Material.CRAFTING_TABLE), structure, BlockFace.SELF);
            this.behaviour = behaviour;
        }

        @Override
        public void onInteract(Player player, Block clicked) {
            behaviour.interact(this, player, clicked);
        }
    }

    /** An item no two of which stack unless their metas are equal. */
    private class IdentifiedItem extends SlimefunItem implements DistinctiveItem {

        IdentifiedItem(String id, RecipeType type, ItemStack[] recipe) {
            super(itemGroup, new SlimefunItemStack(id, Material.PAPER), type, recipe);
        }

        @Override
        public boolean canStack(ItemMeta first, ItemMeta second) {
            return first.equals(second);
        }
    }

    @BeforeEach
    void setUp() {
        server = MockBukkit.mock();
        MockBukkit.load(Slimefun.class);
        Slimefun.getRegistry().getEnabledSlimefunItems().clear();
        Slimefun.logger().addHandler(logCapture);
        new MultiBlockListener(Slimefun.instance());
        new BlockListener(Slimefun.instance());
        itemGroup = new ItemGroup(new NamespacedKey(Slimefun.instance(), "recipe_craft_multiblock"), new ItemStack(Material.STONE));
    }

    @AfterEach
    void tearDown() {
        Slimefun.logger().removeHandler(logCapture);
        Sandbox.closeOpen();
        MockBukkit.unmock();
    }

    @Test
    void aMachineThatCraftsItsDeclaredOutputPasses() {
        TestMachine machine = machine("HONEST_TABLE", RecipeCraftMultiBlockTest::craftFirstMatch);
        RecipeType type = machineType("honest_table", machine);
        loadedItem("HONEST_OUTPUT", type, ironAndGold());

        Findings findings = run();

        Assertions.assertEquals(0, findings.count(), () -> findings.lines().toString());
        Assertions.assertTrue(summary().startsWith("Recipes crafted through their real type: 1 crafted, 0 problem(s);"), summary());
    }

    @Test
    void aWrongOutputIsReported() {
        TestMachine machine = machine("DIRT_TABLE", (self, player, clicked) -> {
            Inventory dispenser = dispenserUnder(clicked);
            dispenser.clear();
            dispenser.addItem(new ItemStack(Material.DIRT));
        });
        loadedItem("WANTED_OUTPUT", machineType("dirt_table", machine), ironAndGold());

        Findings findings = run();

        Assertions.assertEquals(Collections.singletonList("[check:recipe-craft] WANTED_OUTPUT via slimefun:dirt_table: crafted 1 DIRT instead of 1 WANTED_OUTPUT"), findings.lines());
    }

    /** As a backpack is given its own identity when crafted, so it no longer stacks with the item it is declared as. */
    @Test
    void anOutputGivenItsOwnIdentityOnCraftPasses() {
        TestMachine machine = machine("BAG_TABLE", (self, player, clicked) -> {
            Inventory dispenser = dispenserUnder(clicked);
            ItemStack[] input = self.getRecipes().get(0);
            ItemStack output = self.getRecipes().get(1)[0].clone();
            ItemMeta meta = output.getItemMeta();
            meta.setDisplayName("Bag #1");
            output.setItemMeta(meta);
            Bukkit.getPluginManager().callEvent(new MultiBlockCraftEvent(player, self, input, output));
            for (ItemStack stack : input) {
                if (stack != null) {
                    dispenser.removeItem(stack.clone());
                }
            }
            dispenser.addItem(output);
        });
        SlimefunItem bag = new IdentifiedItem("NUMBERED_BAG", machineType("bag_table", machine), ironAndGold());
        bag.register(Slimefun.instance());
        bag.load();

        Findings findings = run();

        Assertions.assertEquals(0, findings.count(), () -> findings.lines().toString());
        Assertions.assertTrue(summary().startsWith("Recipes crafted through their real type: 1 crafted, 0 problem(s);"), summary());
    }

    @Test
    void aShadowedRecipeNamesTheRecipeThatWins() {
        TestMachine machine = machine("SHADOW_TABLE", RecipeCraftMultiBlockTest::craftFirstMatch);
        RecipeType type = machineType("shadow_table", machine);
        loadedItem("FROM_IRON", type, recipe(new ItemStack(Material.IRON_INGOT)));
        loadedItem("FROM_IRON_AND_GOLD", type, ironAndGold());

        Findings findings = run();

        Assertions.assertEquals(Collections.singletonList("[check:recipe-craft] FROM_IRON_AND_GOLD via slimefun:shadow_table: crafted 1 FROM_IRON instead of 1 FROM_IRON_AND_GOLD: the same inputs match FROM_IRON first"), findings.lines());
    }

    @Test
    void aLeftInputIsReported() {
        TestMachine machine = machine("GREEDLESS_TABLE", (self, player, clicked) -> {
            Inventory dispenser = dispenserUnder(clicked);
            ItemStack[] input = self.getRecipes().get(0);
            ItemStack output = self.getRecipes().get(1)[0].clone();
            Bukkit.getPluginManager().callEvent(new MultiBlockCraftEvent(player, self, input, output));
            dispenser.removeItem(input[0].clone());
            dispenser.addItem(output);
        });
        loadedItem("HALF_TAKEN", machineType("greedless_table", machine), ironAndGold());

        Findings findings = run();

        Assertions.assertEquals(Collections.singletonList("[check:recipe-craft] HALF_TAKEN via slimefun:greedless_table: left 1 GOLD_INGOT of its inputs"), findings.lines());
    }

    @Test
    void anInputTakenTwiceIsReported() {
        TestMachine machine = machine("TWICE_TABLE", (self, player, clicked) -> {
            craftFirstMatch(self, player, clicked);
            player.getInventory().removeItem(new ItemStack(Material.IRON_INGOT));
        });
        loadedItem("TAKEN_TWICE", machineType("twice_table", machine), ironAndGold());

        Findings findings = runSeeing(activity -> {
            if (activity.endsWith("TWICE_TABLE: clicking")) {
                Sandbox.onlinePlayer("crafter_0").getInventory().addItem(new ItemStack(Material.IRON_INGOT));
            }
        });

        Assertions.assertEquals(Collections.singletonList("[check:recipe-craft] TAKEN_TWICE via slimefun:twice_table: took 1 IRON_INGOT it does not declare"), findings.lines());
    }

    @Test
    void aMachineThatCraftsNothingIsReportedWithItsMessages() {
        TestMachine machine = machine("IDLE_TABLE", (self, player, clicked) -> player.sendMessage("§cThe table is resting"));
        loadedItem("NEVER_MADE", machineType("idle_table", machine), ironAndGold());

        Findings findings = run();

        Assertions.assertEquals(Collections.singletonList("[check:recipe-craft] NEVER_MADE via slimefun:idle_table: IDLE_TABLE crafted nothing from its declared inputs, telling the player [The table is resting]"), findings.lines());
    }

    @Test
    void theEmptyBucketOfAConsumedBucketIsNotJudged() {
        TestMachine machine = machine("BUCKET_TABLE", (self, player, clicked) -> {
            craftFirstMatch(self, player, clicked);
            dispenserUnder(clicked).addItem(new ItemStack(Material.BUCKET));
        });
        loadedItem("WETTED", machineType("bucket_table", machine), recipe(new ItemStack(Material.WATER_BUCKET), new ItemStack(Material.IRON_INGOT)));

        Findings findings = run();

        Assertions.assertEquals(0, findings.count(), () -> findings.lines().toString());
        Assertions.assertTrue(summary().startsWith("Recipes crafted through their real type: 1 crafted,"), summary());
    }

    @Test
    void anOutputDeliveredAfterAnEmptyBucketIsAwaited() {
        TestMachine machine = machine("LATE_BUCKET_TABLE", (self, player, clicked) -> {
            Inventory dispenser = dispenserUnder(clicked);
            ItemStack[] input = self.getRecipes().get(0);
            ItemStack output = self.getRecipes().get(1)[0].clone();
            for (ItemStack stack : input) {
                if (stack != null) {
                    dispenser.removeItem(stack.clone());
                }
            }
            dispenser.addItem(new ItemStack(Material.BUCKET));
            Bukkit.getScheduler().runTaskLater(Slimefun.instance(), () -> dispenser.addItem(output), 60);
        });
        loadedItem("LATE_WETTED", machineType("late_bucket_table", machine), recipe(new ItemStack(Material.WATER_BUCKET), new ItemStack(Material.IRON_INGOT)));

        Findings findings = run();

        Assertions.assertEquals(0, findings.count(), () -> findings.lines().toString());
        Assertions.assertTrue(summary().startsWith("Recipes crafted through their real type: 1 crafted,"), summary());
    }

    @Test
    void anItemAddedBesideTheOutputIsNotJudged() {
        TestMachine machine = machine("CHUNK_TABLE", (self, player, clicked) -> {
            craftFirstMatch(self, player, clicked);
            dispenserUnder(clicked).addItem(new ItemStack(Material.COBBLESTONE));
        });
        loadedItem("WASHED", machineType("chunk_table", machine), recipe(new ItemStack(Material.GRAVEL)));

        Findings findings = run();

        Assertions.assertEquals(0, findings.count(), () -> findings.lines().toString());
        Assertions.assertTrue(summary().startsWith("Recipes crafted through their real type: 1 crafted,"), summary());
    }

    @Test
    void aMachineThatOnlyShowsRecipesIsNamedInTheSummary() {
        new TestMachine("SHOWING_SAW", tableOver(Material.STONE), (self, player, clicked) -> {}) {

            @Override
            public List<ItemStack> getDisplayRecipes() {
                return Arrays.asList(new ItemStack(Material.OAK_LOG), new ItemStack(Material.OAK_PLANKS, 8));
            }
        }.register(Slimefun.instance());

        Findings findings = run();

        Assertions.assertEquals(0, findings.count(), () -> findings.lines().toString());
        Assertions.assertTrue(summary().endsWith("; multiblocks not crafted by this check: SHOWING_SAW"), summary());
    }

    @Test
    void aCrashWhileClickingLeavesNoRecorderAndNoSite() {
        assertACrashLeavesNothing("CLICK_CRASH_TABLE", "clicking");
    }

    @Test
    void aCrashWhileAwaitingOutputsLeavesNoRecorderAndNoSite() {
        assertACrashLeavesNothing("AWAIT_CRASH_TABLE", "awaiting outputs");
    }

    private void assertACrashLeavesNothing(String id, String crashingStep) {
        TestMachine machine = machine(id, RecipeCraftMultiBlockTest::craftFirstMatch);
        loadedItem("NEVER_JUDGED", machineType(id.toLowerCase(Locale.ROOT), machine), ironAndGold());
        AtomicReference<SandboxWorld> world = new AtomicReference<>();

        Findings findings = runSeeing(activity -> {
            if (activity.endsWith(id + ": building")) {
                world.set(running.sandbox().world());
            } else if (activity.endsWith(id + ": " + crashingStep)) {
                throw new IllegalStateException("crashed while " + crashingStep);
            }
        });

        Assertions.assertTrue(findings.lines().stream().anyMatch(line -> line.contains("the check itself crashed") && line.contains("crashed while " + crashingStep)), () -> findings.lines().toString());
        Assertions.assertTrue(Arrays.stream(MultiBlockCraftEvent.getHandlerList().getRegisteredListeners()).noneMatch(listener -> listener.getListener() instanceof MultiBlockCrafts.CraftRecord));
        Assertions.assertEquals(Material.AIR, world.get().blockAt(0, 65, 256).getType());
        Assertions.assertEquals(Material.AIR, world.get().blockAt(0, 64, 256).getType());
    }

    @Test
    void sharedInputsAcceptAnyOfTheirOutputs() {
        TestMachine machine = machine("WASHING_TABLE", RecipeCraftMultiBlockTest::craftFirstMatch);
        RecipeType type = machineType("washing_table", machine);
        loadedItem("SIFTED_FIRST", type, recipe(new ItemStack(Material.SAND)));
        loadedItem("SIFTED_SECOND", type, recipe(new ItemStack(Material.SAND)));

        Findings findings = run();

        Assertions.assertEquals(0, findings.count(), () -> findings.lines().toString());
        Assertions.assertTrue(summary().startsWith("Recipes crafted through their real type: 2 crafted,"), summary());
    }

    @Test
    void twoMachinesActingOnOneClickIsReported() {
        TestMachine crafting = machine("FORGE_TABLE", RecipeCraftMultiBlockTest::craftFirstMatch);
        machine("LOOKALIKE_TABLE", (self, player, clicked) -> Bukkit.getPluginManager().callEvent(new MultiBlockCraftEvent(player, self, new ItemStack[0], new ItemStack(Material.EXPERIENCE_BOTTLE))));
        loadedItem("FORGED", machineType("forge_table", crafting), ironAndGold());

        Findings findings = run();

        Assertions.assertEquals(Collections.singletonList("[check:recipe-craft] FORGED via slimefun:forge_table: was also crafted by LOOKALIKE_TABLE"), findings.lines());
    }

    @Test
    void aHandMachineReadsTheMainHand() {
        TestMachine saw = new TestMachine("HAND_SAW", tableOver(Material.STONE), (self, player, clicked) -> {
            ItemStack held = HandCompat.getMainHand(player.getInventory());
            ItemStack[] input = self.getRecipes().get(0);
            if (held == null || held.getType() != input[0].getType()) {
                player.sendMessage("wrong item");
                return;
            }
            ItemStack output = self.getRecipes().get(1)[0].clone();
            Bukkit.getPluginManager().callEvent(new MultiBlockCraftEvent(player, self, held, output));
            HandCompat.setMainHand(player.getInventory(), null);
            clicked.getWorld().dropItemNaturally(clicked.getLocation(), output);
        });
        saw.register(Slimefun.instance());
        loadedItem("SAWN", machineType("hand_saw", saw), recipe(new ItemStack(Material.OAK_LOG)));

        Findings findings = run();

        Assertions.assertEquals(0, findings.count(), () -> findings.lines().toString());
        Assertions.assertTrue(summary().startsWith("Recipes crafted through their real type: 1 crafted,"), summary());
    }

    @Test
    void anItemMissingFromItsMachinesRecipesIsReported() {
        TestMachine machine = machine("FORGETFUL_TABLE", RecipeCraftMultiBlockTest::craftFirstMatch);
        item("NOT_LOADED", machineType("forgetful_table", machine), ironAndGold());

        Findings findings = run();

        Assertions.assertEquals(Collections.singletonList("[check:recipe-craft] NOT_LOADED via slimefun:forgetful_table: is not among FORGETFUL_TABLE's recipes"), findings.lines());
    }

    /** Counts from the build on, as the crafters' profiles load in real time, which the clock waits out a tick at a time. */
    @Test
    void oneWaitPerMachine() {
        TestMachine machine = machine("SLOW_TABLE", (self, player, clicked) -> Bukkit.getScheduler().runTaskLater(Slimefun.instance(), () -> craftFirstMatch(self, player, clicked), 100));
        RecipeType type = machineType("slow_table", machine);
        Material[] inputs = {Material.IRON_INGOT, Material.GOLD_INGOT, Material.COAL, Material.DIAMOND, Material.EMERALD, Material.REDSTONE, Material.STICK, Material.STRING, Material.FEATHER, Material.FLINT};
        for (int index = 0; index < inputs.length; index++) {
            loadedItem("SLOW_" + index, type, recipe(new ItemStack(inputs[index])));
        }
        AtomicInteger batchTicks = new AtomicInteger();

        Findings findings = run(ticks -> {
            if (ticks == CraftSites.BUILD_TICKS || batchTicks.get() > 0) {
                batchTicks.addAndGet(ticks);
            }
        });

        Assertions.assertEquals(0, findings.count(), () -> findings.lines().toString());
        Assertions.assertTrue(summary().startsWith("Recipes crafted through their real type: 10 crafted,"), summary());
        Assertions.assertTrue(batchTicks.get() < 2 * MultiBlockCrafts.CRAFT_TICKS, () -> batchTicks.get() + " ticks");
    }

    /** Takes the first recipe whose inputs the dispenser holds, as a crafting table does, and puts its output there. */
    private static void craftFirstMatch(TestMachine machine, Player player, Block clicked) {
        Inventory dispenser = dispenserUnder(clicked);
        List<ItemStack[]> recipes = machine.getRecipes();
        for (int index = 0; index < recipes.size(); index += 2) {
            ItemStack[] input = recipes.get(index);
            if (holdsAll(dispenser, input)) {
                ItemStack output = recipes.get(index + 1)[0].clone();
                MultiBlockCraftEvent event = new MultiBlockCraftEvent(player, machine, input, output);
                Bukkit.getPluginManager().callEvent(event);
                for (ItemStack stack : input) {
                    if (stack != null) {
                        dispenser.removeItem(stack.clone());
                    }
                }
                dispenser.addItem(event.getOutput());
                return;
            }
        }
        player.sendMessage("pattern not found");
    }

    private static boolean holdsAll(Inventory dispenser, ItemStack[] input) {
        for (ItemStack stack : input) {
            if (stack != null && !dispenser.containsAtLeast(stack, stack.getAmount())) {
                return false;
            }
        }
        return true;
    }

    private static Inventory dispenserUnder(Block clicked) {
        return ((Dispenser) clicked.getRelative(BlockFace.DOWN).getState()).getInventory();
    }

    private static ItemStack[] tableOver(Material below) {
        return new ItemStack[] {null, null, null, null, new ItemStack(Material.CRAFTING_TABLE), null, null, new ItemStack(below), null};
    }

    private static ItemStack[] ironAndGold() {
        return recipe(new ItemStack(Material.IRON_INGOT), new ItemStack(Material.GOLD_INGOT));
    }

    private static ItemStack[] recipe(ItemStack... inputs) {
        return Arrays.copyOf(inputs, 9);
    }

    private Findings run() {
        return run(ticks -> {});
    }

    private Findings runSeeing(Consumer<String> activity) {
        return run(ticks -> {}, activity);
    }

    private Findings run(IntConsumer afterTicks) {
        return run(afterTicks, activity -> {});
    }

    private Findings run(IntConsumer afterTicks, Consumer<String> activity) {
        Findings findings = new Findings(line -> {});
        CheckContext context = new CheckContext(findings, Stage.MAX, true, what -> {
            if (what != null) {
                activity.accept(what);
            }
        });
        running = context;
        new CheckRunner(Collections.singletonList(liveSafe(new RecipeCraftCheck()))).runBlocking(Stage.MAX, context, ticks -> {
            server.getScheduler().performTicks(ticks);
            afterTicks.accept(ticks);
        });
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

    private TestMachine machine(String id, Behaviour behaviour) {
        TestMachine machine = new TestMachine(id, tableOver(Material.DISPENSER), behaviour);
        machine.register(Slimefun.instance());
        return machine;
    }

    private static RecipeType machineType(String name, SlimefunItem machine) {
        return new RecipeType(new NamespacedKey(Slimefun.instance(), name), new SlimefunItemStack(machine.getId(), Material.FURNACE));
    }

    private SlimefunItem item(String id, RecipeType type, ItemStack[] recipe) {
        SlimefunItem item = new SlimefunItem(itemGroup, new SlimefunItemStack(id, Material.PAPER), type, recipe);
        item.register(Slimefun.instance());
        return item;
    }

    private SlimefunItem loadedItem(String id, RecipeType type, ItemStack[] recipe) {
        SlimefunItem item = item(id, type, recipe);
        item.load();
        return item;
    }
}
