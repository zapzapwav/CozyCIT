package com.mizunodeco.client;

import com.mizunodeco.Settle;
import com.mizunodeco.ToppingBlock;
import com.mizunodeco.ClothCoverBlockEntity;
import com.mojang.blaze3d.vertex.PoseStack;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Renders the table-like block a cloth cover replaced, using its normal baked model, while the
 * cloth block's own static model supplies the drape on top of it.
 */
public class ClothCoverRenderer implements BlockEntityRenderer<ClothCoverBlockEntity> {
    public ClothCoverRenderer(BlockEntityRendererProvider.Context ctx) {}

    @Override
    public void render(ClothCoverBlockEntity be, float partialTick, PoseStack pose, MultiBufferSource buffer,
                       int packedLight, int packedOverlay) {
        BlockState covered = be.getCovered();
        if (covered.isAir() || be.getLevel() == null) return;
        pose.pushPose();
        pose.translate(0, Settle.sunk(be.getBlockState(), be.getLevel(), be.getBlockPos()), 0);
        Minecraft.getInstance().getBlockRenderer()
                .renderSingleBlock(covered, pose, buffer, packedLight, packedOverlay);
        if (be.getOver().isAir()) {
            pose.popPose();
            return;
        }
        pose.translate(0, Settle.height(be.getBlockState(), be.getLevel(), be.getBlockPos()) + ToppingBlock.CLEAR, 0);
        Minecraft.getInstance().getBlockRenderer()
                .renderSingleBlock(be.getOver(), pose, buffer, packedLight, packedOverlay);
        pose.popPose();
    }
}
