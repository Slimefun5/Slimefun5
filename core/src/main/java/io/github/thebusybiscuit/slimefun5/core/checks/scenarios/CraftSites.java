package io.github.thebusybiscuit.slimefun5.core.checks.scenarios;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Item;
import org.bukkit.scheduler.BukkitTask;

import io.github.thebusybiscuit.slimefun5.core.checks.CheckStep;
import io.github.thebusybiscuit.slimefun5.core.checks.sandbox.Sandbox;
import io.github.thebusybiscuit.slimefun5.core.checks.sandbox.SandboxPlayer;
import io.github.thebusybiscuit.slimefun5.core.multiblocks.MultiBlock;
import io.github.thebusybiscuit.slimefun5.core.multiblocks.MultiBlockAssembler;
import io.github.thebusybiscuit.slimefun5.core.multiblocks.MultiBlockMachine;
import io.github.thebusybiscuit.slimefun5.core.multiblocks.MultiBlockOwnership;
import io.github.thebusybiscuit.slimefun5.implementation.Slimefun;

import me.mrCookieSlime.Slimefun.api.BlockStorage;

/**
 * Where {@code recipe-craft} builds the structures it crafts in: a grid in the sandbox world clear of
 * {@link MachinePlacement}'s, one row per multiblock machine, and the altar sites after it. Every site it builds
 * it also clears, after a crash too.
 */
final class CraftSites {

    /**
     * How long a site takes to stand after {@link #build}.
     *
     * @implNote {@link MultiBlockAssembler#assembleAround} places one cell every two ticks, nine cells at most.
     */
    static final int BUILD_TICKS = 2 * 9 + 1;

    /** How far from a site's centre a drop still belongs to it: further lies nearer the next site, four blocks over. */
    static final double DROP_REACH = 2;

    private static final int Y = 65;
    private static final int MULTIBLOCK_Z = 256;
    private static final int MACHINE_ROW_SPACING = 8;
    private static final int SITE_SPACING = 4;
    private static final int ALTAR_Z = 1024;
    private static final int ALTAR_SPACING = 8;
    private static final int ALTARS_PER_ROW = 32;
    private static final double ITEM_REACH = 3;

    private final Sandbox sandbox;
    private final CraftFindings findings;
    private final Map<String, Integer> machineRows = new HashMap<>();
    private final Set<String> unbuildable = new HashSet<>();
    private final Set<CraftSite> standing = new LinkedHashSet<>();

    CraftSites(@Nonnull Sandbox sandbox, @Nonnull CraftFindings findings) {
        this.sandbox = sandbox;
        this.findings = findings;
    }

    /** One multiblock structure built in the sandbox, with the blocks a craft there needs. */
    static final class CraftSite {

        private final MultiBlockMachine machine;
        private final Block center;
        private final Block dispenser;
        private final List<Block> cells;
        private final List<Block> blocks;
        private final List<BukkitTask> placements;

        private CraftSite(MultiBlockMachine machine, Block center, Block dispenser, List<Block> cells, List<Block> blocks, List<BukkitTask> placements) {
            this.machine = machine;
            this.center = center;
            this.dispenser = dispenser;
            this.cells = Collections.unmodifiableList(cells);
            this.blocks = Collections.unmodifiableList(blocks);
            this.placements = placements;
        }

        @Nonnull
        MultiBlockMachine machine() {
            return machine;
        }

        /** The structure's centre cell, layout index 4. */
        @Nonnull
        Block center() {
            return center;
        }

        /**
         * The block a player right-clicks to use the machine.
         *
         * @implNote {@code MultiBlockListener} finds the centre as the clicked block offset by the trigger face.
         */
        @Nonnull
        Block clicked() {
            return center.getRelative(machine.getMultiBlock().getTriggerBlock().getOppositeFace());
        }

        /** The structure's dispenser cell, null for a structure without one. */
        @Nullable
        Block dispenser() {
            return dispenser;
        }

        /** Every cell of the structure, whether building placed it or it stood there already. */
        @Nonnull
        List<Block> cells() {
            return cells;
        }

        /** The blocks building this site placed. */
        @Nonnull
        List<Block> blocks() {
            return blocks;
        }
    }

    /**
     * Builds {@code machine}'s structure at its {@code index}th site, as a player placing the machine does. The
     * structure stands {@link #BUILD_TICKS} later, which {@link #stands} confirms.
     *
     * @return the site, or null when the build was refused, which is reported once per machine
     */
    @Nullable
    CraftSite build(@Nonnull MultiBlockMachine machine, int index, @Nonnull SandboxPlayer builder) {
        MultiBlock multiBlock = machine.getMultiBlock();
        Material[] layout = multiBlock.getStructure();
        Block center = siteAt(machine, index);
        Block[] cells = MultiBlockAssembler.cellsAround(center, builder.player());
        List<Block> placed = emptyCells(layout, cells);
        int messagesBefore = builder.messages().size();
        List<BukkitTask> placements = MultiBlockAssembler.scheduleAround(layout, multiBlock.getCustomBlocks(), center, builder.player());
        if (placements == null) {
            reportUnbuildable(machine, toldBuilder(builder.messages().subList(messagesBefore, builder.messages().size())));
            return null;
        }
        CraftSite site = new CraftSite(machine, center, dispenserOf(layout, cells), structureCells(layout, cells), placed, placements);
        standing.add(site);
        return site;
    }

    /** Whether the site's structure is what its machine recognises, reported once per machine when it is not. */
    boolean stands(@Nonnull CraftSite site) {
        if (site.machine.getMultiBlock().matches(site.center)) {
            return true;
        }
        reportUnbuildable(site.machine, "the built structure does not match");
        return false;
    }

    /**
     * Stops the site's build if it is still queued, then removes its blocks, their block data, the items dropped
     * around it, as entities or as the sandbox world's drops, and its ownership.
     *
     * @implNote Block data is deleted at once, as the ticker deletes it, rather than queued for the ticker with
     *           {@link BlockStorage#clearBlockInfo}: a queued delete would leave the data after this returns and
     *           wipe a custom block built on the same cell before the ticker ran.
     */
    void clear(@Nonnull CraftSite site) {
        standing.remove(site);
        site.placements.forEach(BukkitTask::cancel);
        MultiBlockOwnership ownership = Slimefun.getMultiBlockOwnership();
        ownership.clear(MultiBlockOwnership.ownershipKey(site.center));
        if (site.dispenser != null) {
            ownership.clear(site.dispenser.getLocation());
        }
        for (Block block : site.blocks) {
            if (BlockStorage.hasBlockInfo(block)) {
                BlockStorage.deleteLocationInfoUnsafely(block.getLocation(), true);
            }
            block.setType(Material.AIR);
        }
        removeItemsAround(site.center);
    }

    /**
     * {@code step}, clearing every site still standing when it throws, as the check ends there.
     *
     * @implNote The clear cancels the placements a build still has queued rather than clearing again once they
     *           land: the sandbox closes in the tick of the crash, and a sandbox reopened before then builds
     *           at the same cells, which a late clear would remove.
     */
    @Nonnull
    CheckStep clearingAfterACrash(@Nonnull CheckStep step) {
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

    void clearAll() {
        for (CraftSite site : new ArrayList<>(standing)) {
            clear(site);
        }
    }

    /** The centre of the {@code index}th Ancient Altar site. */
    @Nonnull
    Block altarAt(int index) {
        return sandbox.world().blockAt((index % ALTARS_PER_ROW) * ALTAR_SPACING, Y, ALTAR_Z + (index / ALTARS_PER_ROW) * ALTAR_SPACING);
    }

    private Block siteAt(MultiBlockMachine machine, int index) {
        Integer row = machineRows.get(machine.getId());
        if (row == null) {
            row = machineRows.size();
            machineRows.put(machine.getId(), row);
        }
        return sandbox.world().blockAt(index * SITE_SPACING, Y, MULTIBLOCK_Z + row * MACHINE_ROW_SPACING);
    }

    private void reportUnbuildable(MultiBlockMachine machine, String reason) {
        if (unbuildable.add(machine.getId())) {
            findings.report(machine.getId(), machine.getId(), machine.getId() + "'s structure cannot be built on this version: " + reason);
        }
    }

    private void removeItemsAround(Block center) {
        Location middle = center.getLocation().add(0.5, 0.5, 0.5);
        sandbox.world().removeDropsNear(middle, DROP_REACH);
        for (Entity entity : center.getWorld().getNearbyEntities(middle, ITEM_REACH, ITEM_REACH, ITEM_REACH)) {
            if (entity instanceof Item) {
                entity.remove();
            }
        }
    }

    private static List<Block> structureCells(Material[] layout, Block[] cells) {
        List<Block> structure = new ArrayList<>();
        for (int index = 0; index < layout.length; index++) {
            if (layout[index] != null) {
                structure.add(cells[index]);
            }
        }
        return structure;
    }

    /** The cells of {@code layout} that are empty now, which are the ones building it places. */
    private static List<Block> emptyCells(Material[] layout, Block[] cells) {
        List<Block> empty = new ArrayList<>();
        for (int index = 0; index < layout.length; index++) {
            if (layout[index] != null && cells[index].isEmpty()) {
                empty.add(cells[index]);
            }
        }
        return empty;
    }

    @Nullable
    private static Block dispenserOf(Material[] layout, Block[] cells) {
        for (int index = 0; index < layout.length; index++) {
            if (layout[index] == Material.DISPENSER) {
                return cells[index];
            }
        }
        return null;
    }

    private static String toldBuilder(List<String> messages) {
        return messages.isEmpty() ? "the builder was told nothing" : String.join(" ", messages);
    }
}
