package com.mizunodeco;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.BlockHitResult;

/**
 * Tablecloth / tablerunner cover: applied with {@link ClothCoverItem} onto a table-like block, it
 * REPLACES that block in its own cell. The covered block's state is kept in
 * {@link ClothCoverBlockEntity} — the client renders it back via ClothCoverRenderer while this
 * block's own static model supplies the drape (y3..16 tablecloth / 0..16 runner). Shapes are
 * forwarded from the covered state so the cloth "is" the table, and the cell above stays free for
 * decorations — same mental model as the table-leg trapdoor top. Breaking the cloth restores the
 * covered block; the cloth item itself drops through the block's normal loot table.
 */
public class ClothCoverBlock extends HorizontalDirectionalBlock implements EntityBlock, CitUseCompat {
    public ClothCoverBlock(Properties props) {
        super(props);
        registerDefaultState(this.stateDefinition.any().setValue(FACING, Direction.NORTH));
    }

    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new ClothCoverBlockEntity(pos, state); }

    /** The stored covered state, or null when the BE is missing/empty (unloaded, mid-placement). */
    BlockState covered(BlockGetter level, BlockPos pos) {
        if (level.getBlockEntity(pos) instanceof ClothCoverBlockEntity be) {
            BlockState c = be.getCovered();
            // a stored cloth cover could recurse through the shape calls below — never forward it
            if (!c.isAir() && !(c.getBlock() instanceof ClothCoverBlock)) return c;
        }
        return null;
    }

    /** Height at which things stand on it. */
    double top(BlockState state, BlockGetter level, BlockPos pos) {
        BlockState host = covered(level, pos);
        return host == null ? 1 : Settle.height(host, level, pos);
    }

    /** May a doily go on top? */
    boolean takesDoily() { return !(this instanceof ToppingBlock t) || t.isCounter(); }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        BlockState c = covered(level, pos);
        return c != null ? c.getShape(level, pos, ctx) : Shapes.block();
    }

    @Override
    public VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        BlockState c = covered(level, pos);
        return c != null ? c.getCollisionShape(level, pos, ctx) : Shapes.block();
    }

    /**
     * Because the covered block is back at once, the game takes the cloth for not broken and drops
     * nothing; so a player's break drops it here.
     */
    @Override
    public void playerWillDestroy(Level level, BlockPos pos, BlockState state, net.minecraft.world.entity.player.Player player) {
        if (!level.isClientSide && !player.isCreative() && covered(level, pos) != null)
            Block.dropResources(state, level, pos, level.getBlockEntity(pos), player, player.getMainHandItem());
        super.playerWillDestroy(level, pos, state, player);
    }

    @Override
    public void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean moved) {
        if (!state.is(newState.getBlock())) {
            // Restore the covered block whenever the cloth is destroyed to air (player break,
            // explosion, /setblock air ...). Restoring ONLY into air keeps intentional non-air
            // replacements untouched and guards against loops: the nested setBlock swaps
            // air -> covered, so this handler never re-enters for the cloth. The cloth's own
            // item comes from its loot table (explosion) or playerWillDestroy, never from here.
            BlockState c = (!moved && newState.isAir()) ? covered(level, pos) : null;
            if (!level.isClientSide && level.getBlockEntity(pos) instanceof ClothCoverBlockEntity be && !be.getOver().isAir())
                Block.popResource(level, pos, new ItemStack(be.getOver().getBlock()));
            super.onRemove(state, level, pos, newState, moved);   // removes the block entity
            if (c != null) level.setBlock(pos, c, Block.UPDATE_ALL);
        } else {
            super.onRemove(state, level, pos, newState, moved);
        }
    }

    @Override
    public ItemStack getCloneItemStack(BlockGetter level, BlockPos pos, BlockState state) {
        return new ItemStack(this);   // pick-block gives the cloth item, never the covered block
    }

    @Override
    public void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, DecoBlock.FINE);
    }

    @Override
    public net.minecraft.world.InteractionResult useWithoutItem(BlockState state, net.minecraft.world.level.Level level,
            BlockPos pos, net.minecraft.world.entity.player.Player player, net.minecraft.world.phys.BlockHitResult hit) {
        net.minecraft.world.InteractionResult rot = DecoBlock.sneakRotate(state, level, pos, player);
        if (rot != null) {
            // turn the covered table with the cloth so drape and table stay aligned (the block
            // survives the state swap, so the block entity and its covered state are kept)
            if (!level.isClientSide && level.getBlockEntity(pos) instanceof ClothCoverBlockEntity be) {
                BlockState covered = be.getCovered();
                if (covered.hasProperty(DecoBlock.FINE)) be.setCovered(DecoBlock.advanceFine(covered));
            }
            return rot;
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
