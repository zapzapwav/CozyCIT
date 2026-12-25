package com.mizunodeco.client;

import com.mizunodeco.ShelfBlock;
import com.mizunodeco.ShelfBlockEntity;
import com.mojang.blaze3d.vertex.PoseStack;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Renders the guest blocks displayed in a shelf's compartments. Each guest sits centered on its
 * slot's board, scaled down just enough to fit the compartment (small deco blocks keep their
 * natural size; a full cube shrinks instead of clipping through the board above).
 */
public class ShelfRenderer implements BlockEntityRenderer<ShelfBlockEntity> {
    public ShelfRenderer(BlockEntityRendererProvider.Context ctx) {}

    @Override
    public void render(ShelfBlockEntity be, float partialTick, PoseStack pose, MultiBufferSource buffer,
                       int packedLight, int packedOverlay) {
        if (be.getLevel() == null || !(be.getBlockState().getBlock() instanceof ShelfBlock shelf)) return;
        float[][] slots = shelf.slots();
        Direction facing = be.getBlockState().getValue(ShelfBlock.FACING);
        int fine = be.getBlockState().hasProperty(ShelfBlock.FINE) ? be.getBlockState().getValue(ShelfBlock.FINE) : 0;
        double sunk = com.mizunodeco.Settle.sunk(be.getBlockState(), be.getLevel(), be.getBlockPos());   // on a rug
        if (fine != 0) {
            // follow the shelf's fine rotation (clockwise from above = negative around +Y)
            pose.pushPose();
            pose.translate(0.5, 0, 0.5);
            pose.mulPose(com.mojang.math.Axis.YP.rotationDegrees(-22.5f * fine));
            pose.translate(-0.5, 0, -0.5);
        }

        for (int i = 0; i < slots.length && i < ShelfBlockEntity.MAX_SLOTS; i++) {
            BlockState guest = be.getGuest(i);
            if (guest.isAir()) continue;
            float[] s = slots[i];
            float w = s[3] - s[0], h = s[4] - s[1], d = s[5] - s[2];

            // visual size of the guest from its outline shape; fall back to a full cube
            float gw = 16, gh = 16, gd = 16;
            try {
                VoxelShape shape = guest.getShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
                if (!shape.isEmpty()) {
                    AABB b = shape.bounds();
                    gw = (float)(b.getXsize() * 16); gh = (float)(b.getYsize() * 16); gd = (float)(b.getZsize() * 16);
                }
            } catch (Throwable ignored) {}
            float margin = 0.5f;
            float scale = Math.min(1.0f, Math.min((w - margin) / Math.max(gw, 0.01f),
                          Math.min((h - margin) / Math.max(gh, 0.01f), (d - margin) / Math.max(gd, 0.01f))));

            // slot center-bottom, rotated from north-local px into world space
            float lx = (s[0] + s[3]) / 2f / 16f, ly = s[1] / 16f, lz = (s[2] + s[5]) / 2f / 16f;
            float wx, wz;
            switch (facing) {
                case EAST  -> { wx = 1 - lz; wz = lx;     }
                case SOUTH -> { wx = 1 - lx; wz = 1 - lz; }
                case WEST  -> { wx = lz;     wz = 1 - lx; }
                default    -> { wx = lx;     wz = lz;     }
            }

            pose.pushPose();
            pose.translate(wx, ly + 0.001f + sunk, wz);
            pose.scale(scale, scale, scale);
            pose.translate(-0.5f, 0, -0.5f);
            Minecraft.getInstance().getBlockRenderer()
                    .renderSingleBlock(guest, pose, buffer, packedLight, packedOverlay);
            pose.popPose();
        }
        if (fine != 0) pose.popPose();
    }

    @Override
    public AABB getRenderBoundingBox(ShelfBlockEntity be) {
        // guests can sit in the upper tiers and in the cell beside
        BlockPos p = be.getBlockPos();
        return new AABB(p.getX() - 1, p.getY(), p.getZ() - 1, p.getX() + 2, p.getY() + 3, p.getZ() + 2);
    }
}
