package io.github.thebusybiscuit.slimefun5.core.checks.scenarios;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;

import io.github.thebusybiscuit.slimefun5.api.items.SlimefunItem;
import io.github.thebusybiscuit.slimefun5.api.recipes.RecipeType;
import io.github.thebusybiscuit.slimefun5.core.checks.CheckStep;
import io.github.thebusybiscuit.slimefun5.core.checks.sandbox.ItemTally;
import io.github.thebusybiscuit.slimefun5.core.checks.sandbox.Sandbox;
import io.github.thebusybiscuit.slimefun5.core.checks.sandbox.SandboxPlayer;
import io.github.thebusybiscuit.slimefun5.implementation.SlimefunItems;
import io.github.thebusybiscuit.slimefun5.implementation.items.altar.AltarRecipe;
import io.github.thebusybiscuit.slimefun5.implementation.items.altar.AncientAltar;
import io.github.thebusybiscuit.slimefun5.implementation.items.altar.AncientPedestal;
import io.github.thebusybiscuit.slimefun5.implementation.listeners.AncientAltarListener;
import io.github.thebusybiscuit.slimefun5.utils.compatibility.HandCompat;

import me.mrCookieSlime.Slimefun.api.BlockStorage;

/**
 * Performs every Ancient Altar ritual the way a player does: each recipe gets its own altar and eight pedestals,
 * placed through real block placements, and its own researched player, who lays each input on its pedestal and
 * starts the ritual with the catalyst. Every ritual starts in the same tick, so all of them cost one wait.
 */
final class AltarRituals {

    /** Pedestals stand three blocks from their altar; the next altar's stand five away. */
    static final double ALTAR_REACH = 4;
    private static final int RITUAL_STEPS = 36;
    private static final int MARGIN_TICKS = 20;
    private static final int HOTBAR_SIZE = 9;
    private static final int STORAGE_SIZE = 36;

    private final Sandbox sandbox;
    private final CraftFindings findings;
    private final StepQueue steps;
    private final CraftSites grid;
    private final List<ResearchedPlayer> crafters = new ArrayList<>();
    private final List<Ritual> rituals = new ArrayList<>();
    private final List<Ritual> standing = new ArrayList<>();
    private int crafted;

    AltarRituals(@Nonnull Sandbox sandbox, @Nonnull CraftFindings findings, @Nonnull StepQueue steps) {
        this.sandbox = sandbox;
        this.findings = findings;
        this.steps = steps;
        this.grid = new CraftSites(sandbox, findings);
    }

    /** How many rituals consumed their inputs and dropped their declared output. */
    int crafted() {
        return crafted;
    }

    /** Plans the rituals of every recipe of the enabled altar, when items use one of {@code types}. */
    @Nonnull
    List<CheckStep> plan(@Nonnull Map<RecipeType, List<SlimefunItem>> types) {
        if (types.isEmpty()) {
            return Collections.emptyList();
        }
        AncientAltar altar = SlimefunItems.ANCIENT_ALTAR.getItem(AncientAltar.class);
        AncientPedestal pedestal = SlimefunItems.ANCIENT_PEDESTAL.getItem(AncientPedestal.class);
        String typeKey = types.keySet().iterator().next().getKey().toString();
        if (altar == null || altar.isDisabled() || pedestal == null || pedestal.isDisabled()) {
            findings.report(SlimefunItems.ANCIENT_ALTAR.getItemId(), typeKey, "items use this type, but the ancient altar or its pedestal is not enabled");
            return Collections.emptyList();
        }
        List<AltarRecipe> recipes = altar.getRecipes();
        if (recipes.isEmpty()) {
            return Collections.emptyList();
        }
        List<CheckStep> planned = new ArrayList<>();
        planned.add(() -> {
            for (int index = 0; index < recipes.size(); index++) {
                crafters.add(ResearchedPlayer.join(sandbox, "altar_crafter_" + index, "en_us"));
            }
            return 0;
        });
        planned.add(steps.repeating(() -> allCraftersReady() ? 0 : 1));
        planned.add(clearingAfterACrash(() -> build(altar, pedestal, recipes, typeKey)));
        planned.add(clearingAfterACrash(() -> perform(altar)));
        planned.add(clearingAfterACrash(this::judgeAll));
        planned.add(() -> {
            crafters.forEach(crafter -> sandbox.quit(crafter.player()));
            return 0;
        });
        return planned;
    }

    private boolean allCraftersReady() {
        for (ResearchedPlayer crafter : crafters) {
            if (!crafter.isReady()) {
                return false;
            }
        }
        return true;
    }

    /**
     * {@code step}, clearing every altar still standing when it throws, as the check ends there.
     *
     * @implNote A ritual already started keeps its own scheduled task, which core gives no handle to; with its
     *           pedestal items cleared, it aborts at its next pedestal check and drops nothing.
     */
    private CheckStep clearingAfterACrash(CheckStep step) {
        return () -> {
            boolean finished = false;
            try {
                int wait = step.run();
                finished = true;
                return wait;
            } finally {
                if (!finished) {
                    clearAll();
                }
            }
        };
    }

    private int build(AncientAltar altar, AncientPedestal pedestal, List<AltarRecipe> recipes, String typeKey) {
        findings.describe(altar.getId() + ": building");
        for (int index = 0; index < recipes.size(); index++) {
            SandboxPlayer player = crafters.get(index).player();
            player.player().getInventory().clear();
            player.messages().clear();
            Ritual ritual = new Ritual(recipes.get(index), grid.altarAt(index), player, typeKey);
            standing.add(ritual);
            if (!ritual.place(altar, pedestal)) {
                findings.report(altar.getId(), altar.getId(), altar.getId() + "'s structure cannot be built on this version: " + toldOrNothing(player));
                return 0;
            }
            rituals.add(ritual);
        }
        return 0;
    }

    private int perform(AncientAltar altar) {
        findings.describe(altar.getId() + ": performing rituals");
        for (Ritual ritual : rituals) {
            ritual.start();
        }
        return rituals.isEmpty() ? 0 : RITUAL_STEPS * altar.getStepDelay() + MARGIN_TICKS;
    }

    private int judgeAll() {
        findings.describe(SlimefunItems.ANCIENT_ALTAR.getItemId() + ": judging rituals");
        for (Ritual ritual : rituals) {
            ritual.judge();
        }
        clearAll();
        return 0;
    }

    private void clearAll() {
        for (Ritual ritual : new ArrayList<>(standing)) {
            ritual.clear();
        }
    }

    private static String toldOrNothing(SandboxPlayer player) {
        return player.messages().isEmpty() ? "the builder was told nothing" : String.join(" ", player.messages());
    }

    /** One recipe at its altar: where it stands, who performs it and what was handed to them. */
    private final class Ritual {

        private final AltarRecipe recipe;
        private final Block altarBlock;
        private final List<Block> pedestals;
        private final SandboxPlayer player;
        private final String typeKey;
        private final ItemStack[] declared;
        private final List<Block> placed = new ArrayList<>();

        Ritual(AltarRecipe recipe, Block altarBlock, SandboxPlayer player, String typeKey) {
            this.recipe = recipe;
            this.altarBlock = altarBlock;
            this.pedestals = AncientAltarListener.pedestalCells(altarBlock);
            this.player = player;
            this.typeKey = typeKey;
            List<ItemStack> inputs = new ArrayList<>(recipe.getInput());
            inputs.add(recipe.getCatalyst());
            this.declared = inputs.toArray(new ItemStack[0]);
        }

        /** Places the altar and its pedestals as the player would, each through a real block placement. */
        boolean place(AncientAltar altar, AncientPedestal pedestal) {
            if (!placeOne(altarBlock, altar)) {
                return false;
            }
            for (Block cell : pedestals) {
                if (!placeOne(cell, pedestal)) {
                    return false;
                }
            }
            return true;
        }

        private boolean placeOne(Block cell, SlimefunItem item) {
            ItemStack stack = item.getItem().clone();
            if (!player.place(cell, BlockFace.DOWN, stack, stack.getType())) {
                return false;
            }
            placed.add(cell);
            return BlockStorage.check(cell) == item;
        }

        /** Lays input {@code i} on pedestal {@code i}, then right-clicks the altar with the catalyst. */
        void start() {
            for (int index = 0; index < pedestals.size(); index++) {
                ItemStack input = recipe.getInput().get(index);
                if (isPresent(input)) {
                    hold(input);
                    player.rightClick(pedestals.get(index), BlockFace.UP);
                }
            }
            hold(recipe.getCatalyst());
            player.rightClick(altarBlock, BlockFace.UP);
        }

        /**
         * Puts {@code item} in the main hand, moving whatever the hand still holds into the inventory first, so a
         * pedestal or altar that left the player's stack is tallied as leaving it.
         */
        private void hold(@Nullable ItemStack item) {
            PlayerInventory inventory = player.player().getInventory();
            ItemStack left = HandCompat.getMainHand(inventory);
            if (isPresent(left)) {
                stash(inventory, left.clone());
            }
            HandCompat.setMainHand(inventory, isPresent(item) ? item.clone() : null);
        }

        /** Puts {@code item} in the first empty slot above the hotbar, which the hand never holds. */
        private void stash(PlayerInventory inventory, ItemStack item) {
            for (int slot = HOTBAR_SIZE; slot < STORAGE_SIZE; slot++) {
                if (!isPresent(inventory.getItem(slot))) {
                    inventory.setItem(slot, item);
                    return;
                }
            }
            throw new IllegalStateException(player.player().getName() + "'s inventory has no room for " + item);
        }

        /**
         * Reports what the ritual got wrong, or counts it crafted, by the rule {@code recipe-craft} judges every
         * craft by: inputs consumed and the declared output added, whatever else was added.
         */
        void judge() {
            CraftOutcome outcome = new CraftOutcome(new ItemTally().addAll(declared), tally());
            String altarId = SlimefunItems.ANCIENT_ALTAR.getItemId();
            List<String> problems = new ArrayList<>();
            if (outcome.produced().isEmpty()) {
                problems.add(CraftOutcome.craftedNothing(altarId, player));
            } else if (!outcome.hasMade(recipe.getOutput())) {
                problems.add(outcome.wrongOutput(recipe.getOutput()));
            } else {
                problems.addAll(outcome.inputProblems(declared));
            }
            if (problems.isEmpty()) {
                crafted++;
            }
            String subject = CraftOutcome.itemName(recipe.getOutput()) + " via " + typeKey;
            for (String problem : problems) {
                findings.report(altarId, subject, problem);
            }
        }

        /** What the player holds and every item lying on the altar or its pedestals, as the item laid there. */
        private ItemTally tally() {
            ItemTally tally = new ItemTally().addAll(player.player().getInventory().getContents());
            AncientPedestal pedestal = SlimefunItems.ANCIENT_PEDESTAL.getItem(AncientPedestal.class);
            for (Entity entity : itemsAround()) {
                Item item = (Item) entity;
                tally.add(AncientPedestal.testItem(item) ? pedestal.getOriginalItemStack(item) : item.getItemStack());
            }
            return tally;
        }

        private List<Entity> itemsAround() {
            List<Entity> items = new ArrayList<>();
            for (Entity entity : altarBlock.getWorld().getNearbyEntities(middle(), ALTAR_REACH, ALTAR_REACH, ALTAR_REACH)) {
                if (entity instanceof Item) {
                    items.add(entity);
                }
            }
            return items;
        }

        /** Removes the blocks it placed, their block data, every entity around them and the drops recorded there. */
        void clear() {
            standing.remove(this);
            for (Block cell : placed) {
                if (BlockStorage.hasBlockInfo(cell)) {
                    BlockStorage.deleteLocationInfoUnsafely(cell.getLocation(), true);
                }
                cell.setType(Material.AIR);
            }
            for (Entity entity : altarBlock.getWorld().getNearbyEntities(middle(), ALTAR_REACH, ALTAR_REACH, ALTAR_REACH)) {
                if (!(entity instanceof Player)) {
                    entity.remove();
                }
            }
            sandbox.world().removeDropsNear(middle(), ALTAR_REACH);
        }

        private Location middle() {
            return altarBlock.getLocation().add(0.5, 0.5, 0.5);
        }
    }

    private static boolean isPresent(@Nullable ItemStack stack) {
        return stack != null && stack.getType() != Material.AIR;
    }
}
