package com.mizunodeco;

import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Deco bed that drapes over a placed vanilla bed. When placed above a vanilla bed (BedDecoItem
 * retargets the placement to the cell above the bed's FOOT part), the facing snaps to the bed's
 * facing so the overlay always aligns with the bed underneath.
 */
public class BedOverlayBlock extends DecoBlock {
    public BedOverlayBlock(Properties props, VoxelShape northShape, boolean solid) {
        super(props, northShape, solid, DecoBlock.BED, false);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        BlockState below = ctx.getLevel().getBlockState(ctx.getClickedPos().below());
        if (below.getBlock() instanceof BedBlock) {
            return this.defaultBlockState().setValue(FACING, below.getValue(BedBlock.FACING));
        }
        return super.getStateForPlacement(ctx);
    }
}
