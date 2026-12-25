package com.mizunodeco.mixin;

import com.mizunodeco.Settle;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Model and hitbox of things that stand on low tables, see {@link Settle}. */
@Mixin(BlockBehaviour.BlockStateBase.class)
public abstract class BlockStateBaseMixin {
    @Shadow @Final @Mutable private java.util.Optional<BlockBehaviour.OffsetFunction> offsetFunction;
    @Unique private boolean mizunodeco$settles;

    @Shadow public abstract Block getBlock();
    @Shadow public abstract VoxelShape getCollisionShape(BlockGetter level, BlockPos pos, CollisionContext ctx);
    @Shadow protected abstract net.minecraft.world.level.block.state.BlockState asState();

    @Inject(method = "<init>", at = @At("TAIL"))
    private void mizunodeco$init(CallbackInfo ci) {
        if (!Settle.settles(getBlock())) return;
        mizunodeco$settles = true;
        offsetFunction = java.util.Optional.of(Settle::offset);
    }

    @Unique
    private VoxelShape mizunodeco$move(VoxelShape shape, BlockGetter level, BlockPos pos) {
        Vec3 o = Settle.shapeShift(asState(), level, pos);
        return o == Vec3.ZERO || shape.isEmpty() ? shape : shape.move(o.x, o.y, o.z);
    }

    @Inject(method = "getShape(Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/phys/shapes/CollisionContext;)Lnet/minecraft/world/phys/shapes/VoxelShape;",
            at = @At("RETURN"), cancellable = true)
    private void mizunodeco$shape(BlockGetter level, BlockPos pos, CollisionContext ctx, CallbackInfoReturnable<VoxelShape> cir) {
        if (mizunodeco$settles) cir.setReturnValue(mizunodeco$move(cir.getReturnValue(), level, pos));
    }

    @Inject(method = "getCollisionShape(Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/phys/shapes/CollisionContext;)Lnet/minecraft/world/phys/shapes/VoxelShape;",
            at = @At("RETURN"), cancellable = true)
    private void mizunodeco$collision(BlockGetter level, BlockPos pos, CollisionContext ctx, CallbackInfoReturnable<VoxelShape> cir) {
        if (mizunodeco$settles) cir.setReturnValue(mizunodeco$move(cir.getReturnValue(), level, pos));
    }

    /** Entities look at the cells around them only for blocks that say they stick out. */
    @Inject(method = "hasLargeCollisionShape", at = @At("HEAD"), cancellable = true)
    private void mizunodeco$sticksOut(CallbackInfoReturnable<Boolean> cir) {
        if (mizunodeco$settles) cir.setReturnValue(true);
    }

    /** The two-argument form answers from the cache, which knows nothing of the table below. */
    @Inject(method = "getCollisionShape(Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/phys/shapes/VoxelShape;",
            at = @At("HEAD"), cancellable = true)
    private void mizunodeco$cachedCollision(BlockGetter level, BlockPos pos, CallbackInfoReturnable<VoxelShape> cir) {
        if (mizunodeco$settles) cir.setReturnValue(getCollisionShape(level, pos, CollisionContext.empty()));
    }
}
