package com.mizunodeco;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Blanket modelled around a whole bed (Granny's Corner). It sits in the cell above the bed's FOOT
 * part, faces the way the bed does, and is only ever placed on a bed: {@link BedDecoItem} finds the
 * cell. A {@link #wide} one also covers the bed to the right. Unlike the {@link BedOverlayBlock}
 * blanket layer it is a block of its own, so it does not share a bed with a deco frame.
 */
public class BedCoverBlock extends DecoBlock {
    /** Spans two beds standing side by side. */
    public final boolean wide;

    public BedCoverBlock(Properties props, VoxelShape northShape, boolean wide) {
        super(props, northShape, false, DecoBlock.FLOOR, false);
        this.wide = wide;
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        BlockState below = ctx.getLevel().getBlockState(ctx.getClickedPos().below());
        return below.getBlock() instanceof BedBlock
                ? defaultBlockState().setValue(FACING, below.getValue(BedBlock.FACING)) : null;
    }

    @Override
    public boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        return level.getBlockState(pos.below()).getBlock() instanceof BedBlock;
    }

    @Override
    public BlockState updateShape(BlockState state, Direction dir, BlockState neighbor,
                                     LevelAccessor level, BlockPos pos, BlockPos neighborPos) {
        if (dir == Direction.DOWN && !state.canSurvive(level, pos)) return Blocks.AIR.defaultBlockState();
        return super.updateShape(state, dir, neighbor, level, pos, neighborPos);
    }

    @Override
    public boolean canFineRotate(BlockState state) { return false; }

    /** The blanket hides most of the bed, so a click on it means the bed: sleep in it. */
    @Override
    public InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        BlockPos bed = pos.below();
        BlockState below = level.getBlockState(bed);
        if (!(below.getBlock() instanceof BedBlock)) return InteractionResult.PASS;
        return below.use(level, player, InteractionHand.MAIN_HAND, hit.withPosition(bed));
    }
}
