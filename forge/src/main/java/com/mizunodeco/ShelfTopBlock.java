package com.mizunodeco;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Invisible filler in the cell above a {@link ShelfBlock}: the shelf model is two blocks tall but
 * its own hitbox is clamped to its cell, so this block supplies the upper half's collision and
 * forwards clicks (guest placement, inventory opening) down to the shelf. Breaking it breaks the
 * shelf; the shelf removes it when it goes.
 */
public class ShelfTopBlock extends Block implements CitUseCompat {
    public ShelfTopBlock(Properties props) { super(props); }

    @Override public RenderShape getRenderShape(BlockState state) { return RenderShape.INVISIBLE; }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        BlockState below = level.getBlockState(pos.below());
        return below.getBlock() instanceof ShelfBlock sb ? sb.topOutline(below) : Shapes.empty();
    }

    @Override
    public VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        BlockState below = level.getBlockState(pos.below());
        return below.getBlock() instanceof ShelfBlock sb ? sb.topShape(below) : Shapes.empty();
    }

    @Override
    public boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        return level.getBlockState(pos.below()).getBlock() instanceof ShelfBlock;
    }

    @Override
    public BlockState updateShape(BlockState state, Direction dir, BlockState neighbor,
                                     LevelAccessor level, BlockPos pos, BlockPos neighborPos) {
        if (dir == Direction.DOWN && !(neighbor.getBlock() instanceof ShelfBlock)) {
            return Blocks.AIR.defaultBlockState();
        }
        return super.updateShape(state, dir, neighbor, level, pos, neighborPos);
    }

    @Override
    public InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                              Player player, InteractionHand hand, BlockHitResult hit) {
        BlockPos base = pos.below();
        BlockState bs = level.getBlockState(base);
        if (bs.getBlock() instanceof ShelfBlock sb) {
            InteractionResult r = sb.tryPlaceGuest(stack, bs, level, base, player, hit);
            if (r != null) return r;
        }
        return CitUseCompat.super.useItemOn(stack, state, level, pos, player, hand, hit);
    }

    @Override
    public InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        BlockPos base = pos.below();
        BlockState bs = level.getBlockState(base);
        if (bs.getBlock() instanceof ShelfBlock sb) {
            InteractionResult r = sb.tryPopGuest(bs, level, base, player, hit);
            if (r != null) return r;
            if (!player.isShiftKeyDown()) {
                // same as clicking the shelf itself with an empty hand: open the inventory.
                // 1.20.1's BlockState has no useWithoutItem, so call the shelf's own handler.
                return sb.useWithoutItem(bs, level, base, player, hit.withPosition(base));
            }
        }
        return CitUseCompat.super.useWithoutItem(state, level, pos, player, hit);
    }

    @Override
    public void playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        BlockPos base = pos.below();
        if (!level.isClientSide && level.getBlockState(base).getBlock() instanceof ShelfBlock) {
            level.destroyBlock(base, true);
        }
        super.playerWillDestroy(level, pos, state, player);
    }

    /** 1.20.1 has a single use(); {@link CitUseCompat} restores the 1.20.5 split semantics. */
    @Override
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player,
                                 InteractionHand hand, BlockHitResult hit) {
        return citUse(state, level, pos, player, hand, hit);
    }
}
