package com.mizunodeco.client;

import com.mizunodeco.MizunoDeco;
import com.mizunodeco.runtime.CitFurniture;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/**
 * Tells the player why the creative tab is empty when the mod was installed without any supported
 * CIT pack. Without it the mod is silently inert, which reads as "the mod is broken".
 */
@EventBusSubscriber(modid = MizunoDeco.MODID, value = Dist.CLIENT)
public final class NoPackNotice {

    /** Joining resets the chat, so wait a moment before posting or the notice is swallowed. */
    private static final int DELAY_TICKS = 40;

    private static int countdown = -1;
    private static boolean shown;

    @SubscribeEvent
    static void onLoggingIn(ClientPlayerNetworkEvent.LoggingIn event) {
        if (!shown && CitFurniture.noPacksFound()) countdown = DELAY_TICKS;
    }

    @SubscribeEvent
    static void onClientTick(ClientTickEvent.Post event) {
        if (countdown < 0 || --countdown > 0) return;
        countdown = -1;
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) return;
        shown = true;
        com.mizunodeco.runtime.Log.info("no-pack notice shown to the player");
        player.displayClientMessage(
                Component.translatable("mizunodeco.nopacks.title")
                        .withStyle(ChatFormatting.AQUA, ChatFormatting.BOLD), false);
        player.displayClientMessage(
                Component.translatable("mizunodeco.nopacks.hint").withStyle(ChatFormatting.GRAY), false);
    }

    private NoPackNotice() {}
}
