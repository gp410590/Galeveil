package dev.galeveil.qa;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;

import java.util.Random;
import static net.minecraft.world.level.block.Blocks.*;

/** A small reproducible outdoor test set built from normal blocks in the new QA world. */
final class Meadow {
    private final ServerLevel level;
    private final BlockPos center;
    private final Random rng = new Random(7646);
    Meadow(ServerLevel level, int x, int y, int z) {
        this.level = level;
        center = new BlockPos(x, y, z);
    }

    void build() {
        Block[] field = {GRASS, GRASS, GRASS, GRASS, DANDELION, CORNFLOWER, OXEYE_DAISY, AZURE_BLUET, POPPY};
        for (int z = -25; z <= 5; z++) {
            for (int x = -19; x <= 19; x++) {
                if (Math.abs(x) < 3 && z >= 1) continue;
                if (Math.abs(x + 4 + z * .15) < 1.32 && z >= -5) {
                    put(x, -1, z, rng.nextInt(5) == 0 ? COARSE_DIRT : DIRT_PATH);
                } else if (Math.hypot(x,z) > 2.45 && rng.nextInt(5) == 0) {
                    put(x, 0, z, field[rng.nextInt(field.length)]);
                }
            }
        }
        for (int i = -32; i < 36; i += 3 + rng.nextInt(3)) {
            tree(i, -31 - rng.nextInt(9), 4 + rng.nextInt(4), rng.nextBoolean() ? OAK_LOG : BIRCH_LOG, OAK_LEAVES);
        }
        for (int i = -24; i < 28; i += 4 + rng.nextInt(3)) {
            if (Math.abs(i) > 3) tree(i, -18 - rng.nextInt(6), 5 + rng.nextInt(3), BIRCH_LOG, BIRCH_LEAVES);
        }
        tree(-12, -8, 7, CHERRY_LOG, CHERRY_LEAVES);
        tree(-10, -2, 5, BIRCH_LOG, BIRCH_LEAVES);
        tree(4, -8, 6, BIRCH_LOG, BIRCH_LEAVES);
        tree(9, -6, 5, CHERRY_LOG, CHERRY_LEAVES);
        tree(11, -1, 7, BIRCH_LOG, OAK_LEAVES);
        tree(2, -16, 5, CHERRY_LOG, CHERRY_LEAVES);
        for (int i = 0; i < 19; i++) {
            int x = rng.nextInt(17) - 4;
            int z = -11 - rng.nextInt(6);
            put(x, 0, z, leaves(AZALEA_LEAVES));
            put(x + 1, 0, z, leaves(AZALEA_LEAVES));
            if (i % 2 == 0) put(x, 1, z, leaves(FLOWERING_AZALEA_LEAVES));
        }
        cabin();
        for (int x : new int[]{-2, 2, 3, 5}) put(x, 0, -2, x == 2 ? CORNFLOWER : OXEYE_DAISY);
        put(-2, 0, 0, AZURE_BLUET);
        put(2, 0, 0, DANDELION);
        for (int x : new int[]{-2, 3}) {
            put(x, 0, -4, MOSSY_COBBLESTONE_WALL);
            put(x, 1, -4, LANTERN);
            put(x, 0, -5, leaves(FLOWERING_AZALEA_LEAVES));
        }
        put(4, 0, -5, leaves(AZALEA_LEAVES));
        put(5, 0, -6, leaves(AZALEA_LEAVES));
        put(2, 0, -6, leaves(AZALEA_LEAVES));
        put(0, -1, 1, MOSS_BLOCK);
        put(0, 0, 3, AIR);
        put(0, 0, 4, AIR);
    }

    private void cabin() {
        for (int x = -9; x <= -2; x++) for (int z = -11; z <= -6; z++) {
            put(x, -1, z, SPRUCE_PLANKS);
            boolean outer = x == -9 || x == -2 || z == -11 || z == -6;
            boolean beam = (x == -9 || x == -6 || x == -2) && (z == -11 || z == -6);
            for (int y = 0; y <= 3; y++) {
                Block wall = beam ? STRIPPED_SPRUCE_LOG : y == 0 ? STONE_BRICKS : BIRCH_PLANKS;
                if ((z == -6 && (x == -8 || x == -7 || x == -4 || x == -3)
                        || x == -2 && (z == -9 || z == -8)) && y > 0 && y < 3) wall = GLASS;
                put(x, y, z, outer ? wall : AIR);
            }
            if (z == -6) put(x, 3, z, SPRUCE_LOG.defaultBlockState().setValue(RotatedPillarBlock.AXIS, Direction.Axis.X));
            if (z == -8 || z == -9) put(x, 4, z, OAK_PLANKS);
        }
        BlockState door = SPRUCE_DOOR.defaultBlockState().setValue(DoorBlock.FACING, Direction.NORTH);
        put(-5, 0, -6, door);
        put(-5, 1, -6, door.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER));
        for (int x = -10; x <= -1; x++) for (int i = 0; i < 4; i++) {
            put(x, 4 + i, -5 - i, SPRUCE_STAIRS.defaultBlockState().setValue(StairBlock.FACING, Direction.NORTH));
            put(x, 4 + i, -12 + i, SPRUCE_STAIRS.defaultBlockState().setValue(StairBlock.FACING, Direction.SOUTH));
        }
        for (int x : new int[]{-8,-4}) {
            put(x, 2, -10, SHROOMLIGHT);
            put(x, 0, -5, leaves(AZALEA_LEAVES));
        }
        put(-6, 0, -5, SPRUCE_FENCE);
        put(-6, 1, -5, LANTERN);
        put(-3, 0, -5, leaves(FLOWERING_AZALEA_LEAVES));
    }

    private void tree(int x, int z, int height, Block trunk, Block canopy) {
        for (int y = height - 2; y <= height + 1; y++) {
            int r = y >= height ? 1 : 2;
            if (trunk == CHERRY_LOG && y <= height) r++;
            for (int a = -r; a <= r; a++) for (int b = -r; b <= r; b++) {
                if (Math.abs(a) + Math.abs(b) > r + 1 || Math.abs(a) == r && Math.abs(b) == r && rng.nextBoolean()) continue;
                put(x + a, y, z + b, leaves(canopy));
            }
        }
        for (int i = 0; i < height; i++) put(x, i, z, trunk);
    }

    private static BlockState leaves(Block block) {
        return block.defaultBlockState().setValue(LeavesBlock.PERSISTENT, true);
    }

    private void put(int x, int y, int z, Block block) { put(x, y, z, block.defaultBlockState()); }
    private void put(int x, int y, int z, BlockState state) {
        level.setBlock(center.offset(x,y,z), state, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
    }
}
