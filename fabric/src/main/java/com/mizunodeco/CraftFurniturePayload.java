package com.mizunodeco;

import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Client to server: make {@code count} of {@code item} at the open furniture workbench. */
public record CraftFurniturePayload(ResourceLocation item, int count) implements CustomPacketPayload {
    public static final Type<CraftFurniturePayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(MizunoDeco.MODID, "craft_furniture"));
    public static final StreamCodec<RegistryFriendlyByteBuf, CraftFurniturePayload> CODEC = StreamCodec.composite(
            ResourceLocation.STREAM_CODEC, CraftFurniturePayload::item,
            ByteBufCodecs.VAR_INT, CraftFurniturePayload::count,
            CraftFurniturePayload::new);

    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }

    static void register() {
        PayloadTypeRegistry.playC2S().register(TYPE, CODEC);
        ServerPlayNetworking.registerGlobalReceiver(TYPE, (msg, ctx) -> FurnitureWorkbench.craft(ctx.player(), msg.item(), msg.count()));
    }
}
