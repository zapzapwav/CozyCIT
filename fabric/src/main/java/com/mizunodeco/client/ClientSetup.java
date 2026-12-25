package com.mizunodeco.client;

import com.mizunodeco.ModBlockEntities;
import com.mizunodeco.ModBlocks;
import com.mizunodeco.ModEntities;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.blockrenderlayer.v1.BlockRenderLayerMap;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderers;
import net.minecraft.world.level.block.Block;

/** Client entrypoint: renderers + per-block render layers (Fabric doesn't read model render_type). */
public final class ClientSetup implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        EntityRendererRegistry.register(ModEntities.SEAT.get(), SeatRenderer::new);
        EntityRendererRegistry.register(ModEntities.PANEL.get(), PanelRenderer::new);
        BlockEntityRenderers.register(ModBlockEntities.FRAME.get(), FrameRenderer::new);
        BlockEntityRenderers.register(ModBlockEntities.CLOTH_COVER.get(), ClothCoverRenderer::new);
        BlockEntityRenderers.register(ModBlockEntities.SHELF.get(), ShelfRenderer::new);
        BlockEntityRenderers.register(ModBlockEntities.STORAGE.get(), StorageRenderer::new);
        for (Block b : ModBlocks.ALL) BlockRenderLayerMap.INSTANCE.putBlock(b, RenderType.cutout());
        for (Block b : ModBlocks.TRANSLUCENT) BlockRenderLayerMap.INSTANCE.putBlock(b, RenderType.translucent());
        net.minecraft.client.gui.screens.MenuScreens.register(com.mizunodeco.FurnitureWorkbench.MENU.get(), FurnitureWorkbenchScreen::new);
        CreativeTabGui.init();   // single merged tab + pack tabs on its left
        NoPackNotice.init();     // chat notice when no supported pack is installed

        // wraps every block model of ours so FINE-rotated states render at 22.5° steps
        net.fabricmc.fabric.api.client.model.loading.v1.ModelLoadingPlugin.register(ctx ->
                ctx.modifyModelAfterBake().register((model, c) -> {
                    var top = c.topLevelId();
                    if (model != null && top != null
                            && top.id().getNamespace().equals(com.mizunodeco.MizunoDeco.MODID)
                            && !"inventory".equals(top.variant())) {
                        return new FineRotatedModel(model, ModBlocks.TRANSLUCENT.contains(
                                net.minecraft.core.registries.BuiltInRegistries.BLOCK.get(top.id())));
                    }
                    return model;
                }));
    }
}
