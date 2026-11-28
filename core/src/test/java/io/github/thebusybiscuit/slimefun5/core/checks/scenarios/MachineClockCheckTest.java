package io.github.thebusybiscuit.slimefun5.core.checks.scenarios;

import java.util.Collections;
import java.util.Iterator;
import java.util.Locale;

import javax.annotation.Nonnull;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;

import io.github.thebusybiscuit.slimefun5.api.items.ItemGroup;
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
import io.github.thebusybiscuit.slimefun5.implementation.listeners.BlockListener;
import io.github.thebusybiscuit.slimefun5.libraries.keys.NamespacedKey;

import me.mrCookieSlime.Slimefun.Objects.SlimefunItem.abstractItems.AContainer;

/**
 * @implNote A unit test server starts Slimefun without its listeners and with tickers off, and placing a
 *           machine needs both. The check is harness-only, and a harness run registers the sandbox world with
 *           the real server class, which MockBukkit is not, so it runs here wrapped as a live-safe check.
 */
class MachineClockCheckTest {

    private static final int CONSUMPTION = 3;

    private ServerMock server;

    @BeforeEach
    void setUp() {
        server = MockBukkit.mock();
        MockBukkit.load(Slimefun.class);
        Slimefun.getRegistry().getMenuPresets().clear();
        new BlockListener(Slimefun.instance());
        Slimefun.getCfg().setValue("URID.enable-tickers", true);
    }

    @AfterEach
    void tearDown() {
        Sandbox.closeOpen();
        MockBukkit.unmock();
    }

    @Test
    void aMachineThatKeepsItsDeclaredNumbersPasses() {
        machine("CLOCK_HONEST", false);
        Findings findings = run();

        Assertions.assertEquals(0, findings.count(), () -> "unexpected findings: " + findings.lines());
    }

    @Test
    void aMachineThatUsesMoreThanItDeclaresIsReported() {
        machine("CLOCK_GREEDY", true);
        Findings findings = run();

        Assertions.assertEquals(1, findings.count(), () -> findings.lines().toString());
        Assertions.assertTrue(findings.lines().get(0).contains("used 18 J instead of 9"), () -> findings.lines().toString());
    }

    private Findings run() {
        Findings findings = new Findings(line -> {});
        CheckContext context = new CheckContext(findings, Stage.HIGH, true);
        new CheckRunner(Collections.singletonList(liveSafe(new MachineClockCheck()))).runBlocking(Stage.HIGH, context, ticks -> server.getScheduler().performTicks(ticks));
        return findings;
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

    /** A one-recipe machine: cobblestone to stone in one second (two ticks) at {@link #CONSUMPTION} J a tick. */
    private static void machine(String id, boolean takesDouble) {
        Slimefun plugin = Slimefun.instance();
        ItemGroup itemGroup = new ItemGroup(new NamespacedKey(plugin, id.toLowerCase(Locale.ROOT)), new ItemStack(Material.IRON_BLOCK));
        AContainer machine = new AContainer(itemGroup, new SlimefunItemStack(id, Material.IRON_BLOCK), RecipeType.NULL, new ItemStack[9]) {

            @Override
            public ItemStack getProgressBar() {
                return new ItemStack(Material.FLINT_AND_STEEL);
            }

            @Override
            public String getMachineIdentifier() {
                return id;
            }

            @Override
            protected void registerDefaultRecipes() {
                registerRecipe(1, new ItemStack(Material.COBBLESTONE), new ItemStack(Material.STONE));
            }

            @Override
            protected boolean takeCharge(@Nonnull Location location) {
                if (!takesDouble) {
                    return super.takeCharge(location);
                }
                setCharge(location, Math.max(0, getCharge(location) - 2 * getEnergyConsumption()));
                return true;
            }
        };
        machine.setCapacity(100).setEnergyConsumption(CONSUMPTION).setProcessingSpeed(1);
        machine.register(plugin);
        machine.load();
    }
}
