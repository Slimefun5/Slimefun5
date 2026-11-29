package io.github.thebusybiscuit.slimefun5.utils.compatibility;

import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.Directional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;
import org.mockito.Mockito;

class WallHeadFacingTest {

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
    void aLegacyWallSkullFacesTheWayItsDataValueSays() {
        Assertions.assertEquals(BlockFace.NORTH, BlockDataCompat.legacyWallSkullFacing(2));
        Assertions.assertEquals(BlockFace.SOUTH, BlockDataCompat.legacyWallSkullFacing(3));
        Assertions.assertEquals(BlockFace.WEST, BlockDataCompat.legacyWallSkullFacing(4));
        Assertions.assertEquals(BlockFace.EAST, BlockDataCompat.legacyWallSkullFacing(5));
    }

    @Test
    void aLegacyFloorSkullHangsOnNoWall() {
        Assertions.assertNull(BlockDataCompat.legacyWallSkullFacing(1));
        Assertions.assertNull(BlockDataCompat.legacyWallSkullFacing(0));
    }

    @Test
    void theLegacyNoDropFlagDoesNotChangeTheFacing() {
        Assertions.assertEquals(BlockFace.SOUTH, BlockDataCompat.legacyWallSkullFacing(0x8 | 3));
        Assertions.assertNull(BlockDataCompat.legacyWallSkullFacing(0x8 | 1));
    }

    @Test
    void aWallHeadWithoutBlockDataIsReadFromItsDataValue() {
        Block legacyHead = Mockito.mock(Block.class);
        Mockito.when(legacyHead.getType()).thenReturn(Material.PLAYER_WALL_HEAD);
        Mockito.when(legacyHead.getData()).thenReturn((byte) 4);

        Assertions.assertEquals(BlockFace.WEST, BlockDataCompat.getWallHeadFacing(legacyHead));
    }

    @Test
    void aModernWallHeadFacesTheWayItsBlockDataSays() {
        Block head = server.addSimpleWorld("world").getBlockAt(0, 64, 0);
        head.setType(Material.PLAYER_WALL_HEAD);
        BlockData data = head.getBlockData();
        ((Directional) data).setFacing(BlockFace.EAST);
        head.setBlockData(data);

        Assertions.assertEquals(BlockFace.EAST, BlockDataCompat.getWallHeadFacing(head));
    }

    @Test
    void aModernFloorHeadHangsOnNoWall() {
        Block head = server.addSimpleWorld("world").getBlockAt(0, 64, 0);
        head.setType(Material.PLAYER_HEAD);

        Assertions.assertFalse(MaterialCompat.isWallHead(head.getType()));
        Assertions.assertNull(BlockDataCompat.getWallHeadFacing(head));
    }

    @Test
    void onlyTheWallHeadMaterialIsAWallHeadFrom113() {
        Assertions.assertTrue(MaterialCompat.isWallHead(Material.PLAYER_WALL_HEAD));
        Assertions.assertFalse(MaterialCompat.isWallHead(Material.PLAYER_HEAD));
        Assertions.assertFalse(MaterialCompat.isWallHead(Material.STONE));
    }
}
