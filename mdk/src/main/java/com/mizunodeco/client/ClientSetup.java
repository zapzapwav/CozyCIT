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
        event.registerBlockEntityRenderer(ModBlockEntities.FRAME.get(), FrameRenderer::new);
        event.registerBlockEntityRenderer(ModBlockEntities.CLOTH_COVER.get(), ClothCoverRenderer::new);
        event.registerBlockEntityRenderer(ModBlockEntities.SHELF.get(), ShelfRenderer::new);
        event.registerBlockEntityRenderer(ModBlockEntities.STORAGE.get(), StorageRenderer::new);
    }

    private ClientSetup() {}
}
