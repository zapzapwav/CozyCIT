package com.mizunodeco;

import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;

/**
 * The tablecloth/tablerunner item: right-click a table-like block and the cloth REPLACES it in
 * its own cell ({@link ClothCoverBlock}), remembering the covered block in the block entity so it
 * keeps rendering and comes back when the cloth is broken. The cloth can ONLY be applied as a
 * cover — clicking anything unsuitable does nothing (no standalone placement).
 */
public class ClothCoverItem extends BlockItem {
    public ClothCoverItem(Block block, Properties props) {
        super(block, props);
    }

    /**
     * Table-like: something to drape over (non-empty collision), never a block entity (chests /
     * our storages would silently swallow their contents), never another cover, and none of the
     * blocks whose onRemove has side effects a replace-and-restore would corrupt or duplicate
     * (multi-cell pieces, towel racks, framed signs pop their parts on removal).
     */
    static boolean coverable(BlockState state, Level level, BlockPos pos) {
        if (state.getCollisionShape(level, pos).isEmpty() || state.hasBlockEntity()) return false;
        Block b = state.getBlock();
        return !(b instanceof ClothCoverBlock) && !(b instanceof MultiDecoBlock)
                && !(b instanceof DecoBlock d && d.footprint() != null) && !(b instanceof WideFillerBlock)
                && !(b instanceof TowelRackBlock) && !(b instanceof FramedSignBlock);
    }

    @Override
    public InteractionResult useOn(UseOnContext ctx) {
        Level level = ctx.getLevel();
        BlockPos pos = ctx.getClickedPos();
        BlockState target = level.getBlockState(pos);
        if (!coverable(target, level, pos)) return InteractionResult.PASS;

        if (!level.isClientSide) {
            BlockState cloth = getBlock().defaultBlockState()
                    .setValue(ClothCoverBlock.FACING, ctx.getHorizontalDirection());
            cover(level, pos, target, cloth);

            Player player = ctx.getPlayer();
            ItemStack stack = ctx.getItemInHand();
            if (player == null || !player.isCreative()) stack.shrink(1);
            SoundType st = cloth.getSoundType();
            level.playSound(null, pos, st.getPlaceSound(), SoundSource.BLOCKS,
                    (st.getVolume() + 1.0F) / 2.0F, st.getPitch() * 0.8F);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    /** Puts the cover into the cell of {@code target}, which it remembers. */
    static void cover(Level level, BlockPos pos, BlockState target, BlockState cloth) {
        // A table leg carrying a trapdoor top would pop the trapdoor item in its onRemove
        // when replaced; the stored state keeps the top so it would ALSO come back on
        // restore — a dupe. Silently clear the TOP first (same-block state change, no pop),
        // while `target` still records the original state with the top intact.
        if (target.getBlock() instanceof TableLegBlock
                && target.getValue(TableLegBlock.TOP) != TableLegBlock.Top.NONE) {
            level.setBlock(pos, target.setValue(TableLegBlock.TOP, TableLegBlock.Top.NONE),
                    Block.UPDATE_INVISIBLE | Block.UPDATE_KNOWN_SHAPE);
        }
        level.setBlock(pos, cloth, Block.UPDATE_ALL);
        if (level.getBlockEntity(pos) instanceof ClothCoverBlockEntity be) be.setCovered(target);
    }
}
