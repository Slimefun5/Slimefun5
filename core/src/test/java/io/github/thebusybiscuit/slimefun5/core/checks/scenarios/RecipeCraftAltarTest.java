package io.github.thebusybiscuit.slimefun5.core.checks.scenarios;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import java.util.stream.Collectors;

import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;

import io.github.thebusybiscuit.slimefun5.api.events.AncientAltarCraftEvent;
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
import io.github.thebusybiscuit.slimefun5.core.checks.sandbox.SandboxWorld;
import io.github.thebusybiscuit.slimefun5.implementation.Slimefun;
import io.github.thebusybiscuit.slimefun5.implementation.SlimefunItems;
import io.github.thebusybiscuit.slimefun5.implementation.items.altar.AncientAltar;
import io.github.thebusybiscuit.slimefun5.implementation.items.altar.AncientPedestal;
import io.github.thebusybiscuit.slimefun5.implementation.listeners.AncientAltarListener;
import io.github.thebusybiscuit.slimefun5.implementation.listeners.BlockListener;
import io.github.thebusybiscuit.slimefun5.implementation.listeners.SlimefunItemInteractListener;
import io.github.thebusybiscuit.slimefun5.libraries.keys.NamespacedKey;

import me.mrCookieSlime.Slimefun.api.BlockStorage;

/**
 * @implNote The check is harness-only, so it runs here wrapped as a live-safe check, as in
 *           {@link RecipeCraftTypesTest}. A unit test server starts with no listeners and no items, so the altar,
 *           its pedestal and the listeners a ritual goes through are registered here.
 */
class RecipeCraftAltarTest {

    private static final Material[] PEDESTAL_INPUTS = {Material.IRON_INGOT, Material.GOLD_INGOT, Material.COAL, Material.DIAMOND, Material.EMERALD, Material.REDSTONE, Material.STICK, Material.FEATHER};

    private ServerMock server;
    private ItemGroup itemGroup;
    private CheckContext running;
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

    /** Replaces every ritual's output, as a plugin listening to the altar may. */
    public static final class OutputReplacer implements Listener {

        @EventHandler
        public void onCraft(AncientAltarCraftEvent event) {
            event.setItem(new ItemStack(Material.DIRT));
        }
    }

    @BeforeEach
    void setUp() {
        server = MockBukkit.mock();
        MockBukkit.load(Slimefun.class);
        Slimefun.getRegistry().getEnabledSlimefunItems().clear();
        Slimefun.logger().addHandler(logCapture);
        itemGroup = new ItemGroup(new NamespacedKey(Slimefun.instance(), "recipe_craft_altar"), new ItemStack(Material.STONE));
        AncientPedestal pedestal = new AncientPedestal(itemGroup, SlimefunItems.ANCIENT_PEDESTAL, RecipeType.NULL, new ItemStack[9], SlimefunItems.ANCIENT_PEDESTAL.item());
        pedestal.register(Slimefun.instance());
        AncientAltar altar = new AncientAltar(itemGroup, SlimefunItems.ANCIENT_ALTAR, RecipeType.NULL, new ItemStack[9]);
        altar.register(Slimefun.instance());
        new BlockListener(Slimefun.instance());
        new SlimefunItemInteractListener(Slimefun.instance());
        new AncientAltarListener(Slimefun.instance(), altar, pedestal);
    }

    @AfterEach
    void tearDown() {
        Slimefun.logger().removeHandler(logCapture);
        Sandbox.closeOpen();
        MockBukkit.unmock();
    }

    @Test
    void aRitualThatYieldsItsOutputPasses() {
        ritualItem("RITUAL_OUTPUT", Material.NETHER_STAR);

        Findings findings = run();

        Assertions.assertEquals(0, findings.count(), () -> findings.lines().toString());
        Assertions.assertTrue(summary().startsWith("Recipes crafted through their real type: 1 crafted,"), summary());
    }

    @Test
    void aListenerReplacingTheOutputIsReported() {
        ritualItem("REPLACED_OUTPUT", Material.NETHER_STAR);
        server.getPluginManager().registerEvents(new OutputReplacer(), Slimefun.instance());

        Findings findings = run();

        Assertions.assertEquals(Collections.singletonList("[check:recipe-craft] REPLACED_OUTPUT via slimefun:ancient_altar: crafted 1 DIRT instead of 1 REPLACED_OUTPUT"), findings.lines());
    }

    @Test
    void aRitualThatKeepsItsInputsReportsThemLeft() {
        ritualItem("CREATIVE_OUTPUT", Material.NETHER_STAR);

        Findings findings = runSeeing(activity -> {
            if (activity.endsWith("ANCIENT_ALTAR: performing rituals")) {
                Sandbox.onlinePlayer("altar_crafter_0").setGameMode(GameMode.CREATIVE);
            }
        });

        List<String> expected = new ArrayList<>();
        for (Material input : new Material[] {Material.IRON_INGOT, Material.GOLD_INGOT, Material.COAL, Material.EMERALD, Material.FEATHER}) {
            expected.add("[check:recipe-craft] CREATIVE_OUTPUT via slimefun:ancient_altar: left 1 " + input + " of its inputs");
        }
        expected.add("[check:recipe-craft] ANCIENT_ALTAR: 4 more recipe(s) with problems like the ones above");
        Assertions.assertEquals(expected, findings.lines());
        Assertions.assertTrue(summary().contains(" 9 problem(s);"), summary());
    }

    @Test
    void aCrashWhilePerformingLeavesNoAltar() {
        assertACrashLeavesNothing("performing rituals");
    }

    @Test
    void aCrashWhileJudgingLeavesNoAltar() {
        assertACrashLeavesNothing("judging rituals");
    }

    private void assertACrashLeavesNothing(String crashingStep) {
        ritualItem("CRASHED_OUTPUT", Material.NETHER_STAR);
        AtomicReference<SandboxWorld> world = new AtomicReference<>();

        Findings findings = runSeeing(activity -> {
            if (activity.endsWith("ANCIENT_ALTAR: building")) {
                world.set(running.sandbox().world());
            } else if (activity.endsWith("ANCIENT_ALTAR: " + crashingStep)) {
                throw new IllegalStateException("crashed while " + crashingStep);
            }
        });

        Assertions.assertTrue(findings.lines().stream().anyMatch(line -> line.contains("the check itself crashed")), () -> findings.lines().toString());
        Block altar = world.get().blockAt(0, 65, 1024);
        List<Block> cells = new ArrayList<>(AncientAltarListener.pedestalCells(altar));
        cells.add(altar);
        for (Block cell : cells) {
            Assertions.assertEquals(Material.AIR, cell.getType(), cell::toString);
            Assertions.assertFalse(BlockStorage.hasBlockInfo(cell), cell::toString);
        }
        Location middle = altar.getLocation().add(0.5, 0.5, 0.5);
        Assertions.assertEquals(Collections.emptyList(), new ArrayList<>(world.get().world().getNearbyEntities(middle, 4, 4, 4)).stream().filter(entity -> !(entity instanceof Player)).collect(Collectors.toList()));
        Assertions.assertEquals(Collections.emptyList(), world.get().dropsNear(middle, 4));
    }

    /** An item made at the altar from eight distinct pedestal inputs and {@code catalyst}. */
    private void ritualItem(String id, Material catalyst) {
        ItemStack[] recipe = new ItemStack[9];
        int[] pedestalSlots = {0, 1, 2, 3, 5, 6, 7, 8};
        for (int index = 0; index < pedestalSlots.length; index++) {
            recipe[pedestalSlots[index]] = new ItemStack(PEDESTAL_INPUTS[index]);
        }
        recipe[4] = new ItemStack(catalyst);
        SlimefunItem item = new SlimefunItem(itemGroup, new SlimefunItemStack(id, Material.PAPER), RecipeType.ANCIENT_ALTAR, recipe);
        item.register(Slimefun.instance());
        item.load();
    }

    private Findings run() {
        return runSeeing(activity -> {});
    }

    private Findings runSeeing(Consumer<String> activity) {
        Findings findings = new Findings(line -> {});
        running = new CheckContext(findings, Stage.MAX, true, what -> {
            if (what != null) {
                activity.accept(what);
            }
        });
        new CheckRunner(Collections.singletonList(liveSafe(new RecipeCraftCheck()))).runBlocking(Stage.MAX, running, ticks -> server.getScheduler().performTicks(ticks));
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
}
