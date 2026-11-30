package io.github.thebusybiscuit.slimefun5.utils.compatibility;

import org.bukkit.Material;
import org.bukkit.SkullType;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.Skull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockito.InOrder;
import org.mockito.Mockito;

import io.github.thebusybiscuit.slimefun5.api.MinecraftVersion;
import io.github.thebusybiscuit.slimefun5.implementation.Slimefun;

class LegacyFloorHeadTest {

    private static final byte WALL_FACING_EAST = 5;

    @BeforeEach
    void setUp() throws ReflectiveOperationException {
        MockBukkit.mock();
        MockBukkit.load(Slimefun.class);
        SimulatedVersion.set(MinecraftVersion.MINECRAFT_1_8);
    }

    @AfterEach
    void tearDown() {
        MockBukkit.unmock();
    }

    @Test
    void turningALegacyWallHeadStandsItOnTheFloorThroughItsState() {
        Skull skull = Mockito.mock(Skull.class);
        Block head = legacyHead(WALL_FACING_EAST, skull);

        VersionedPlayerHead.rotateFloorHead(head, BlockFace.EAST);

        InOrder inOrder = Mockito.inOrder(skull);
        inOrder.verify(skull).setSkullType(SkullType.PLAYER);
        inOrder.verify(skull).setRotation(BlockFace.WEST);
        inOrder.verify(skull).setRawData((byte) 1);
        inOrder.verify(skull).update(true, false);
        Mockito.verify(head, Mockito.never()).setType(Mockito.any());
    }

    @Test
    void turningALegacyFloorHeadKeepsItOnTheFloor() {
        Skull skull = Mockito.mock(Skull.class);
        Block head = legacyHead((byte) 1, skull);

        VersionedPlayerHead.rotateFloorHead(head, BlockFace.NORTH_EAST);

        Mockito.verify(skull).setRotation(BlockFace.SOUTH_WEST);
        Mockito.verify(skull).setRawData((byte) 1);
        Mockito.verify(skull).update(true, false);
    }

    @Test
    void placingALegacyHeadSetsTheSkullBlockThenStandsItOnTheFloor() {
        Skull skull = Mockito.mock(Skull.class);
        Block block = legacyHead((byte) 0, skull);

        VersionedPlayerHead.placeFloorHead(block, BlockFace.SOUTH);

        InOrder inOrder = Mockito.inOrder(block, skull);
        inOrder.verify(block).setType(Material.getMaterial("SKULL"));
        inOrder.verify(skull).setRotation(BlockFace.NORTH);
        inOrder.verify(skull).setRawData((byte) 1);
        inOrder.verify(skull).update(true, false);
    }

    @Test
    void aLegacyHeadIsOnTheFloorOnlyByItsDataValue() {
        Assertions.assertTrue(VersionedPlayerHead.isFloorHead(legacyHead((byte) 1, null)));
        Assertions.assertTrue(VersionedPlayerHead.isFloorHead(legacyHead((byte) (0x8 | 1), null)));
        Assertions.assertFalse(VersionedPlayerHead.isFloorHead(legacyHead(WALL_FACING_EAST, null)));
        Assertions.assertFalse(VersionedPlayerHead.isFloorHead(legacyHead((byte) 2, null)));
    }

    /**
     * @implNote The mock server only has 1.13 materials, so the placed legacy skull is stood in for by
     *           {@code PLAYER_WALL_HEAD}, which {@link MaterialCompat#isPlacedHead(Material)} also accepts.
     */
    private static Block legacyHead(byte dataValue, Skull state) {
        Block block = Mockito.mock(Block.class);
        Mockito.when(block.getType()).thenReturn(Material.PLAYER_WALL_HEAD);
        Mockito.when(block.getData()).thenReturn(dataValue);
        Mockito.when(block.getState()).thenReturn(state);
        return block;
    }
}
