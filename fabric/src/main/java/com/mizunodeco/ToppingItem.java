package com.mizunodeco;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.piston.PistonHeadBlock;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Item of a {@link ToppingBlock}: clicking the top of a block (or any side of a table leg) puts it
 * into that block's cell; anywhere else, and while sneaking, it is placed like any other block.
 */
public class ToppingItem extends ClothCoverItem {
    public ToppingItem(Block block, Properties props) { super(block, props); }

    @Override
    public InteractionResult useOn(UseOnContext ctx) {
        InteractionResult r = ctx.isSecondaryUseActive() ? null : cover(ctx);
        return r != null ? r : place(new BlockPlaceContext(ctx));
    }

    private InteractionResult cover(UseOnContext ctx) {
        Level level = ctx.getLevel();
        BlockPos pos = ctx.getClickedPos();
        BlockState host = level.getBlockState(pos);
        Block b = host.getBlock();
        ToppingBlock own = (ToppingBlock) getBlock();
        if (ctx.getClickedFace() != Direction.UP && !(b instanceof TableLegBlock)) return null;

        // a doily on something that is covered already
        if (b instanceof ClothCoverBlock c && level.getBlockEntity(pos) instanceof ClothCoverBlockEntity be) {
            if (own.isCounter() || !be.getOver().isAir() || !c.takesDoily()) return null;
            if (!level.isClientSide) be.setOver(own.defaultBlockState()
                    .setValue(ToppingBlock.FACING, ctx.getHorizontalDirection().getOpposite())
                    .setValue(ToppingBlock.COVER, ToppingBlock.Cover.LAID));
            return done(ctx);
        }
        // furniture with an inventory keeps its block entity, so it wears the topping itself
        if (b instanceof StorageBlock s && s.footprint() == null
                && level.getBlockEntity(pos) instanceof StorageBlockEntity be && !(be instanceof ShelfBlockEntity)) {
            BlockState t = own.on(host, level, pos, ctx.getHorizontalDirection());
            if (t == null || !be.canTakeTopping(t)) return null;
            if (!level.isClientSide) be.addTopping(t);
            return done(ctx);
        }
        if (!coverable(host, level, pos) || b instanceof DoorBlock || b instanceof BedBlock || b instanceof PistonHeadBlock
                || b instanceof SofaBlock || b instanceof DecoBlock d && d.isSeat()
                || Settle.settles(b) && Settle.shapeShift(host, level, pos).y < 0) return null;
        BlockState t = own.on(host, level, pos, ctx.getHorizontalDirection());
        if (t == null) return null;
        if (!level.isClientSide) cover(level, pos, host, t);
        return done(ctx);
    }

    private InteractionResult done(UseOnContext ctx) {
        Level level = ctx.getLevel();
        if (!level.isClientSide) {
            Player player = ctx.getPlayer();
            if (player == null || !player.isCreative()) ctx.getItemInHand().shrink(1);
            SoundType st = getBlock().defaultBlockState().getSoundType();
            level.playSound(null, ctx.getClickedPos(), st.getPlaceSound(), SoundSource.BLOCKS,
                    (st.getVolume() + 1.0F) / 2.0F, st.getPitch() * 0.8F);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
}
