package com.mizunodeco;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * A basin (cauldron / sink / bathtub) that holds up to 3 "buckets" of water. Right-click with an empty
 * hand raises the level by one (no item needed); right-click with an empty bucket lowers it by one and
 * returns a water bucket. The water is rendered by the blockstate at the height of the current level.
 */
public class WaterBasinBlock extends DecoBlock {
    public static final int MAX = 3;
    public static final IntegerProperty LEVEL = IntegerProperty.create("level", 0, MAX);

    public WaterBasinBlock(Properties props, VoxelShape northShape, boolean solid, int mode, boolean sit) {
        super(props, northShape, solid, mode, sit);
        registerDefaultState(this.stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(LEVEL, 0));
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        InteractionResult rot = trySneakRotate(state, level, pos, player);
        if (rot != null) return rot;
        int lvl = state.getValue(LEVEL);
        if (lvl < MAX) {                                   // empty hand: pour in one more level of water
            if (!level.isClientSide) {
                level.setBlock(pos, state.setValue(LEVEL, lvl + 1), 3);
                level.playSound(null, pos, SoundEvents.BUCKET_EMPTY, SoundSource.BLOCKS, 0.6F, 1.0F);
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
        return InteractionResult.PASS;
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                              Player player, InteractionHand hand, BlockHitResult hit) {
        int lvl = state.getValue(LEVEL);
        if (stack.is(Items.BUCKET) && lvl > 0) {           // empty bucket: scoop one level back out
            if (!level.isClientSide) {
                level.setBlock(pos, state.setValue(LEVEL, lvl - 1), 3);
                if (!player.isCreative()) { stack.shrink(1); giveOrDrop(player, new ItemStack(Items.WATER_BUCKET)); }
                level.playSound(null, pos, SoundEvents.BUCKET_FILL, SoundSource.BLOCKS, 1.0F, 1.0F);
            }
            return ItemInteractionResult.sidedSuccess(level.isClientSide);
        }
        if (stack.is(Items.WATER_BUCKET) && lvl < MAX) {   // water bucket also fills (returns empty bucket)
            if (!level.isClientSide) {
                level.setBlock(pos, state.setValue(LEVEL, lvl + 1), 3);
                if (!player.isCreative()) { stack.shrink(1); giveOrDrop(player, new ItemStack(Items.BUCKET)); }
                level.playSound(null, pos, SoundEvents.BUCKET_EMPTY, SoundSource.BLOCKS, 1.0F, 1.0F);
            }
            return ItemInteractionResult.sidedSuccess(level.isClientSide);
        }
        return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
    }

    private static void giveOrDrop(Player p, ItemStack s) {
        if (!p.getInventory().add(s)) p.drop(s, false);
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);   // FACING + FINE
        builder.add(LEVEL);
    }
}
