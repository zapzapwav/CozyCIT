package com.mizunodeco.mixin;

import com.mizunodeco.Settle;

import net.minecraft.world.level.block.state.BlockState;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * The game refuses to cache the shape of a block with a model offset, since a cached shape cannot
 * follow it. {@link BlockStateBaseMixin} moves the shape of ours when it is asked for, so the
 * cache (which among other things keeps them safe from flowing water) is fine.
 */
@Mixin(targets = "net.minecraft.world.level.block.state.BlockBehaviour$BlockStateBase$Cache")
public abstract class BlockStateCacheMixin {
    @Redirect(method = "<init>", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/block/state/BlockState;hasOffsetFunction()Z"))
    private boolean mizunodeco$mayCache(BlockState state) {
        return state.hasOffsetFunction() && !Settle.settles(state.getBlock());
    }
}
