package com.mizunodeco;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;

/**
 * Connecting table: tables of the same kind placed next to each other merge into one continuous
 * surface. The four boolean properties record which horizontal neighbours are tables; the multipart
 * model uses them to draw legs only at outer corners (where both adjacent sides are open), so a grid
 * of these tables becomes one big tabletop with legs only around the perimeter (Redecorate-style).
 */
public class TableBlock extends Block implements Settle.Standing, CitUseCompat {
    public static final BooleanProperty NORTH = BlockStateProperties.NORTH;
    public static final BooleanProperty EAST = BlockStateProperties.EAST;
    public static final BooleanProperty SOUTH = BlockStateProperties.SOUTH;
    public static final BooleanProperty WEST = BlockStateProperties.WEST;

    private static final VoxelShape SHAPE = Shapes.box(0.0, 0.8125, 0.0, 1.0, 1.0, 1.0);

    public TableBlock(Properties props) {
        super(props);
        registerDefaultState(this.stateDefinition.any()
                .setValue(NORTH, false).setValue(EAST, false)
                .setValue(SOUTH, false).setValue(WEST, false));
    }

    @Override public boolean stands(BlockState state) { return false; }

    @Override public boolean floors(BlockState state) { return true; }

    private boolean conn(BlockGetter level, BlockPos pos, Direction d) {
        return level.getBlockState(pos.relative(d)).getBlock() == this;
    }

    private BlockState calc(BlockState state, BlockGetter level, BlockPos pos) {
        return state.setValue(NORTH, conn(level, pos, Direction.NORTH))
                    .setValue(EAST, conn(level, pos, Direction.EAST))
                    .setValue(SOUTH, conn(level, pos, Direction.SOUTH))
                    .setValue(WEST, conn(level, pos, Direction.WEST));
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        return calc(this.defaultBlockState(), ctx.getLevel(), ctx.getClickedPos());
    }

    @Override
    public BlockState updateShape(BlockState state, Direction dir, BlockState neighbor,
                                     LevelAccessor level, BlockPos pos, BlockPos neighborPos) {
        if (dir.getAxis().isHorizontal()) return calc(state, level, pos);
        return super.updateShape(state, dir, neighbor, level, pos, neighborPos);
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return SHAPE;
    }

    @Override
    public void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(NORTH, EAST, SOUTH, WEST, DecoBlock.FINE);
    }

    @Override
    public net.minecraft.world.InteractionResult useWithoutItem(BlockState state, net.minecraft.world.level.Level level,
            BlockPos pos, net.minecraft.world.entity.player.Player player, net.minecraft.world.phys.BlockHitResult hit) {
        // a free-standing table (no connections) fine-rotates; joined runs keep their grid
        if (!state.getValue(NORTH) && !state.getValue(EAST) && !state.getValue(SOUTH) && !state.getValue(WEST)) {
            net.minecraft.world.InteractionResult rot = DecoBlock.sneakRotate(state, level, pos, player);
            if (rot != null) return rot;
        }
        return CitUseCompat.super.useWithoutItem(state, level, pos, player, hit);
    }

    /** 1.20.1 has a single use(); {@link CitUseCompat} restores the 1.20.5 split semantics. */
    @Override
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player,
                                 InteractionHand hand, BlockHitResult hit) {
        return citUse(state, level, pos, player, hand, hit);
    }
}
