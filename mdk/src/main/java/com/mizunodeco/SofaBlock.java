package com.mizunodeco;

import com.mojang.serialization.MapCodec;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Connecting sofa: one item per colour family. It picks its arm configuration from neighbouring
 * sofas of the same family/facing (LEFT/RIGHT = a connecting sofa is on that side), so a row of
 * sofas forms one continuous couch with arms only on the ends. Right-click to sit.
 */
public class SofaBlock extends HorizontalDirectionalBlock implements Settle.Standing {
    public static final BooleanProperty LEFT = BooleanProperty.create("left");
    public static final BooleanProperty RIGHT = BooleanProperty.create("right");
    public static final BooleanProperty CORNER = BooleanProperty.create("corner");
    public static final MapCodec<SofaBlock> CODEC = simpleCodec(SofaBlock::new);

    private static final VoxelShape SHAPE = Shapes.box(0.0, 0.0, 0.0, 1.0, 0.625, 1.0);

    private float[] seat;

    void setup(float[] seat) { this.seat = seat; }

    @Override public boolean stands(BlockState state) { return false; }

    @Override public boolean floors(BlockState state) { return true; }

    /** {height, distance to the backrest} in pixels, see {@link Seat}. */
    public float[] seat() { return seat; }

    public SofaBlock(Properties props) {
        super(props);
        registerDefaultState(this.stateDefinition.any().setValue(FACING, Direction.NORTH)
                .setValue(LEFT, false).setValue(RIGHT, false).setValue(CORNER, false));
    }

    @Override protected MapCodec<? extends HorizontalDirectionalBlock> codec() { return CODEC; }

    private static final Direction[] HOR = { Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST };

    /**
     * If this cell is the inside apex of an L, return the canonical corner FACING derived purely from
     * the geometry of the two arms (so it is independent of the order the player placed the sofas in).
     * The unrotated csofa model wants backs on NORTH+EAST, so the apex that hosts it must:
     *   - have a "column" sofa on one side (dir d) whose facing is d.getCounterClockWise(), and
     *   - have a "row" sofa on the apex's left (f.getCounterClockWise()) whose facing is f,
     * where f = d.getOpposite() is the apex facing. Returns null when this is not an apex.
     */
    private Direction cornerFacing(LevelAccessor level, BlockPos pos) {
        for (Direction d : HOR) {
            BlockState col = level.getBlockState(pos.relative(d));
            if (col.getBlock() != this) continue;
            if (col.getValue(FACING) != d.getCounterClockWise()) continue;   // perpendicular column arm
            Direction f = d.getOpposite();
            BlockState row = level.getBlockState(pos.relative(f.getCounterClockWise()));
            if (row.getBlock() == this && row.getValue(FACING) == f) return f;   // straight row arm
        }
        return null;
    }

    private BlockState withConnections(BlockState state, LevelAccessor level, BlockPos pos) {
        Direction cf = cornerFacing(level, pos);
        if (cf != null) {
            // become the wrap-around corner piece; its rotation follows this (geometry-derived) facing
            return state.setValue(FACING, cf).setValue(CORNER, true)
                    .setValue(LEFT, false).setValue(RIGHT, false);
        }
        Direction f = state.getValue(FACING);
        BlockState ln = level.getBlockState(pos.relative(f.getCounterClockWise()));
        BlockState rn = level.getBlockState(pos.relative(f.getClockWise()));
        // hide an arm when that side meets either a straight same-facing sofa OR a corner apex that
        // turns off from this sofa (its facing is rotated a quarter-turn toward that side).
        boolean l = ln.getBlock() == this
                && (ln.getValue(FACING) == f || ln.getValue(FACING) == f.getCounterClockWise());
        boolean r = rn.getBlock() == this
                && (rn.getValue(FACING) == f || rn.getValue(FACING) == f.getClockWise());
        return state.setValue(CORNER, false).setValue(LEFT, l).setValue(RIGHT, r);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        BlockState base = this.defaultBlockState().setValue(FACING, ctx.getHorizontalDirection());
        return withConnections(base, ctx.getLevel(), ctx.getClickedPos());
    }

    @Override
    protected BlockState updateShape(BlockState state, Direction dir, BlockState neighbor,
                                     LevelAccessor level, BlockPos pos, BlockPos neighborPos) {
        if (dir.getAxis().isHorizontal()) return withConnections(state, level, pos);
        return super.updateShape(state, dir, neighbor, level, pos, neighborPos);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return SHAPE;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        // single sofas (no neighbours, no corner) fine-rotate; connected runs keep their grid
        if (!state.getValue(LEFT) && !state.getValue(RIGHT) && !state.getValue(CORNER)) {
            InteractionResult rot = DecoBlock.sneakRotate(state, level, pos, player);
            if (rot != null) return rot;
        }
        return DecoBlock.sitDown(level, pos, player, 0.4);
    }

    /** A cushion in hand goes onto the seat instead of sitting down. */
    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                              Player player, InteractionHand hand, BlockHitResult hit) {
        return seat != null && CushionBlock.isCushion(stack) ? ItemInteractionResult.SKIP_DEFAULT_BLOCK_INTERACTION
                : super.useItemOn(stack, state, level, pos, player, hand, hit);
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean moved) {
        super.onRemove(state, level, pos, newState, moved);
        if (!state.is(newState.getBlock())) CushionBlock.dropFrom(level, pos.above());
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, LEFT, RIGHT, CORNER, DecoBlock.FINE);
    }
}
