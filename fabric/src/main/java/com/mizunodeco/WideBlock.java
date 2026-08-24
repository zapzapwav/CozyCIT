package com.mizunodeco;

import java.util.Map;

import com.mojang.serialization.MapCodec;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Master block for multi-cell furniture (e.g. large tables). On placement it fills the
 * cells its model overhangs into with invisible {@link WideFillerBlock}s whose collision
 * follows the model (table top + legs), so the whole footprint is occupied with a
 * model-shaped hitbox. Breaking the master (or any filler) removes the whole set.
 * Footprint offsets live in {@link ModBlocks#WIDE_CELLS}, per-cell shapes in WIDE_SHAPES.
 */
public class WideBlock extends HorizontalDirectionalBlock {
    public static final MapCodec<WideBlock> CODEC = simpleCodec(WideBlock::new);

    public WideBlock(Properties props) {
        super(props);
        registerDefaultState(this.stateDefinition.any().setValue(FACING, Direction.NORTH));
    }

    @Override protected MapCodec<? extends HorizontalDirectionalBlock> codec() { return CODEC; }

    int[][] cells() {
        ResourceLocation key = BuiltInRegistries.BLOCK.getKey(this);
        return ModBlocks.WIDE_CELLS.getOrDefault(key.getPath(), new int[][]{{0, 0}});
    }

    String regName() { return BuiltInRegistries.BLOCK.getKey(this).getPath(); }

    /** Rotate a north-orientation cell offset to match the block's FACING. */
    static int[] rot(int dx, int dz, Direction facing) {
        return switch (facing) {
            case EAST  -> new int[]{-dz, dx};
            case SOUTH -> new int[]{-dx, -dz};
            case WEST  -> new int[]{dz, -dx};
            default    -> new int[]{dx, dz};
        };
    }

    /** Index into the per-cell shape array: N=0, E=1, S=2, W=3. */
    static int fidx(Direction facing) {
        return switch (facing) {
            case EAST -> 1;
            case SOUTH -> 2;
            case WEST -> 3;
            default -> 0;
        };
    }

    /** Rotate a north-orientation per-cell shape (unit cell) to the given facing. */
    static VoxelShape rotateShape(VoxelShape shape, Direction dir) {
        VoxelShape[] out = { Shapes.empty() };
        shape.forAllBoxes((x0, y0, z0, x1, y1, z1) -> {
            VoxelShape b;
            switch (dir) {
                case EAST  -> b = Shapes.box(1 - z1, y0, x0, 1 - z0, y1, x1);
                case SOUTH -> b = Shapes.box(1 - x1, y0, 1 - z1, 1 - x0, y1, 1 - z0);
                case WEST  -> b = Shapes.box(z0, y0, 1 - x1, z1, y1, 1 - x0);
                default    -> b = Shapes.box(x0, y0, z0, x1, y1, z1);
            }
            out[0] = Shapes.or(out[0], b);
        });
        return out[0];
    }

    /** Shape of the north-orientation cell (dx,dz) for the given facing. */
    static VoxelShape shapeOf(String name, int dx, int dz, Direction facing) {
        Map<Integer, VoxelShape[]> m = ModBlocks.WIDE_SHAPES.get(name);
        if (m == null) return Shapes.block();
        VoxelShape[] a = m.get(ModBlocks.wkey(dx, dz));
        if (a == null) return Shapes.empty();
        return a[fidx(facing)];
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return shapeOf(regName(), 0, 0, state.getValue(FACING));
    }

    @Override
    protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return shapeOf(regName(), 0, 0, state.getValue(FACING));
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        return this.defaultBlockState().setValue(FACING, ctx.getHorizontalDirection());
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean moving) {
        if (!level.isClientSide && !state.is(oldState.getBlock())) {
            Direction f = state.getValue(FACING);
            for (int[] c : cells()) {
                if (c[0] == 0 && c[1] == 0) continue;
                int[] r = rot(c[0], c[1], f);
                BlockPos p2 = pos.offset(r[0], 0, r[1]);
                if (level.getBlockState(p2).canBeReplaced()) {
                    level.setBlock(p2, ModBlocks.WIDE_FILLER.get().defaultBlockState(), 3);
                }
            }
        }
        super.onPlace(state, level, pos, oldState, moving);
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean moving) {
        if (!state.is(newState.getBlock())) {
            Direction f = state.getValue(FACING);
            for (int[] c : cells()) {
                if (c[0] == 0 && c[1] == 0) continue;
                int[] r = rot(c[0], c[1], f);
                BlockPos p2 = pos.offset(r[0], 0, r[1]);
                if (level.getBlockState(p2).is(ModBlocks.WIDE_FILLER.get())) {
                    level.removeBlock(p2, false);
                }
            }
        }
        super.onRemove(state, level, pos, newState, moving);
    }
}
