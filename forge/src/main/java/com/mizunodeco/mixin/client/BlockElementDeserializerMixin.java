package com.mizunodeco.mixin.client;

import com.google.gson.JsonObject;
import org.joml.Vector3f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Vanilla rejects block-model elements outside the [-16, 32] range (the WHOLE model then fails to
 * load and renders as the pink/black missing block). Both loaders keep that vanilla check, so tall
 * CIT furniture (long curtains, hanging leaves/vines, ceiling saplings; y down to -32) needs it
 * removed. Targeted by name because BlockElement.Deserializer is a protected nested class.
 *
 * Cancellable HEAD injections, NOT @Overwrite: other mods lift the same limit (Steam 'n' Rails
 * injects into these exact methods), and an @Overwrite deletes their injection point, crashing at
 * mixin apply time depending on load order. With injections, whichever mod runs first returns the
 * same unclamped vector and the other simply never executes.
 */
@Mixin(targets = "net.minecraft.client.renderer.block.model.BlockElement$Deserializer")
public class BlockElementDeserializerMixin {
    @Shadow
    private Vector3f getVector3f(JsonObject json, String key) { throw new AssertionError(); }

    @Inject(method = "getFrom", at = @At("HEAD"), cancellable = true)
    private void mizunodeco$uncappedFrom(JsonObject json, CallbackInfoReturnable<Vector3f> cir) {
        cir.setReturnValue(this.getVector3f(json, "from"));
    }

    @Inject(method = "getTo", at = @At("HEAD"), cancellable = true)
    private void mizunodeco$uncappedTo(JsonObject json, CallbackInfoReturnable<Vector3f> cir) {
        cir.setReturnValue(this.getVector3f(json, "to"));
    }
}
