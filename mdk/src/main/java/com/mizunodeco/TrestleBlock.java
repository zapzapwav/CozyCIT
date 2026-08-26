package com.mizunodeco;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Connecting heritage trestle leg: one item per wood colour merges the pack's three geometry
 * variants (legs1 standalone 4-post / legs2 one-end posts / legs3 rail-only middle). The
 * blockstate multipart picks the part from LEFT/RIGHT — whether a trestle of the same block
 * running along the same axis sits on that side — so a row of trestles forms one continuous
 * run of posts and rails. Unrotated (facing=north) the trestle runs along X; LEFT is the
 * facing's counter-clockwise side (west), RIGHT its clockwise side (east). Accepts a vanilla
 * wooden trapdoor tabletop exactly like {@link TableLegBlock} (inherited top=&lt;wood&gt;
 * handling, same tableleg_top models and 3px slab shape).
 */
public class TrestleBlock extends TableLegBlock {
    public static final BooleanProperty LEFT = BooleanProperty.create("left");
    public static final BooleanProperty RIGHT = BooleanProperty.create("right");

    public TrestleBlock(Properties props, VoxelShape northShape, boolean solid) {
        super(props, northShape, solid);
        registerDefaultState(this.stateDefinition.any()
                .setValue(FACING, Direction.NORTH).setValue(TOP, Top.NONE)
                .setValue(LEFT, false).setValue(RIGHT, false));
    }

    /** A neighbour connects when it is the same trestle block and runs along the same axis. */
    private boolean connects(BlockState n, Direction facing) {
        return n.getBlock() == this && n.getValue(FACING).getAxis() == facing.getAxis();
    }

    private BlockState withConnections(BlockState state, LevelAccessor level, BlockPos pos) {
        Direction f = state.getValue(FACING);
        boolean l = connects(level.getBlockState(pos.relative(f.getCounterClockWise())), f);
        boolean r = connects(level.getBlockState(pos.relative(f.getClockWise())), f);
        return state.setValue(LEFT, l).setValue(RIGHT, r);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        BlockState base = super.getStateForPlacement(ctx);
        return base == null ? null : withConnections(base, ctx.getLevel(), ctx.getClickedPos());
    }

    @Override
    protected BlockState updateShape(BlockState state, Direction dir, BlockState neighbor,
                                     LevelAccessor level, BlockPos pos, BlockPos neighborPos) {
        if (dir.getAxis().isHorizontal()) return withConnections(state, level, pos);
        return super.updateShape(state, dir, neighbor, level, pos, neighborPos);
    }

    /** Free-standing trestles fine-rotate; ones joined into a long table keep the grid. */
    @Override
    protected boolean canFineRotate(BlockState state) {
        return !state.getValue(LEFT) && !state.getValue(RIGHT);
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(LEFT, RIGHT);
    }
}
