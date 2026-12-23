package com.mizunodeco;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;

/**
 * Item for the deco bed overlays: right-click ANY part of a placed vanilla bed and the overlay
 * snaps into the cell above the bed's FOOT part (the model extends toward the head), aligned to
 * the bed's facing. Anywhere else it places like a normal block.
 */
public class BedDecoItem extends BlockItem {
    public BedDecoItem(Block block, Properties props) {
        super(block, props);
    }

    @Override
    public BlockPlaceContext updatePlacementContext(BlockPlaceContext ctx) {
        BlockPos clicked = ctx.getClickedPos().relative(ctx.getClickedFace().getOpposite());
        BlockState s = ctx.getLevel().getBlockState(clicked);
        if (s.getBlock() instanceof BedBlock) {
            Direction facing = s.getValue(BedBlock.FACING);
            // anchor above the FOOT part: the overlay model extends from its anchor toward the
            // bed's facing (the head side), so this covers both bed cells exactly
            BlockPos foot = s.getValue(BedBlock.PART) == BedPart.FOOT
                    ? clicked : clicked.relative(facing.getOpposite());
            // a double blanket hangs over the bed on the right; if the only neighbour is on the
            // left, start from that one instead
            if (getBlock() instanceof BedCoverBlock c && c.wide
                    && !isFoot(ctx, foot.relative(facing.getClockWise()), facing)
                    && isFoot(ctx, foot.relative(facing.getCounterClockWise()), facing)) {
                foot = foot.relative(facing.getCounterClockWise());
            }
            BlockPos anchor = foot.above();
            // the blanket carrier is replaceable, so a frame can still go on a blanketed bed;
            // BedOverlayBlock.getStateForPlacement carries the blanket across
            if (!ctx.getLevel().getBlockState(anchor).canBeReplaced()) return null;
            return BlockPlaceContext.at(ctx, anchor, ctx.getClickedFace());
        }
        return ctx;
    }

    private static boolean isFoot(BlockPlaceContext ctx, BlockPos pos, Direction facing) {
        BlockState s = ctx.getLevel().getBlockState(pos);
        return s.getBlock() instanceof BedBlock && s.getValue(BedBlock.PART) == BedPart.FOOT
                && s.getValue(BedBlock.FACING) == facing;
    }
}
