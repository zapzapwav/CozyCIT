package com.mizunodeco;

import java.util.function.Supplier;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.simple.SimpleChannel;

/** Client to server: make {@code count} of {@code item} at the open furniture workbench. */
public record CraftFurniturePayload(ResourceLocation item, int count) {
    private static final String VERSION = "1";
    public static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            new ResourceLocation(MizunoDeco.MODID, "main"), () -> VERSION, VERSION::equals, VERSION::equals);

    static void register() {
        CHANNEL.registerMessage(0, CraftFurniturePayload.class, CraftFurniturePayload::write, CraftFurniturePayload::read, CraftFurniturePayload::handle);
    }

    private void write(FriendlyByteBuf buf) { buf.writeResourceLocation(item).writeVarInt(count); }
    private static CraftFurniturePayload read(FriendlyByteBuf buf) { return new CraftFurniturePayload(buf.readResourceLocation(), buf.readVarInt()); }

    private void handle(Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            if (ctx.get().getSender() != null) FurnitureWorkbench.craft(ctx.get().getSender(), item, count);
        });
        ctx.get().setPacketHandled(true);
    }
}
