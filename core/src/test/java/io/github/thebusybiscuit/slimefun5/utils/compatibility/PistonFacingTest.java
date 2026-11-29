package io.github.thebusybiscuit.slimefun5.utils.compatibility;

import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.Directional;
import org.bukkit.block.data.type.Piston;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;
import org.mockito.Mockito;

class PistonFacingTest {

    private static final BlockFace[] LEGACY_FACING_ORDER = { BlockFace.DOWN, BlockFace.UP, BlockFace.NORTH, BlockFace.SOUTH, BlockFace.WEST, BlockFace.EAST };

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
    void aLegacyDataValueNamesThePistonFacing() {
        for (int data = 0; data < LEGACY_FACING_ORDER.length; data++) {
            Assertions.assertEquals(LEGACY_FACING_ORDER[data], BlockDataCompat.legacyFacing(data));
        }
    }

    @Test
    void theLegacyExtendedBitDoesNotChangeTheFacing() {
        Assertions.assertEquals(BlockFace.UP, BlockDataCompat.legacyFacing(0x8 | 1));
        Assertions.assertEquals(BlockFace.EAST, BlockDataCompat.legacyFacing(0x8 | 5));
    }

    @Test
    void anUnusedLegacyFacingHasNoFacing() {
        Assertions.assertNull(BlockDataCompat.legacyFacing(6));
        Assertions.assertNull(BlockDataCompat.legacyFacing(7));
    }

    @Test
    void aFacingWritesTheLegacyDataValueItIsReadFrom() {
        for (int data = 0; data < LEGACY_FACING_ORDER.length; data++) {
            Assertions.assertEquals(data, BlockDataCompat.legacyFacingData(LEGACY_FACING_ORDER[data]));
        }
    }

    @Test
    void extendingALegacyPistonSetsTheExtendedBitAndKeepsTheFacing() {
        for (int facing = 0; facing < LEGACY_FACING_ORDER.length; facing++) {
            Assertions.assertEquals(0x8 | facing, BlockDataCompat.legacyPistonData(facing, true));
            Assertions.assertEquals(0x8 | facing, BlockDataCompat.legacyPistonData(0x8 | facing, true));
        }
    }

    @Test
    void retractingALegacyPistonClearsTheExtendedBitAndKeepsTheFacing() {
        for (int facing = 0; facing < LEGACY_FACING_ORDER.length; facing++) {
            Assertions.assertEquals(facing, BlockDataCompat.legacyPistonData(0x8 | facing, false));
            Assertions.assertEquals(facing, BlockDataCompat.legacyPistonData(facing, false));
        }
    }

    @Test
    void aPistonWithoutBlockDataIsReadFromItsDataValue() {
        Block legacyPiston = Mockito.mock(Block.class);
        Mockito.when(legacyPiston.getData()).thenReturn((byte) (0x8 | 1));

        Assertions.assertEquals(BlockFace.UP, BlockDataCompat.getPistonFacing(legacyPiston));
    }

    @Test
    void aModernPistonFacesTheWayItsBlockDataSays() {
        Block piston = pistonFacing(BlockFace.UP);

        Assertions.assertEquals(BlockFace.UP, BlockDataCompat.getPistonFacing(piston));
    }

    @Test
    void aModernPistonExtendsThroughItsBlockData() {
        Block piston = pistonFacing(BlockFace.UP);

        BlockDataCompat.setPistonExtended(piston, true);
        Assertions.assertTrue(((Piston) piston.getBlockData()).isExtended());
        Assertions.assertEquals(BlockFace.UP, ((Piston) piston.getBlockData()).getFacing());

        BlockDataCompat.setPistonExtended(piston, false);
        Assertions.assertFalse(((Piston) piston.getBlockData()).isExtended());
    }

    @Test
    void aModernPistonHeadIsPlacedFacingTheGivenWay() {
        Block above = pistonFacing(BlockFace.UP).getRelative(BlockFace.UP);

        BlockDataCompat.placePistonHead(above, BlockFace.UP);

        Assertions.assertEquals(Material.PISTON_HEAD, above.getType());
        Assertions.assertEquals(BlockFace.UP, ((Directional) above.getBlockData()).getFacing());
    }

    private Block pistonFacing(BlockFace facing) {
        Block piston = server.addSimpleWorld("world").getBlockAt(0, 64, 0);
        piston.setType(Material.PISTON);
        BlockData data = piston.getBlockData();
        ((Piston) data).setFacing(facing);
        piston.setBlockData(data);
        return piston;
    }
}
