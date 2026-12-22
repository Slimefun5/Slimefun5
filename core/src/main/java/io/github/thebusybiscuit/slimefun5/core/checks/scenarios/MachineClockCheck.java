package io.github.thebusybiscuit.slimefun5.core.checks.scenarios;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;

import org.bukkit.Location;
import org.bukkit.block.Block;
import org.bukkit.inventory.ItemStack;

import io.github.thebusybiscuit.slimefun5.api.geo.GEOResource;
import io.github.thebusybiscuit.slimefun5.api.geo.ResourceManager;
import io.github.thebusybiscuit.slimefun5.api.items.SlimefunItem;
import io.github.thebusybiscuit.slimefun5.core.checks.Check;
import io.github.thebusybiscuit.slimefun5.core.checks.CheckContext;
import io.github.thebusybiscuit.slimefun5.core.checks.CheckStep;
import io.github.thebusybiscuit.slimefun5.core.checks.CheckThread;
import io.github.thebusybiscuit.slimefun5.core.checks.Crashes;
import io.github.thebusybiscuit.slimefun5.core.checks.Stage;
import io.github.thebusybiscuit.slimefun5.core.checks.sandbox.ItemTally;
import io.github.thebusybiscuit.slimefun5.implementation.Slimefun;
import me.mrCookieSlime.CSCoreLibPlugin.Configuration.Config;
import me.mrCookieSlime.Slimefun.Objects.SlimefunItem.abstractItems.AContainer;
import me.mrCookieSlime.Slimefun.Objects.SlimefunItem.abstractItems.AGenerator;
import me.mrCookieSlime.Slimefun.Objects.SlimefunItem.abstractItems.MachineFuel;
import me.mrCookieSlime.Slimefun.Objects.SlimefunItem.abstractItems.MachineRecipe;
import me.mrCookieSlime.Slimefun.Objects.handlers.BlockTicker;
import me.mrCookieSlime.Slimefun.api.BlockStorage;
import me.mrCookieSlime.Slimefun.api.inventory.BlockMenu;

/**
 * Runs every recipe of every placed {@link AContainer} and every fuel of every placed {@link AGenerator} on the
 * virtual clock and fails when one does not keep the contract its declared numbers make.
 * <p>
 * A recipe of {@code t} ticks (already divided by the machine's speed) starts on the first ticker call, takes
 * one tick of energy and progress on each call after it, and pushes its outputs on call {@code t + 2}, having
 * used {@code (t + 1)} times the machine's consumption. A fuel of {@code t} ticks is consumed on the first call
 * and yields the generator's production on each of the next {@code t}.
 *
 * @implNote Harness only: it runs every recipe of every machine, minutes of main-thread work on a live server.
 *           The machine is recharged after every call, so a buffer smaller than a recipe's total use is no
 *           finding; one smaller than a single tick's use is.
 */
public final class MachineClockCheck implements Check {

    private static final String NAME = "machine-clock";
    private static final int REPORTS_PER_MACHINE = 5;
    private static final int EXTRA_CALLS = 5;

    @Override
    public String name() {
        return NAME;
    }

    @Override
    public Stage stage() {
        return Stage.HIGH;
    }

    @Override
    public CheckThread thread() {
        return CheckThread.MAIN;
    }

    @Override
    public boolean liveSafe() {
        return false;
    }

    @Override
    public Iterator<CheckStep> steps(CheckContext context) {
        MachinePlacement placement = MachinePlacement.in(context.sandbox());
        StepQueue steps = new StepQueue();
        placement.planInto(steps, context);
        AtomicInteger runs = new AtomicInteger();
        AtomicInteger problems = new AtomicInteger();
        steps.thenPlanned(() -> {
            List<CheckStep> planned = new ArrayList<>();
            for (MachinePlacement.PlacedMenu placed : placement.menus()) {
                SlimefunItem item = SlimefunItem.getById(placed.preset.getID());
                if ((item instanceof AContainer || item instanceof AGenerator) && placed.menu instanceof BlockMenu) {
                    planned.add(() -> {
                        MachineRun run = new MachineRun(item, (BlockMenu) placed.menu, context);
                        runs.addAndGet(run.runAll());
                        problems.addAndGet(run.finish());
                        return 0;
                    });
                }
            }
            return planned;
        });
        steps.then(() -> {
            Slimefun.logger().info("Machines run on the virtual clock: " + runs + " recipes and fuels, " + problems + " problem(s)");
            return 0;
        });
        return steps;
    }

    /** One machine's recipes or fuels, reporting the first few problems and then how many more there were. */
    private static final class MachineRun {

        private final SlimefunItem item;
        private final BlockMenu menu;
        private final Block block;
        private final Location location;
        private final CheckContext context;
        private int problems;

        MachineRun(SlimefunItem item, BlockMenu menu, CheckContext context) {
            this.item = item;
            this.menu = menu;
            this.location = menu.getLocation();
            this.block = location.getBlock();
            this.context = context;
        }

        /** @return how many recipes and fuels were run */
        int runAll() {
            if (item instanceof AContainer) {
                AContainer machine = (AContainer) item;
                List<MachineRecipe> recipes = machine.getMachineRecipes();
                if (recipes.isEmpty() && !runsItsOwnTicks(machine)) {
                    report("declares no recipes on this version, so it never runs");
                }
                for (MachineRecipe recipe : recipes) {
                    String subject = "the recipe " + describeStacks(recipe.getInput()) + " -> " + describeStacks(recipe.getOutput());
                    context.describe(NAME + " " + item.getId() + ": " + subject);
                    record(runRecipe(machine, recipe), subject);
                }
                return recipes.size();
            }
            AGenerator generator = (AGenerator) item;
            for (MachineFuel fuel : generator.getFuelTypes()) {
                String subject = "the fuel " + describeStacks(new ItemStack[] {fuel.getInput()});
                context.describe(NAME + " " + item.getId() + ": " + subject);
                record(burnFuel(generator, fuel), subject);
            }
            return generator.getFuelTypes().size();
        }

        /** @return how many findings this machine reported */
        int finish() {
            clear(item instanceof AContainer ? ((AContainer) item).getInputSlots() : ((AGenerator) item).getInputSlots());
            clear(item instanceof AContainer ? ((AContainer) item).getOutputSlots() : ((AGenerator) item).getOutputSlots());
            if (problems > REPORTS_PER_MACHINE) {
                context.findings().report(NAME, item.getId(), (problems - REPORTS_PER_MACHINE) + " more recipe(s) or fuel(s) with problems like the ones above");
                return REPORTS_PER_MACHINE + 1;
            }
            return problems;
        }

        @Nullable
        private String runRecipe(AContainer machine, MachineRecipe recipe) {
            try {
                machine.getMachineProcessor().endOperation(block);
                clear(machine.getInputSlots());
                clear(machine.getOutputSlots());
                if (machine.getCapacity() < machine.getEnergyConsumption()) {
                    return "holds " + machine.getCapacity() + " J, less than the " + machine.getEnergyConsumption() + " J one tick uses";
                }
                supplyChunkResources();
                if (!fill(recipe.getInput())) {
                    return "its inputs do not fit its input slots";
                }
                int ticks = recipe.getTicks();
                int expectedCall = ticks + 2;
                long expectedEnergy = (long) (ticks + 1) * machine.getEnergyConsumption();
                long used = 0;
                BlockTicker ticker = machine.getBlockTicker();
                for (int call = 1; call <= expectedCall + EXTRA_CALLS; call++) {
                    machine.setCharge(location, machine.getCapacity());
                    int before = machine.getCharge(location);
                    ticker.tick(block, machine, config());
                    used += before - machine.getCharge(location);
                    if (call == 1 && machine.getMachineProcessor().getOperation(block) == null && !hasAny(machine.getOutputSlots())) {
                        return "never starts it";
                    }
                    if (call == 1 && hasAny(machine.getInputSlots())) {
                        return "started it but left " + describeStacks(contentsOf(machine.getInputSlots())) + " in its input slots";
                    }
                    if (hasAny(machine.getOutputSlots())) {
                        return judgeRecipe(machine, recipe, call, expectedCall, used, expectedEnergy);
                    }
                }
                return "had produced nothing " + EXTRA_CALLS + " ticks after the " + expectedCall + " it declares";
            } catch (RuntimeException | LinkageError crash) {
                return "threw " + Crashes.describe(crash);
            }
        }

        @Nullable
        private String judgeRecipe(AContainer machine, MachineRecipe recipe, int call, int expectedCall, long used, long expectedEnergy) {
            List<String> wrong = new ArrayList<>();
            if (call != expectedCall) {
                wrong.add("finished on tick " + call + " instead of " + expectedCall);
            }
            if (used != expectedEnergy) {
                wrong.add("used " + used + " J instead of " + expectedEnergy);
            }
            List<String> outputs = new ItemTally().addAll(contentsOf(machine.getOutputSlots())).changesSince(new ItemTally().addAll(recipe.getOutput()));
            if (!outputs.isEmpty()) {
                wrong.add("put out " + String.join(", ", outputs) + " against its recipe");
            }
            return wrong.isEmpty() ? null : String.join("; ", wrong);
        }

        @Nullable
        private String burnFuel(AGenerator generator, MachineFuel fuel) {
            try {
                generator.getMachineProcessor().endOperation(location);
                clear(generator.getInputSlots());
                clear(generator.getOutputSlots());
                if (!fill(new ItemStack[] {fuel.getInput()})) {
                    return "its fuel does not fit its input slots";
                }
                int ticks = fuel.getTicks();
                long expected = (long) ticks * generator.getEnergyProduction();
                long produced = 0;
                for (int call = 1; call <= ticks + 2; call++) {
                    if (generator.isChargeable()) {
                        generator.setCharge(location, 0);
                    }
                    produced += generator.getGeneratedOutput(location, config());
                    if (call == 1 && hasAny(generator.getInputSlots())) {
                        return "did not take its fuel";
                    }
                }
                List<String> wrong = new ArrayList<>();
                if (produced != expected) {
                    wrong.add("produced " + produced + " J instead of " + expected);
                }
                if (generator.getMachineProcessor().getOperation(location) != null) {
                    wrong.add("was still burning it after the " + (ticks + 2) + " ticks it declares");
                }
                return wrong.isEmpty() ? null : String.join("; ", wrong);
            } catch (RuntimeException | LinkageError crash) {
                return "threw " + Crashes.describe(crash);
            }
        }

        private void record(@Nullable String problem, String subject) {
            if (problem != null) {
                report(subject + ": " + problem);
            }
        }

        private void report(String problem) {
            if (problems++ < REPORTS_PER_MACHINE) {
                context.findings().report(NAME, item.getId(), problem);
            }
        }

        /** Leaves one of every chunk resource, as a machine such as the oil pump takes one for each recipe it runs. */
        private void supplyChunkResources() {
            ResourceManager resources = Slimefun.getGPSNetwork().getResourceManager();
            for (GEOResource resource : Slimefun.getRegistry().getGEOResources().values()) {
                resources.setSupplies(resource, block.getWorld(), block.getX() >> 4, block.getZ() >> 4, 1);
            }
        }

        private Config config() {
            return BlockStorage.getLocationInfo(location);
        }

        /** Puts each stack where cargo would put it. */
        private boolean fill(ItemStack[] stacks) {
            for (ItemStack stack : stacks) {
                if (stack == null) {
                    continue;
                }
                int[] slots = menu.getInputSlots(stack);
                if (slots.length == 0 || menu.pushItem(stack.clone(), slots) != null) {
                    return false;
                }
            }
            return true;
        }

        private void clear(int[] slots) {
            for (int slot : slots) {
                menu.replaceExistingItem(slot, null);
            }
        }

        private boolean hasAny(int[] slots) {
            for (int slot : slots) {
                ItemStack stack = menu.getItemInSlot(slot);
                if (stack != null && stack.getAmount() > 0) {
                    return true;
                }
            }
            return false;
        }

        private ItemStack[] contentsOf(int[] slots) {
            ItemStack[] contents = new ItemStack[slots.length];
            for (int i = 0; i < slots.length; i++) {
                contents[i] = menu.getItemInSlot(slots[i]);
            }
            return contents;
        }
    }

    /**
     * Whether the machine replaces how it ticks or finds a recipe, as machines that charge, enchant or disenchant
     * do; such a machine may declare no recipes at all.
     */
    private static boolean runsItsOwnTicks(@Nonnull AContainer machine) {
        return overrides(machine, "tick", Block.class) || overrides(machine, "findNextRecipe", BlockMenu.class);
    }

    private static boolean overrides(@Nonnull AContainer machine, @Nonnull String method, @Nonnull Class<?> parameter) {
        for (Class<?> type = machine.getClass(); type != AContainer.class; type = type.getSuperclass()) {
            try {
                type.getDeclaredMethod(method, parameter);
                return true;
            } catch (NoSuchMethodException notHere) {
                // keep walking up
            }
        }
        return false;
    }

    @Nonnull
    private static String describeStacks(ItemStack[] stacks) {
        List<String> names = new ArrayList<>();
        for (ItemStack stack : stacks) {
            if (stack != null) {
                SlimefunItem slimefunItem = SlimefunItem.getByItem(stack);
                names.add(stack.getAmount() + " " + (slimefunItem != null ? slimefunItem.getId() : stack.getType().name()));
            }
        }
        return names.isEmpty() ? "nothing" : String.join(" + ", names);
    }
}
