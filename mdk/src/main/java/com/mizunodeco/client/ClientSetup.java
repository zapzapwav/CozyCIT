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
    @SubscribeEvent
    static void onRegisterRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(ModEntities.SEAT.get(), SeatRenderer::new);
        event.registerBlockEntityRenderer(ModBlockEntities.FRAME.get(), FrameRenderer::new);
        event.registerBlockEntityRenderer(ModBlockEntities.CLOTH_COVER.get(), ClothCoverRenderer::new);
        event.registerBlockEntityRenderer(ModBlockEntities.SHELF.get(), ShelfRenderer::new);
    }

    private ClientSetup() {}
}
