package com.mizunodeco;

import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/** Item of a cupboard door or drawer front: also goes on a wall whose front cell is in use. */
public class PanelItem extends FootprintItem {
    public PanelItem(Block block, Properties props) { super(block, props); }

    @Override
    public InteractionResult place(BlockPlaceContext ctx) {
        InteractionResult placed = super.place(ctx);
        if (placed.consumesAction() || !ctx.getClickedFace().getAxis().isHorizontal()) return placed;
        Level level = ctx.getLevel();
        BlockPos pos = ctx.getClickedPos();
        BlockState state = getBlock().getStateForPlacement(ctx);
        if (state == null || level.isOutsideBuildHeight(pos) || StorageBlock.panelFacing(level, pos, state)
                || !upperFits(level, pos, state)) return placed;
        if (!level.isClientSide) {
            PanelEntity.hang(level, pos, state, null);
            level.playSound(null, pos, state.getSoundType().getPlaceSound(), SoundSource.BLOCKS, 1.0F, 0.8F);
        }
        if (ctx.getPlayer() == null || !ctx.getPlayer().getAbilities().instabuild) ctx.getItemInHand().shrink(1);
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    /** The rest of a tall door must not end up inside a wall or on another door. */
    private boolean upperFits(Level level, BlockPos pos, BlockState state) {
        if (!(getBlock() instanceof DecoBlock d) || d.footprint() == null) return true;
        for (int[] c : d.footprint().cells(state.getValue(DecoBlock.FACING))) {
            BlockPos p = pos.offset(c[0], c[1], c[2]);
            if (level.getBlockState(p).isCollisionShapeFullBlock(level, p) || StorageBlock.panelFacing(level, p, state)) return false;
        }
        return true;
    }
}
