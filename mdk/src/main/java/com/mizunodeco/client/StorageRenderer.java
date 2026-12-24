package com.mizunodeco.client;

import com.mizunodeco.Settle;
import com.mizunodeco.StorageBlockEntity;
import com.mizunodeco.ToppingBlock;
import com.mojang.blaze3d.vertex.PoseStack;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.world.level.block.state.BlockState;

/** Draws the countertop and doily lying on a piece of furniture with an inventory. */
public class StorageRenderer implements BlockEntityRenderer<StorageBlockEntity> {
    public StorageRenderer(BlockEntityRendererProvider.Context ctx) {}

    @Override
    public void render(StorageBlockEntity be, float partialTick, PoseStack pose, MultiBufferSource buffer,
                       int packedLight, int packedOverlay) {
        if (be.getTopping().isAir() || be.getLevel() == null) return;
        double y = Settle.bodyHeight(be.getBlockState());
        double sunk = Settle.shapeShift(be.getBlockState(), be.getLevel(), be.getBlockPos()).y;
        boolean laid = be.getTopping().getValue(ToppingBlock.COVER) == ToppingBlock.Cover.LAID;
        draw(be.getTopping(), sunk + (laid ? y : 0), pose, buffer, packedLight, packedOverlay);
        if (!be.getOver().isAir())
            draw(be.getOver(), sunk + ToppingBlock.topOver(be.getTopping(), y) + ToppingBlock.CLEAR, pose, buffer, packedLight, packedOverlay);
    }

    /** Some cabinets have a top a tenth of a pixel larger than the block, so everything is a hair wider and higher. */
    private static final double HAIR = 0.15 / 16;

    private static void draw(BlockState topping, double y, PoseStack pose, MultiBufferSource buffer, int light, int overlay) {
        float wide = (float) (1 + 2 * HAIR);
        pose.pushPose();
        pose.translate(0.5, y + HAIR, 0.5);
        pose.scale(wide, 1, wide);
        pose.translate(-0.5, 0, -0.5);
        Minecraft.getInstance().getBlockRenderer().renderSingleBlock(topping, pose, buffer, light, overlay);
        pose.popPose();
    }
}
