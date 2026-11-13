package com.mizunodeco;

import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

/**
 * 1.20.1 backport shim.
 *
 * <p>1.20.5 split {@code Block.use} into {@code useItemOn} (hand holds something) and
 * {@code useWithoutItem} (empty hand); 1.20.1 has only the single {@code use}. The blocks in this
 * mod are written against the split form — including {@code super.useItemOn(...)} chains between
 * our own classes — so rather than rewrite every body, each hierarchy root implements this
 * interface and routes vanilla's {@code use} through {@link #citUse}.
 *
 * <p>The split semantics are preserved exactly: an item interaction that returns PASS falls
 * through to the empty-hand branch, which is what PASS_TO_DEFAULT_BLOCK_INTERACTION meant.
 */
public interface CitUseCompat {

    /** Hand holds an item. Default = "not handled, fall through". */
    default InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                        Player player, InteractionHand hand, BlockHitResult hit) {
        return InteractionResult.PASS;
    }

    /** Hand is empty, or the item interaction passed. */
    default InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                             Player player, BlockHitResult hit) {
        return InteractionResult.PASS;
    }

    /** What every block's 1.20.1 {@code use} override delegates to. */
    default InteractionResult citUse(BlockState state, Level level, BlockPos pos, Player player,
                                     InteractionHand hand, BlockHitResult hit) {
        ItemStack stack = player.getItemInHand(hand);
        if (!stack.isEmpty()) {
            InteractionResult r = useItemOn(stack, state, level, pos, player, hand, hit);
            if (r != InteractionResult.PASS) return r;
        }
        return useWithoutItem(state, level, pos, player, hit);
    }
}
