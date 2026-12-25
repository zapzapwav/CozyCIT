package com.mizunodeco.client;

import com.mizunodeco.MizunoDeco;
import com.mizunodeco.ModBlockEntities;
import com.mizunodeco.ModEntities;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;

/** Client-only: registers the seat entity renderer and the item-frame block-entity renderer. */
@EventBusSubscriber(modid = MizunoDeco.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class ClientSetup {
    /** Wraps every block model of ours so FINE-rotated states render at 22.5° steps. */
    @SubscribeEvent
    static void onModifyBaking(net.neoforged.neoforge.client.event.ModelEvent.ModifyBakingResult event) {
        event.getModels().replaceAll((loc, model) ->
                loc.id().getNamespace().equals(MizunoDeco.MODID) && !"inventory".equals(loc.variant())
                        ? new FineRotatedModel(model) : model);
    }

    @SubscribeEvent
    static void onRegisterRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(ModEntities.SEAT.get(), SeatRenderer::new);
        event.registerEntityRenderer(ModEntities.PANEL.get(), PanelRenderer::new);
        event.registerBlockEntityRenderer(ModBlockEntities.FRAME.get(), FrameRenderer::new);
        event.registerBlockEntityRenderer(ModBlockEntities.CLOTH_COVER.get(), ClothCoverRenderer::new);
        event.registerBlockEntityRenderer(ModBlockEntities.SHELF.get(), ShelfRenderer::new);
        event.registerBlockEntityRenderer(ModBlockEntities.STORAGE.get(), StorageRenderer::new);
    }

    @SubscribeEvent
    static void onRegisterScreens(net.neoforged.neoforge.client.event.RegisterMenuScreensEvent event) {
        event.register(com.mizunodeco.FurnitureWorkbench.MENU.get(), FurnitureWorkbenchScreen::new);
    }

    @SubscribeEvent
    static void onClientSetup(net.neoforged.fml.event.lifecycle.FMLClientSetupEvent event) {
        event.enqueueWork(ClientSetup::registerLayers);
    }

    /**
     * The layers our models ask for, also in the game's own list. The loader reads them from the
     * model, but a renderer that a mod brings along (Continuity's) draws items by that list, and
     * there glass came out as a solid white block.
     */
    private static void registerLayers() {
        var layers = com.mizunodeco.mixin.client.RenderLayersAccessor.mizunodeco$layers();
        for (var b : com.mizunodeco.ModBlocks.ALL)
            layers.put(b.get(), com.mizunodeco.ModBlocks.isGlass(b.getId().getPath())
                    ? net.minecraft.client.renderer.RenderType.translucent() : net.minecraft.client.renderer.RenderType.cutout());
    }

    private ClientSetup() {}
}
