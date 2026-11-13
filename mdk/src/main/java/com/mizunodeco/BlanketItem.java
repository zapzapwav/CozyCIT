package com.mizunodeco;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;

/**
 * A blanket is an ordinary block you can lay on the floor, but used on a bed it becomes a layer
 * on that bed instead.
 *
 * <p>The layer always lives in the cell above the bed's FOOT — the same cell a deco bed frame
 * uses — so the two stack rather than compete: on a frame it just sets the frame's blanket
 * property, on a bare vanilla bed it drops {@link ModBlocks#BLANKET_LAYER} there to hold it.
 * Either can be put on first, and removing one leaves the other alone.
 */
public class BlanketItem extends BlockItem {
    public BlanketItem(net.minecraft.world.level.block.Block block, Properties props) {
        super(block, props);
    }

    /** The cell a blanket layer belongs in for the bed at pos, or null if that is not a bed. */
    private static BlockPos bedAnchor(Level level, BlockPos pos, BlockState state) {
        if (!(state.getBlock() instanceof BedBlock)) return null;
        Direction facing = state.getValue(BedBlock.FACING);
        BlockPos foot = state.getValue(BedBlock.PART) == BedPart.FOOT
                ? pos : pos.relative(facing.getOpposite());
        return foot.above();
    }

    @Override
    public InteractionResult useOn(UseOnContext ctx) {
        Level level = ctx.getLevel();
        BlockPos clicked = ctx.getClickedPos();
        BlockState hitState = level.getBlockState(clicked);
        int idx = ModBlocks.blanketIndex(ctx.getItemInHand());

        if (idx >= 0) {
            // clicked a deco bed (or an existing blanket layer): hand it to that block
            if (hitState.getBlock() instanceof BedOverlayBlock) {
                if (!level.isClientSide) {
                    BedOverlayBlock.setBlanket(level, clicked, hitState, idx);
                    if (ctx.getPlayer() != null && !ctx.getPlayer().isCreative()) {
                        ctx.getItemInHand().shrink(1);
                    }
                }
                return InteractionResult.sidedSuccess(level.isClientSide);
            }
            // clicked a bare vanilla bed: put the carrier in the cell above its foot
            BlockPos anchor = bedAnchor(level, clicked, hitState);
            if (anchor != null) {
                BlockState there = level.getBlockState(anchor);
                if (there.getBlock() instanceof BedOverlayBlock) {
                    if (!level.isClientSide) {
                        BedOverlayBlock.setBlanket(level, anchor, there, idx);
                        if (ctx.getPlayer() != null && !ctx.getPlayer().isCreative()) {
                            ctx.getItemInHand().shrink(1);
                        }
                    }
                    return InteractionResult.sidedSuccess(level.isClientSide);
                }
                if (there.canBeReplaced()) {
                    if (!level.isClientSide) {
                        BlockState layer = ModBlocks.BLANKET_LAYER.get().defaultBlockState()
                                .setValue(DecoBlock.FACING, hitState.getValue(BedBlock.FACING))
                                .setValue(BedOverlayBlock.BLANKET, idx + 1);
                        level.setBlock(anchor, layer, 3);
                        level.playSound(null, anchor, net.minecraft.sounds.SoundEvents.WOOL_PLACE,
                                net.minecraft.sounds.SoundSource.BLOCKS, 0.8F, 1.0F);
                        if (ctx.getPlayer() != null && !ctx.getPlayer().isCreative()) {
                            ctx.getItemInHand().shrink(1);
                        }
                    }
                    return InteractionResult.sidedSuccess(level.isClientSide);
                }
            }
        }
        return super.useOn(ctx);
    }
}
