package com.mizunodeco.mixin.client;

import com.mizunodeco.BedOverlayBlock;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BedRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.entity.BedBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * While one of the mod's deco-bed overlays covers a vanilla bed, hide the vanilla bed's LEGS —
 * the deco frame supplies its own legs/boards, but the vanilla mattress must keep rendering
 * (the overlays are frame-only models). The overlay anchors above the FOOT part, so both bed
 * halves resolve to that cell to decide. Visibility is set on every render call, so mixed
 * covered/uncovered beds in the same frame stay correct.
 */
@Mixin(BedRenderer.class)
public class BedRendererMixin {
    @Shadow @Final private ModelPart headRoot;
    @Shadow @Final private ModelPart footRoot;

    @Inject(method = "render(Lnet/minecraft/world/level/block/entity/BedBlockEntity;FLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;II)V",
            at = @At("HEAD"))
    private void mizunodeco$hideCoveredLegs(BedBlockEntity be, float partialTick, PoseStack pose,
                                            MultiBufferSource buffers, int packedLight, int packedOverlay,
                                            CallbackInfo ci) {
        boolean covered = false;
        Level level = be.getLevel();
        BlockState state = be.getBlockState();
        if (level != null && state.getBlock() instanceof BedBlock) {
            Direction facing = state.getValue(BedBlock.FACING);
            BlockPos foot = state.getValue(BedBlock.PART) == BedPart.FOOT
                    ? be.getBlockPos() : be.getBlockPos().relative(facing.getOpposite());
            covered = level.getBlockState(foot.above()).getBlock() instanceof BedOverlayBlock;
        }
        mizunodeco$setLegs(headRoot, !covered);
        mizunodeco$setLegs(footRoot, !covered);
    }

    private static void mizunodeco$setLegs(ModelPart root, boolean visible) {
        for (String n : new String[]{"left_leg", "right_leg"}) {
            try { root.getChild(n).visible = visible; } catch (Exception ignored) {}
        }
    }
}
