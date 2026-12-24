package com.mizunodeco.mixin.client;

import com.mizunodeco.Settle;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.HitResult;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Things on a low table can be targeted where they are drawn, see {@link Settle#pick}. */
@Mixin(Entity.class)
public abstract class EntityPickMixin {
    @Inject(method = "pick", at = @At("RETURN"), cancellable = true)
    private void mizunodeco$pick(double reach, float partialTick, boolean fluids, CallbackInfoReturnable<HitResult> cir) {
        Entity self = (Entity) (Object) this;
        if (!self.level().isClientSide) return;
        HitResult lowered = Settle.pick(self, reach, partialTick, cir.getReturnValue());
        if (lowered != null) cir.setReturnValue(lowered);
    }
}
