package com.mizunodeco.client;

import com.mizunodeco.PanelEntity;
import com.mojang.blaze3d.vertex.PoseStack;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.resources.ResourceLocation;

/** Draws a hanging cupboard door or drawer with the model of its block. */
public class PanelRenderer extends EntityRenderer<PanelEntity> {
    public PanelRenderer(EntityRendererProvider.Context ctx) { super(ctx); }

    @Override
    public void render(PanelEntity panel, float yaw, float partialTick, PoseStack pose, MultiBufferSource buffer, int light) {
        if (!panel.state().isAir()) {
            pose.pushPose();
            pose.translate(-0.5, 0, -0.5);
            Minecraft.getInstance().getBlockRenderer().renderSingleBlock(panel.state(), pose, buffer, light, OverlayTexture.NO_OVERLAY);
            pose.popPose();
        }
        super.render(panel, yaw, partialTick, pose, buffer, light);
    }

    @Override
    public ResourceLocation getTextureLocation(PanelEntity panel) { return TextureAtlas.LOCATION_BLOCKS; }
}
