package com.mizunodeco;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.Block;

/** Item of a {@link CushionBlock}: clicking any side of a seat puts it on the seat. */
public class CushionItem extends BlockItem {
    public CushionItem(Block block, Properties props) { super(block, props); }

    @Override
    public BlockPlaceContext updatePlacementContext(BlockPlaceContext ctx) {
        BlockPos pos = ctx.getClickedPos();
        if (!ctx.replacingClickedOnBlock()) pos = pos.relative(ctx.getClickedFace().getOpposite());
        if (Seat.at(ctx.getLevel(), pos) == null) return ctx;
        BlockPos above = pos.above();
        return ctx.getLevel().getBlockState(above).canBeReplaced() ? BlockPlaceContext.at(ctx, above, Direction.UP) : null;
    }
}
