package io.github.thebusybiscuit.slimefun5.core.checks.sandbox;

import java.util.HashMap;
import java.util.Map;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;

import org.bukkit.Material;
import org.bukkit.block.BlockState;
import org.bukkit.event.inventory.InventoryType;

/**
 * Which block types are vanilla containers on the running server: the block state interface a real server gives
 * such a block, and the inventory it holds.
 *
 * @implNote Resolved by name, because core compiles against the 1.8 API, where {@code Barrel}, {@code BlastFurnace}
 *           and {@code Smoker} do not exist; 1.8's lit furnace is a separate material that is a furnace too.
 */
final class ContainerStates {

    /** A container's state interface and inventory type, both by name. */
    private static final class Kind {

        private final String stateInterface;
        private final String inventoryType;

        Kind(String stateInterface, String inventoryType) {
            this.stateInterface = stateInterface;
            this.inventoryType = inventoryType;
        }
    }

    private static final Map<String, Kind> BY_MATERIAL = new HashMap<>();

    static {
        BY_MATERIAL.put("CHEST", new Kind("Chest", "CHEST"));
        BY_MATERIAL.put("TRAPPED_CHEST", new Kind("Chest", "CHEST"));
        BY_MATERIAL.put("BARREL", new Kind("Barrel", "BARREL"));
        BY_MATERIAL.put("FURNACE", new Kind("Furnace", "FURNACE"));
        BY_MATERIAL.put("BURNING_FURNACE", new Kind("Furnace", "FURNACE"));
        BY_MATERIAL.put("BLAST_FURNACE", new Kind("BlastFurnace", "BLAST_FURNACE"));
        BY_MATERIAL.put("SMOKER", new Kind("Smoker", "SMOKER"));
        BY_MATERIAL.put("DISPENSER", new Kind("Dispenser", "DISPENSER"));
        BY_MATERIAL.put("DROPPER", new Kind("Dropper", "DROPPER"));
        BY_MATERIAL.put("HOPPER", new Kind("Hopper", "HOPPER"));
        BY_MATERIAL.put("BREWING_STAND", new Kind("BrewingStand", "BREWING"));
    }

    private ContainerStates() {}

    /** The state interface a real server gives a block of this type, or null when it is no container here. */
    @Nullable
    static Class<? extends BlockState> stateType(@Nonnull Material type) {
        Kind kind = BY_MATERIAL.get(type.name());
        if (kind == null || inventoryType(type) == null) {
            return null;
        }
        try {
            return Class.forName("org.bukkit.block." + kind.stateInterface).asSubclass(BlockState.class);
        } catch (ClassNotFoundException | ClassCastException absent) {
            return null;
        }
    }

    @Nullable
    static InventoryType inventoryType(@Nonnull Material type) {
        Kind kind = BY_MATERIAL.get(type.name());
        if (kind == null) {
            return null;
        }
        try {
            return InventoryType.valueOf(kind.inventoryType);
        } catch (IllegalArgumentException absent) {
            return null;
        }
    }
}
