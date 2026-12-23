package com.mizunodeco.mixin.client;

import com.mizunodeco.client.LatticeMips;
import com.mojang.blaze3d.platform.NativeImage;

import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.resources.ResourceLocation;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Keeps the holes of our lattice textures open in the smaller texture levels, see {@link LatticeMips}. */
@Mixin(SpriteContents.class)
public abstract class SpriteContentsMixin {
    @Shadow @Final private ResourceLocation name;
    @Shadow NativeImage[] byMipLevel;

    @Inject(method = "increaseMipLevel", at = @At("TAIL"))
    private void mizunodeco$keepHoles(int level, CallbackInfo ci) {
        if ("mizunodeco".equals(name.getNamespace())) LatticeMips.keepHoles(byMipLevel);
    }
}
