package io.github.thebusybiscuit.slimefun5.utils.compatibility;

import static org.bukkit.block.BlockFace.EAST;
import static org.bukkit.block.BlockFace.EAST_NORTH_EAST;
import static org.bukkit.block.BlockFace.EAST_SOUTH_EAST;
import static org.bukkit.block.BlockFace.NORTH;
import static org.bukkit.block.BlockFace.NORTH_EAST;
import static org.bukkit.block.BlockFace.NORTH_NORTH_EAST;
import static org.bukkit.block.BlockFace.NORTH_NORTH_WEST;
import static org.bukkit.block.BlockFace.NORTH_WEST;
import static org.bukkit.block.BlockFace.SOUTH;
import static org.bukkit.block.BlockFace.SOUTH_EAST;
import static org.bukkit.block.BlockFace.SOUTH_SOUTH_EAST;
import static org.bukkit.block.BlockFace.SOUTH_SOUTH_WEST;
import static org.bukkit.block.BlockFace.SOUTH_WEST;
import static org.bukkit.block.BlockFace.WEST;
import static org.bukkit.block.BlockFace.WEST_NORTH_WEST;
import static org.bukkit.block.BlockFace.WEST_SOUTH_WEST;

import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.Rotatable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;

class FloorHeadRotationTest {

    /** The face each skull rotation 0 to 15 reads as from 1.13 ({@code CraftRotatable} in 1.13.2). */
    private static final BlockFace[] MODERN_BY_ROTATION = { SOUTH, SOUTH_SOUTH_WEST, SOUTH_WEST, WEST_SOUTH_WEST, WEST, WEST_NORTH_WEST, NORTH_WEST, NORTH_NORTH_WEST, NORTH, NORTH_NORTH_EAST, NORTH_EAST, EAST_NORTH_EAST, EAST, EAST_SOUTH_EAST, SOUTH_EAST, SOUTH_SOUTH_EAST };

    /** The face each skull rotation 0 to 15 reads as below 1.13 ({@code CraftSkull#getBlockFace(byte)} in 1.8.8). */
    private static final BlockFace[] LEGACY_BY_ROTATION = { NORTH, NORTH_NORTH_EAST, NORTH_EAST, EAST_NORTH_EAST, EAST, EAST_SOUTH_EAST, SOUTH_EAST, SOUTH_SOUTH_EAST, SOUTH, SOUTH_SOUTH_WEST, SOUTH_WEST, WEST_SOUTH_WEST, WEST, WEST_NORTH_WEST, NORTH_WEST, NORTH_NORTH_WEST };

    private ServerMock server;

    @BeforeEach
    void setUp() {
        server = MockBukkit.mock();
    }

    @AfterEach
    void tearDown() {
        MockBukkit.unmock();
    }

    @Test
    void aLegacyHeadGetsTheSameRotationAModernHeadDoes() {
        for (int rotation = 0; rotation < 16; rotation++) {
            Assertions.assertEquals(LEGACY_BY_ROTATION[rotation], VersionedPlayerHead.legacySkullRotation(MODERN_BY_ROTATION[rotation]), "rotation " + rotation);
        }
    }

    @Test
    void aModernFloorHeadIsPlacedTurnedTheGivenWay() {
        Block block = server.addSimpleWorld("world").getBlockAt(0, 64, 0);

        VersionedPlayerHead.placeFloorHead(block, EAST);

        Assertions.assertEquals(Material.PLAYER_HEAD, block.getType());
        Assertions.assertEquals(EAST, ((Rotatable) block.getBlockData()).getRotation());
    }

    @Test
    void onlyAFloorHeadIsAFloorHeadFrom113() {
        Block floor = server.addSimpleWorld("world").getBlockAt(0, 64, 0);
        VersionedPlayerHead.placeFloorHead(floor, EAST);
        Block wall = floor.getRelative(BlockFace.UP);
        wall.setType(Material.PLAYER_WALL_HEAD);
        Block stone = floor.getRelative(BlockFace.DOWN);
        stone.setType(Material.STONE);

        Assertions.assertTrue(VersionedPlayerHead.isFloorHead(floor));
        Assertions.assertFalse(VersionedPlayerHead.isFloorHead(wall));
        Assertions.assertFalse(VersionedPlayerHead.isFloorHead(stone));
    }

    @Test
    void aModernFloorHeadIsTurnedInPlace() {
        Block block = server.addSimpleWorld("world").getBlockAt(0, 64, 0);
        VersionedPlayerHead.placeFloorHead(block, EAST);

        VersionedPlayerHead.rotateFloorHead(block, NORTH_WEST);

        Assertions.assertEquals(Material.PLAYER_HEAD, block.getType());
        Assertions.assertEquals(NORTH_WEST, ((Rotatable) block.getBlockData()).getRotation());
    }
}
