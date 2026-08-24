package com.mizunodeco.client;

import com.mizunodeco.FrameBlock;
import com.mizunodeco.FrameBlockEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;

import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;

/** Renders the item held by a decorative frame, flat against whichever face it is mounted on. */
public class FrameRenderer implements BlockEntityRenderer<FrameBlockEntity> {
    private final ItemRenderer itemRenderer;

    public FrameRenderer(BlockEntityRendererProvider.Context ctx) {
        this.itemRenderer = ctx.getItemRenderer();
    }

    @Override
    public void render(FrameBlockEntity be, float partialTick, PoseStack pose, MultiBufferSource buffer,
                       int packedLight, int packedOverlay) {
        ItemStack stack = be.getItem();
        if (stack.isEmpty() || be.getLevel() == null) return;

        Direction facing = be.getBlockState().getValue(FrameBlock.FACING);
        pose.pushPose();
        pose.translate(0.5, 0.5, 0.5);

        double inset = 0.5 - 0.03;
        switch (facing) {
            case UP -> {                                   // lie flat on the floor, item faces up
                pose.mulPose(Axis.XP.rotationDegrees(-90));
                pose.translate(0.0, 0.0, -inset);
            }
            case DOWN -> {                                 // hang under the ceiling, item faces down
                pose.mulPose(Axis.XP.rotationDegrees(90));
                pose.translate(0.0, 0.0, -inset);
            }
            default -> {                                   // wall mount (unchanged behaviour)
                pose.mulPose(Axis.YP.rotationDegrees(-facing.toYRot()));
                pose.translate(0.0, 0.0, inset);
            }
        }
        pose.mulPose(Axis.ZP.rotationDegrees(be.getRotation() * 45.0F));
        pose.scale(0.55F, 0.55F, 0.55F);

        int light = LevelRenderer.getLightColor(be.getLevel(), be.getBlockPos().relative(facing));
        itemRenderer.renderStatic(stack, ItemDisplayContext.FIXED, light, OverlayTexture.NO_OVERLAY,
                pose, buffer, be.getLevel(), 0);
        pose.popPose();
    }
}
