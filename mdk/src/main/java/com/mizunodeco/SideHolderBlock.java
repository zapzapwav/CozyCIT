package com.mizunodeco;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Maeflowers TP roll holder 2: a mode-4 wall fixture that can also mount on a SIDE wall. The
 * runtime pipeline derives "&lt;id&gt;_left"/"&lt;id&gt;_right" models (base rotated ∓90° about
 * Y, see ModelPipeline.tpSideModels / generate_all.py "maeflowers TP roll holder 2"), and the
 * static facing×side blockstate picks them from SIDE. With facing=north, side=left mounts the
 * plate on the WEST neighbour ({@code facing.getCounterClockWise()}), side=right on the EAST
 * ({@code facing.getClockWise()}). The side is chosen automatically on placement and neighbour
 * updates: clockwise neighbour with collision wins, then counter-clockwise, else NONE (the
 * ordinary back-wall mount).
 */
public class SideHolderBlock extends DecoBlock {

    public enum Side implements StringRepresentable {
        NONE("none"), LEFT("left"), RIGHT("right");

        private final String name;

        Side(String name) { this.name = name; }

        @Override
        public String getSerializedName() { return name; }
    }

    public static final EnumProperty<Side> SIDE = EnumProperty.create("side", Side.class);

    public SideHolderBlock(Properties props, VoxelShape northShape, boolean solid, int mode, boolean sit) {
        super(props, northShape, solid, mode, sit);
        registerDefaultState(this.stateDefinition.any()
                .setValue(FACING, Direction.NORTH).setValue(SIDE, Side.NONE));
    }

    /** Same permissive neighbour test as the mod's other checks: any collision at all counts. */
    private static boolean solidAt(LevelAccessor level, BlockPos pos) {
        return !level.getBlockState(pos).getCollisionShape(level, pos).isEmpty();
    }

    private static BlockState withSide(BlockState state, LevelAccessor level, BlockPos pos) {
        Direction f = state.getValue(FACING);
        boolean cw = solidAt(level, pos.relative(f.getClockWise()));
        boolean ccw = solidAt(level, pos.relative(f.getCounterClockWise()));
        Side side = cw ? Side.RIGHT : (ccw ? Side.LEFT : Side.NONE);
        return state.setValue(SIDE, side);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        BlockState base = super.getStateForPlacement(ctx);
        return base == null ? null : withSide(base, ctx.getLevel(), ctx.getClickedPos());
    }

    @Override
    protected BlockState updateShape(BlockState state, Direction dir, BlockState neighbor,
                                     LevelAccessor level, BlockPos pos, BlockPos neighborPos) {
        if (dir.getAxis().isHorizontal()) return withSide(state, level, pos);
        return super.updateShape(state, dir, neighbor, level, pos, neighborPos);
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(SIDE);
    }

    /**
     * The outline/collision follows the rendered side variant: the _left model equals the base
     * rotated toward {@code facing.getCounterClockWise()}, so reuse DecoBlock's per-facing shape
     * map with the remapped direction. (The 4.5px hug shift is cosmetic; the rotated box is
     * close enough for selection.)
     */
    @Override
    protected VoxelShape getShape(BlockState state, net.minecraft.world.level.BlockGetter level,
                                  BlockPos pos, net.minecraft.world.phys.shapes.CollisionContext ctx) {
        Direction f = state.getValue(FACING);
        Side side = state.getValue(SIDE);
        Direction eff = side == Side.LEFT ? f.getCounterClockWise()
                      : side == Side.RIGHT ? f.getClockWise() : f;
        return shapes.getOrDefault(eff, net.minecraft.world.phys.shapes.Shapes.block());
    }
}
