package com.mizunodeco;

import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * A {@link DecoBlock} that also holds items: right-click opens a 27-slot chest-style inventory.
 * Same placement/hitbox behaviour as a normal deco block, plus a backing {@link StorageBlockEntity}.
 */
public class StorageBlock extends DecoBlock implements EntityBlock {
    public StorageBlock(Properties props, VoxelShape northShape, boolean solid, int mode, boolean sit) {
        super(props, northShape, solid, mode, sit);
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new StorageBlockEntity(pos, state);
    }

    /** A doily or countertop in hand goes on top instead of opening it. */
    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                              Player player, InteractionHand hand, BlockHitResult hit) {
        return stack.getItem() instanceof ToppingItem && hit.getDirection() == Direction.UP
                ? ItemInteractionResult.SKIP_DEFAULT_BLOCK_INTERACTION
                : super.useItemOn(stack, state, level, pos, player, hand, hit);
    }

    /** With a countertop, its slab is part of the hitbox. */
    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        VoxelShape s = super.getShape(state, level, pos, ctx);
        return level.getBlockEntity(pos) instanceof StorageBlockEntity be && !be.getTopping().isAir()
                ? Shapes.or(s, ToppingBlock.slab(be.getTopping())) : s;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (player.isShiftKeyDown() && hit.getDirection() == Direction.UP
                && player.getMainHandItem().isEmpty() && player.getOffhandItem().isEmpty()
                && level.getBlockEntity(pos) instanceof StorageBlockEntity be && !be.getTopping().isAir()) {
            if (!level.isClientSide) {
                BlockState t = be.takeTopping();
                if (!player.isCreative()) Block.popResource(level, pos.above(), new ItemStack(t.getBlock()));
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
        InteractionResult rot = trySneakRotate(state, level, pos, player);
        if (rot != null) return rot;
        if (!level.isClientSide) {
            BlockEntity be = level.getBlockEntity(pos);
            if (be instanceof StorageBlockEntity sbe) {
                player.openMenu(sbe);
                level.playSound(null, pos, SoundEvents.BARREL_OPEN, SoundSource.BLOCKS,
                        0.5F, level.getRandom().nextFloat() * 0.1F + 0.9F);
            }
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean moved) {
        if (!state.is(newState.getBlock())) {
            BlockEntity be = level.getBlockEntity(pos);
            if (be instanceof StorageBlockEntity sbe) {
                Containers.dropContents(level, pos, sbe);
                for (BlockState t; !(t = sbe.takeTopping()).isAir(); ) Block.popResource(level, pos, new ItemStack(t.getBlock()));
            }
        }
        super.onRemove(state, level, pos, newState, moved);
    }
}
