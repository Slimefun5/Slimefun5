package io.github.thebusybiscuit.slimefun5.utils.compatibility;

import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;

class PlacedHeadTest {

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
    void aFloorOrWallPlayerHeadIsAPlacedHeadFrom113() {
        Assertions.assertTrue(MaterialCompat.isPlacedHead(Material.PLAYER_HEAD));
        Assertions.assertTrue(MaterialCompat.isPlacedHead(Material.PLAYER_WALL_HEAD));
    }

    @Test
    void anythingElseIsNoPlacedHead() {
        Assertions.assertFalse(MaterialCompat.isPlacedHead(Material.STONE));
        Assertions.assertFalse(MaterialCompat.isPlacedHead(Material.SKELETON_SKULL));
        Assertions.assertFalse(MaterialCompat.isPlacedHead(null));
    }

    @Test
    void aFloorHeadIsPlacedAsAPlayerHeadFrom113() {
        Block block = server.addSimpleWorld("world").getBlockAt(0, 64, 0);

        VersionedPlayerHead.placeFloorHead(block, BlockFace.SOUTH);

        Assertions.assertEquals(Material.PLAYER_HEAD, block.getType());
    }
}
