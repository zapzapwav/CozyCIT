package com.mizunodeco;

import java.util.EnumMap;

import com.mojang.serialization.MapCodec;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.pathfinder.PathComputationType;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Flower-hedge shell that drapes over the block it is placed against, like clothing. Right-click
 * ANY face of a full block: this block occupies the cell in front of that face while its model
 * (z remapped to [-16,0] by the generator, rotated by the observer-style 6-way blockstate) wraps
 * the clicked block itself.
 *
 * FACING points from this block TOWARD the wrapped block (opposite of the clicked face). The
 * visible geometry lives in the neighbour's cell; this cell keeps a thin selection plate against
 * the attachment face so the shell stays targetable. No collision (foliage).
 */
public class OverlayBlock extends Block {
    public static final DirectionProperty FACING = BlockStateProperties.FACING;
    public static final MapCodec<OverlayBlock> CODEC = simpleCodec(OverlayBlock::new);

    private static final EnumMap<Direction, VoxelShape> SHAPES = new EnumMap<>(Direction.class);
    static {
        double t = 3.0 / 16.0;   // selection plate thickness
        SHAPES.put(Direction.NORTH, Shapes.box(0, 0, 0, 1, 1, t));
        SHAPES.put(Direction.SOUTH, Shapes.box(0, 0, 1 - t, 1, 1, 1));
        SHAPES.put(Direction.WEST,  Shapes.box(0, 0, 0, t, 1, 1));
        SHAPES.put(Direction.EAST,  Shapes.box(1 - t, 0, 0, 1, 1, 1));
        SHAPES.put(Direction.DOWN,  Shapes.box(0, 0, 0, 1, t, 1));
        SHAPES.put(Direction.UP,    Shapes.box(0, 1 - t, 0, 1, 1, 1));
    }

    /** Made for a fence post: hangs on any solid neighbour from the side, not only on full blocks. */
    private final boolean post;

    public OverlayBlock(Properties props) { this(props, false); }

    public OverlayBlock(Properties props, boolean post) {
        super(props);
        this.post = post;
        registerDefaultState(this.stateDefinition.any().setValue(FACING, Direction.DOWN));
    }

    @Override protected MapCodec<? extends Block> codec() { return CODEC; }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return SHAPES.getOrDefault(state.getValue(FACING), Shapes.block());
    }

    @Override
    protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return Shapes.empty();
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        // BlockItem already targets the cell in front of the clicked face; point back at the block.
        BlockState state = defaultBlockState().setValue(FACING, ctx.getClickedFace().getOpposite());
        return state.canSurvive(ctx.getLevel(), ctx.getClickedPos()) ? state : null;
    }

    @Override
    protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        Direction facing = state.getValue(FACING);
        BlockPos target = pos.relative(facing);
        if (post) {
            return facing.getAxis().isHorizontal()
                    && !level.getBlockState(target).getCollisionShape(level, target).isEmpty();
        }
        // full-collision check, NOT isFaceSturdy: leaf blocks must accept hedges/gift bushes
        return Block.isFaceFull(level.getBlockState(target).getCollisionShape(level, target),
                facing.getOpposite());
    }

    @Override
    protected BlockState updateShape(BlockState state, Direction dir, BlockState neighbor,
                                     LevelAccessor level, BlockPos pos, BlockPos neighborPos) {
        if (dir == state.getValue(FACING) && !state.canSurvive(level, pos)) {
            return Blocks.AIR.defaultBlockState();   // wrapped block removed -> shell pops off
        }
        return super.updateShape(state, dir, neighbor, level, pos, neighborPos);
    }

    @Override
    protected boolean isPathfindable(BlockState state, PathComputationType type) { return true; }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
    }
}
