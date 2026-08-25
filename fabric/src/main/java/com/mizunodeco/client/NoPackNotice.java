package com.mizunodeco.client;

import com.mizunodeco.runtime.CitFurniture;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;

/**
 * Tells the player why the creative tab is empty when the mod was installed without any supported
 * CIT pack. Without it the mod is silently inert, which reads as "the mod is broken".
 */
public final class NoPackNotice {

    /** Joining resets the chat, so wait a moment before posting or the notice is swallowed. */
    private static final int DELAY_TICKS = 40;

    private static int countdown = -1;
    private static boolean shown;

    public static void init() {
        ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> {
            if (!shown && CitFurniture.noPacksFound()) countdown = DELAY_TICKS;
        });
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (countdown < 0 || --countdown > 0) return;
            countdown = -1;
            LocalPlayer player = client.player;
            if (player == null) return;
            shown = true;
            com.mizunodeco.runtime.Log.info("no-pack notice shown to the player");
            player.displayClientMessage(
                    Component.translatable("mizunodeco.nopacks.title")
                            .withStyle(ChatFormatting.AQUA, ChatFormatting.BOLD), false);
            player.displayClientMessage(
                    Component.translatable("mizunodeco.nopacks.hint").withStyle(ChatFormatting.GRAY), false);
        });
    }

    private NoPackNotice() {}
}
