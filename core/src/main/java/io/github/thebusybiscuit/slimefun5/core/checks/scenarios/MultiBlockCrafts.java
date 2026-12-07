package io.github.thebusybiscuit.slimefun5.core.checks.scenarios;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;

import io.github.thebusybiscuit.slimefun5.api.events.MultiBlockCraftEvent;
import io.github.thebusybiscuit.slimefun5.api.items.SlimefunItem;
import io.github.thebusybiscuit.slimefun5.api.recipes.RecipeType;
import io.github.thebusybiscuit.slimefun5.core.checks.CheckStep;
import io.github.thebusybiscuit.slimefun5.core.checks.sandbox.ItemTally;
import io.github.thebusybiscuit.slimefun5.core.checks.sandbox.Sandbox;
import io.github.thebusybiscuit.slimefun5.core.checks.sandbox.SandboxPlayer;
import io.github.thebusybiscuit.slimefun5.core.machines.VersionItemForms;
import io.github.thebusybiscuit.slimefun5.core.multiblocks.MultiBlockMachine;
import io.github.thebusybiscuit.slimefun5.implementation.Slimefun;
import io.github.thebusybiscuit.slimefun5.utils.SlimefunUtils;
import io.github.thebusybiscuit.slimefun5.utils.compatibility.HandCompat;

/**
 * Crafts every recipe of every enabled {@link MultiBlockMachine} the way a player does: each recipe gets its own
 * built structure and its own researched player, its inputs go where the machine reads them, and every structure
 * of one machine is right-clicked in the same tick, so a machine costs one wait however many recipes it has.
 */
final class MultiBlockCrafts {

    static final int POLL_TICKS = 20;
    static final int CRAFT_TICKS = 600;

    private final Sandbox sandbox;
    private final CraftFindings findings;
    private final StepQueue steps;
    private final CraftSites sites;
    private final List<ResearchedPlayer> crafters = new ArrayList<>();
    private final List<String> notCrafted = new ArrayList<>();
    private int crafted;

    MultiBlockCrafts(@Nonnull Sandbox sandbox, @Nonnull CraftFindings findings, @Nonnull StepQueue steps) {
        this.sandbox = sandbox;
        this.findings = findings;
        this.steps = steps;
        this.sites = new CraftSites(sandbox, findings);
    }

    /** One recipe of a machine: its inputs as the machine holds them, and its output. */
    private static final class Pair {

        private final ItemStack[] inputs;
        private final ItemStack output;

        private Pair(ItemStack[] inputs, ItemStack output) {
            this.inputs = inputs;
            this.output = output;
        }
    }

    /** How many recipes consumed their inputs and added their declared output. */
    int crafted() {
        return crafted;
    }

    /**
     * The enabled machines that show recipes but hold none this check can craft.
     *
     * @implNote The Table Saw and the Automated Panning Machine show recipes through their own
     *           {@code getDisplayRecipes()}, which {@code MultiBlockMachine.load()} never reads, so their
     *           {@code getRecipes()} stays empty.
     */
    @Nonnull
    List<String> notCrafted() {
        return notCrafted;
    }

    /**
     * Reports the items of {@code types} that are not among their machine's recipes, and plans the batches that
     * craft every enabled machine's recipes.
     */
    @Nonnull
    List<CheckStep> plan(@Nonnull Map<RecipeType, List<SlimefunItem>> types) {
        Map<MultiBlockMachine, String> typeKeys = new HashMap<>();
        for (Map.Entry<RecipeType, List<SlimefunItem>> type : types.entrySet()) {
            MultiBlockMachine machine = (MultiBlockMachine) type.getKey().getMachine();
            typeKeys.putIfAbsent(machine, type.getKey().getKey().toString());
            reportMissing(machine, type.getKey(), type.getValue());
        }
        List<MultiBlockMachine> machines = machinesWithRecipes();
        notCrafted.addAll(machinesOnlyShowingRecipes());
        if (machines.isEmpty()) {
            return Collections.emptyList();
        }
        List<CheckStep> planned = new ArrayList<>();
        planned.add(() -> {
            joinCrafters(largestRecipeCount(machines));
            return 0;
        });
        planned.add(steps.repeating(() -> allCraftersReady() ? 0 : 1));
        for (MultiBlockMachine machine : machines) {
            new Batch(machine, typeKeys.getOrDefault(machine, machine.getId())).planInto(planned);
        }
        planned.add(() -> {
            crafters.forEach(crafter -> sandbox.quit(crafter.player()));
            return 0;
        });
        return planned;
    }

    private void reportMissing(MultiBlockMachine machine, RecipeType type, List<SlimefunItem> items) {
        List<Pair> pairs = pairsOf(machine);
        for (SlimefunItem item : items) {
            ItemStack[] inputs = copies(item.getRecipe());
            ItemStack[] output = {copy(item.getRecipeOutput())};
            if (!VersionItemForms.resolve(inputs, output) || !isAmong(inputs, output[0], pairs)) {
                findings.report(machine.getId(), item.getId() + " via " + type.getKey(), "is not among " + machine.getId() + "'s recipes");
            }
        }
    }

    private static boolean isAmong(ItemStack[] inputs, ItemStack output, List<Pair> pairs) {
        for (Pair pair : pairs) {
            if (sameStack(pair.output, output) && sameInputs(pair.inputs, inputs)) {
                return true;
            }
        }
        return false;
    }

    private static List<MultiBlockMachine> machinesWithRecipes() {
        List<MultiBlockMachine> machines = new ArrayList<>();
        for (SlimefunItem item : Slimefun.getRegistry().getEnabledSlimefunItems()) {
            if (item instanceof MultiBlockMachine && !((MultiBlockMachine) item).getRecipes().isEmpty()) {
                machines.add((MultiBlockMachine) item);
            }
        }
        return machines;
    }

    private static List<String> machinesOnlyShowingRecipes() {
        List<String> ids = new ArrayList<>();
        for (SlimefunItem item : Slimefun.getRegistry().getEnabledSlimefunItems()) {
            if (item instanceof MultiBlockMachine) {
                MultiBlockMachine machine = (MultiBlockMachine) item;
                if (machine.getRecipes().isEmpty() && !machine.getDisplayRecipes().isEmpty()) {
                    ids.add(machine.getId());
                }
            }
        }
        return ids;
    }

    private static int largestRecipeCount(List<MultiBlockMachine> machines) {
        int largest = 0;
        for (MultiBlockMachine machine : machines) {
            largest = Math.max(largest, pairsOf(machine).size());
        }
        return largest;
    }

    private void joinCrafters(int count) {
        for (int index = 0; index < count; index++) {
            crafters.add(ResearchedPlayer.join(sandbox, "crafter_" + index, "en_us"));
        }
    }

    private boolean allCraftersReady() {
        for (ResearchedPlayer crafter : crafters) {
            if (!crafter.isReady()) {
                return false;
            }
        }
        return true;
    }

    private static List<Pair> pairsOf(MultiBlockMachine machine) {
        List<ItemStack[]> recipes = machine.getRecipes();
        List<Pair> pairs = new ArrayList<>();
        for (int index = 0; index + 1 < recipes.size(); index += 2) {
            pairs.add(new Pair(recipes.get(index), recipes.get(index + 1)[0]));
        }
        return pairs;
    }

    /** One machine's recipes, each crafted at its own site by its own player, all clicked in the same tick. */
    private final class Batch {

        private final MultiBlockMachine machine;
        private final String typeKey;
        private final List<Pair> pairs;
        private final List<Craft> crafts = new ArrayList<>();
        private final CraftRecord record = new CraftRecord();
        private int waited;

        Batch(MultiBlockMachine machine, String typeKey) {
            this.machine = machine;
            this.typeKey = typeKey;
            this.pairs = pairsOf(machine);
        }

        void planInto(List<CheckStep> planned) {
            planned.add(guarded(this::build));
            planned.add(guarded(this::click));
            planned.add(steps.repeating(guarded(this::awaitOutputs)));
        }

        /**
         * {@code step}, which on a crash also stops recording crafts; {@link CraftSites#clearingAfterACrash} clears the
         * sites.
         */
        private CheckStep guarded(CheckStep step) {
            return sites.clearingAfterACrash(() -> {
                boolean finished = false;
                try {
                    int wait = step.run();
                    finished = true;
                    return wait;
                } finally {
                    if (!finished) {
                        HandlerList.unregisterAll(record);
                    }
                }
            });
        }

        private int build() {
            findings.describe(machine.getId() + ": building");
            Bukkit.getPluginManager().registerEvents(record, Slimefun.instance());
            for (int index = 0; index < pairs.size(); index++) {
                SandboxPlayer player = crafters.get(index).player();
                player.player().getInventory().clear();
                player.messages().clear();
                CraftSites.CraftSite site = sites.build(machine, index, player);
                if (site != null) {
                    crafts.add(new Craft(pairs.get(index), site, player));
                }
            }
            return CraftSites.BUILD_TICKS;
        }

        private int click() {
            findings.describe(machine.getId() + ": clicking");
            crafts.removeIf(craft -> !sites.stands(craft.site));
            for (Craft craft : crafts) {
                craft.load();
            }
            for (Craft craft : crafts) {
                craft.player.rightClick(craft.site.clicked(), craft.site.machine().getMultiBlock().getTriggerBlock());
            }
            return 0;
        }

        private int awaitOutputs() {
            findings.describe(machine.getId() + ": awaiting outputs");
            if (waited < CRAFT_TICKS && !everySiteMadeItsOutput()) {
                waited += POLL_TICKS;
                return POLL_TICKS;
            }
            HandlerList.unregisterAll(record);
            for (Craft craft : crafts) {
                judge(craft);
            }
            sites.clearAll();
            return 0;
        }

        /**
         * Whether every site added the output the judge accepts.
         *
         * @implNote Not merely anything added: a machine that consumes at the click and delivers later, as the Magic
         *           Workbench and the Armor Forge do, leaves the empty bucket of a bucket input at once.
         */
        private boolean everySiteMadeItsOutput() {
            for (Craft craft : crafts) {
                if (!madeExpectedOutput(craft.pair, craft.produced())) {
                    return false;
                }
            }
            return true;
        }

        /**
         * Reports what the site's craft got wrong, or counts it crafted.
         *
         * @implNote A site passes when its inputs are consumed and its declared output was added in its declared
         *           amount; anything else it added is not judged, because machines add more by design: the Ore
         *           Washer adds a stone chunk to every sifted ore it washes, and a crafting table leaves the empty
         *           bucket or bottle of a bucket or potion it consumed.
         */
        private void judge(Craft craft) {
            String subject = itemName(craft.pair.output) + " via " + typeKey;
            List<String> problems = new ArrayList<>();
            Map<ItemStack, Long> produced = craft.produced();
            if (produced.isEmpty()) {
                problems.add(machine.getId() + " crafted nothing from its declared inputs, telling the player " + told(craft.player));
            } else if (!madeExpectedOutput(craft.pair, produced)) {
                problems.add(wrongOutput(craft.pair, produced));
            } else {
                problems.addAll(craft.inputProblems());
            }
            for (String other : record.machinesFor(craft.player.player().getUniqueId())) {
                if (!other.equals(machine.getId())) {
                    problems.add("was also crafted by " + other);
                }
            }
            if (problems.isEmpty()) {
                crafted++;
            }
            for (String problem : problems) {
                findings.report(machine.getId(), subject, problem);
            }
        }

        /** Whether the machine added the pair's output, or the output of a recipe with the very same inputs. */
        private boolean madeExpectedOutput(Pair pair, Map<ItemStack, Long> produced) {
            for (Pair candidate : pairs) {
                if ((candidate == pair || sameInputs(candidate.inputs, pair.inputs)) && hasMade(produced, candidate.output)) {
                    return true;
                }
            }
            return false;
        }

        private String wrongOutput(Pair pair, Map<ItemStack, Long> produced) {
            String problem = "crafted " + describe(produced) + " instead of " + pair.output.getAmount() + " " + itemName(pair.output);
            Pair winner = recipeThatWon(pair, produced);
            return winner == null ? problem : problem + ": the same inputs match " + itemName(winner.output) + " first";
        }

        /** Another recipe of this machine whose output was added and whose inputs the pair's inputs hold. */
        @Nullable
        private Pair recipeThatWon(Pair pair, Map<ItemStack, Long> produced) {
            for (Pair candidate : pairs) {
                if (candidate != pair && hasMade(produced, candidate.output) && holdsEveryKind(pair.inputs, candidate.inputs)) {
                    return candidate;
                }
            }
            return null;
        }
    }

    /** One recipe at its site: who crafts it and what the site held once its inputs were in place. */
    private final class Craft {

        private final Pair pair;
        private final CraftSites.CraftSite site;
        private final SandboxPlayer player;
        private ItemTally before;

        Craft(Pair pair, CraftSites.CraftSite site, SandboxPlayer player) {
            this.pair = pair;
            this.site = site;
            this.player = player;
        }

        /**
         * Puts the inputs where the machine reads them: recipe index {@code i} in dispenser slot {@code i}, or the
         * single input in the main hand of a structure with no dispenser.
         */
        void load() {
            Block dispenser = site.dispenser();
            if (dispenser == null) {
                HandCompat.setMainHand(player.player().getInventory(), firstPresent(pair.inputs));
            } else {
                Inventory inventory = ((InventoryHolder) dispenser.getState()).getInventory();
                inventory.clear();
                for (int slot = 0; slot < Math.min(pair.inputs.length, inventory.getSize()); slot++) {
                    if (isPresent(pair.inputs[slot])) {
                        inventory.setItem(slot, pair.inputs[slot].clone());
                    }
                }
            }
            before = tally();
        }

        /** Every kind the site holds more of than before the click, with how many more. */
        Map<ItemStack, Long> produced() {
            Map<ItemStack, Long> produced = new LinkedHashMap<>();
            ItemTally after = tally();
            for (ItemStack kind : after.kinds()) {
                long added = after.countOf(kind) - before.countOf(kind);
                if (added > 0) {
                    produced.put(kind, added);
                }
            }
            return produced;
        }

        List<String> inputProblems() {
            ItemTally declared = new ItemTally().addAll(pair.inputs);
            ItemTally after = tally();
            List<String> problems = new ArrayList<>();
            for (ItemStack kind : before.kinds()) {
                long taken = before.countOf(kind) - after.countOf(kind);
                long expected = declared.countOf(kind);
                if (taken < expected) {
                    problems.add("left " + (expected - taken) + " " + itemName(kind) + " of its inputs");
                } else if (taken > expected) {
                    problems.add("took " + (taken - expected) + " " + itemName(kind) + " it does not declare");
                }
            }
            return problems;
        }

        /**
         * What the player holds, every container of the structure and the items dropped around it.
         *
         * @implNote A drop in the sandbox world is kept as a stack where it fell, never as an item entity.
         */
        private ItemTally tally() {
            ItemTally tally = new ItemTally().addAll(player.player().getInventory().getContents());
            for (Block cell : site.cells()) {
                BlockState state = cell.getState();
                if (state instanceof InventoryHolder) {
                    tally.addAll(((InventoryHolder) state).getInventory().getContents());
                }
            }
            Location middle = site.center().getLocation().add(0.5, 0.5, 0.5);
            return tally.addAll(sandbox.world().dropsNear(middle, CraftSites.DROP_REACH));
        }
    }

    /** Which machines raised a craft for which player while a batch runs. */
    static final class CraftRecord implements Listener {

        private final Map<UUID, Set<String>> machinesByPlayer = new HashMap<>();

        @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
        public void onCraft(MultiBlockCraftEvent event) {
            machinesByPlayer.computeIfAbsent(event.getPlayer().getUniqueId(), unused -> new LinkedHashSet<>()).add(event.getMachine().getId());
        }

        Set<String> machinesFor(UUID player) {
            return machinesByPlayer.getOrDefault(player, Collections.emptySet());
        }
    }

    private static boolean hasMade(Map<ItemStack, Long> produced, ItemStack output) {
        for (Map.Entry<ItemStack, Long> made : produced.entrySet()) {
            if (made.getValue() == output.getAmount() && SlimefunUtils.isItemSimilar(made.getKey(), output, true, false)) {
                return true;
            }
        }
        return false;
    }

    /** Whether every present stack of {@code other} is of a kind {@code inputs} also holds. */
    private static boolean holdsEveryKind(ItemStack[] inputs, ItemStack[] other) {
        for (ItemStack wanted : other) {
            if (isPresent(wanted) && !holdsKind(inputs, wanted)) {
                return false;
            }
        }
        return true;
    }

    private static boolean holdsKind(ItemStack[] inputs, ItemStack wanted) {
        for (ItemStack input : inputs) {
            if (isPresent(input) && SlimefunUtils.isItemSimilar(input, wanted, true, false)) {
                return true;
            }
        }
        return false;
    }

    /** Whether both hold the same stacks in the same slots, as a shaped recipe is laid out. */
    private static boolean sameInputs(ItemStack[] first, ItemStack[] second) {
        for (int slot = 0; slot < Math.max(first.length, second.length); slot++) {
            ItemStack one = slot < first.length ? first[slot] : null;
            ItemStack other = slot < second.length ? second[slot] : null;
            if (isPresent(one) != isPresent(other) || (isPresent(one) && !sameStack(one, other))) {
                return false;
            }
        }
        return true;
    }

    private static boolean sameStack(@Nullable ItemStack first, @Nullable ItemStack second) {
        return first != null && second != null && first.getAmount() == second.getAmount() && SlimefunUtils.isItemSimilar(first, second, true, false);
    }

    private static String describe(Map<ItemStack, Long> produced) {
        List<String> parts = new ArrayList<>();
        for (Map.Entry<ItemStack, Long> made : produced.entrySet()) {
            parts.add(made.getValue() + " " + itemName(made.getKey()));
        }
        return String.join(" and ", parts);
    }

    /** The Slimefun item's id, or the material of a vanilla item. */
    private static String itemName(ItemStack item) {
        SlimefunItem slimefunItem = SlimefunItem.getByItem(item);
        return slimefunItem == null ? item.getType().name() : slimefunItem.getId();
    }

    private static String told(SandboxPlayer player) {
        List<String> plain = new ArrayList<>();
        for (String message : player.messages()) {
            plain.add(ChatColor.stripColor(message));
        }
        return plain.toString();
    }

    @Nullable
    private static ItemStack firstPresent(ItemStack[] stacks) {
        for (ItemStack stack : stacks) {
            if (isPresent(stack)) {
                return stack.clone();
            }
        }
        return null;
    }

    private static ItemStack[] copies(ItemStack[] stacks) {
        ItemStack[] copies = new ItemStack[stacks.length];
        for (int index = 0; index < stacks.length; index++) {
            copies[index] = copy(stacks[index]);
        }
        return copies;
    }

    @Nullable
    private static ItemStack copy(@Nullable ItemStack stack) {
        return stack == null ? null : stack.clone();
    }

    private static boolean isPresent(@Nullable ItemStack stack) {
        return stack != null && stack.getType() != Material.AIR;
    }
}
