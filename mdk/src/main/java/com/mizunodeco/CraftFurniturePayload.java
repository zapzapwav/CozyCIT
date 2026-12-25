package com.mizunodeco;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

/** Client to server: make {@code count} of {@code item} at the open furniture workbench. */
public record CraftFurniturePayload(ResourceLocation item, int count) implements CustomPacketPayload {
    public static final Type<CraftFurniturePayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(MizunoDeco.MODID, "craft_furniture"));
    public static final StreamCodec<RegistryFriendlyByteBuf, CraftFurniturePayload> CODEC = StreamCodec.composite(
            ResourceLocation.STREAM_CODEC, CraftFurniturePayload::item,
            ByteBufCodecs.VAR_INT, CraftFurniturePayload::count,
            CraftFurniturePayload::new);

    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }

    static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToServer(TYPE, CODEC, (msg, ctx) -> {
            if (ctx.player() instanceof ServerPlayer p) FurnitureWorkbench.craft(p, msg.item(), msg.count());
        });
    }
}
