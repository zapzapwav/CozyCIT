package com.mizunodeco;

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

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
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
            if (be instanceof StorageBlockEntity sbe) Containers.dropContents(level, pos, sbe);
        }
        super.onRemove(state, level, pos, newState, moved);
    }
}
