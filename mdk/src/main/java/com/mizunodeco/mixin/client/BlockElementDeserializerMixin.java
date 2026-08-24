package com.mizunodeco.mixin.client;

import com.google.gson.JsonObject;
import org.joml.Vector3f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;

/**
 * Vanilla rejects block-model elements outside the [-16, 32] range (the WHOLE model then fails to
 * load and renders as the pink/black missing block). NeoForge 1.21.1 keeps that vanilla check too
 * (verified in the patched BlockElement$Deserializer bytecode), so tall CIT furniture (long
 * curtains, hanging leaves/vines, ceiling saplings...) needs this on BOTH loaders. This mixin
 * removes the check so 3-block-tall hanging models (y down to -32) load. Targeted by name because
 * BlockElement.Deserializer is a protected nested class.
 */
@Mixin(targets = "net.minecraft.client.renderer.block.model.BlockElement$Deserializer")
public class BlockElementDeserializerMixin {
    @Shadow
    private Vector3f getVector3f(JsonObject json, String key) { throw new AssertionError(); }

    /** @author mizunodeco @reason skip the out-of-bounds validation */
    @Overwrite
    private Vector3f getFrom(JsonObject json) { return this.getVector3f(json, "from"); }

    /** @author mizunodeco @reason skip the out-of-bounds validation */
    @Overwrite
    private Vector3f getTo(JsonObject json) { return this.getVector3f(json, "to"); }
}
