package com.mizunodeco;

import net.minecraft.core.BlockPos;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/** Item of a piece that spans several cells: all of them have to be free, and when they are not,
 *  the piece moves over so that it still covers the cell that was clicked. */
public class FootprintItem extends BlockItem {
    public FootprintItem(Block block, Properties props) { super(block, props); }

    @Override
    public BlockPlaceContext updatePlacementContext(BlockPlaceContext ctx) {
        BlockState state = getBlock().getStateForPlacement(ctx);
        if (!(getBlock() instanceof DecoBlock db) || db.footprint() == null || state == null) return ctx;
        Level level = ctx.getLevel();
        BlockPos clicked = ctx.getClickedPos();
        if (db.footprintFits(level, clicked, state, true)) return ctx;
        for (int[] c : db.footprint().cells(state.getValue(DecoBlock.FACING))) {
            BlockPos p = clicked.offset(-c[0], -c[1], -c[2]);
            if (level.getBlockState(p).canBeReplaced() && db.footprintFits(level, p, state, true))
                return BlockPlaceContext.at(ctx, p, ctx.getClickedFace());
        }
        return ctx;
    }

    @Override
    protected boolean canPlace(BlockPlaceContext ctx, BlockState state) {
        return super.canPlace(ctx, state) && (!(getBlock() instanceof DecoBlock db)
                || db.footprintFits(ctx.getLevel(), ctx.getClickedPos(), state, true));
    }
}
