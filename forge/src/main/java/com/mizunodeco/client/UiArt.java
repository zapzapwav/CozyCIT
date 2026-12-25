package com.mizunodeco.client;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;

/**
 * Interface pieces cut from the game's own GUI textures. Nothing here is drawn by us, so the
 * furniture screens look like the rest of the interface under whatever resource pack is active.
 */
final class UiArt {
    /** Width a side tab sticks out of the window, and its height. */
    static final int TAB_OUT = 28, TAB_H = 28;
    static final int TEXT = 0x404040;

    private static final ResourceLocation CHEST = new ResourceLocation("textures/gui/container/generic_54.png");
    private static final ResourceLocation CUTTER = new ResourceLocation("textures/gui/container/stonecutter.png");
    // 1.20.1 has no separate sprites yet: these pictures sit side by side in larger sheets
    private static final ResourceLocation TABS = new ResourceLocation("textures/gui/advancements/tabs.png");
    private static final ResourceLocation WIDGETS = new ResourceLocation("textures/gui/widgets.png");
    private static final ResourceLocation CREATIVE = new ResourceLocation("textures/gui/container/creative_inventory/tabs.png");
    private static final int BUTTON_OFF = 46, BUTTON = 66, BUTTON_HOVER = 86;

    private static void button(GuiGraphics g, int x, int y, int w, int h, int v) { g.blitNineSliced(WIDGETS, x, y, w, h, 3, 200, 20, 0, v); }

    private static void part(GuiGraphics g, ResourceLocation tex, int x, int y, int w, int h, int u, int v, int uw, int vh) {
        g.blit(tex, x, y, w, h, u, v, uw, vh, 256, 256);
    }

    /** The large chest window (176 x 222, six rows of nine and the player's inventory), made wider on the right. */
    static void chestWindow(GuiGraphics g, int x, int y, int w) {
        part(g, CHEST, x + 169, y, w - 176, 222, 170, 0, 1, 222);
        part(g, CHEST, x, y, 169, 222, 0, 0, 169, 222);
        part(g, CHEST, x + w - 7, y, 7, 222, 169, 0, 7, 222);
    }

    /** A sunken area, stretched from the stonecutter's recipe list. */
    static void well(GuiGraphics g, int x, int y, int w, int h) { sunken(g, x, y, w, h, 51, 14, 66, 56); }

    /** A scroll bar's groove, stretched from the stonecutter's. */
    static void groove(GuiGraphics g, int x, int y, int h) { sunken(g, x, y, 14, h, 118, 14, 14, 56); }

    private static void sunken(GuiGraphics g, int x, int y, int w, int h, int u, int v, int uw, int vh) {
        int[] dx = {0, 2, w - 2}, dw = {2, w - 4, 2}, su = {0, 2, uw - 2}, sw = {2, uw - 4, 2};
        int[] dy = {0, 2, h - 2}, dh = {2, h - 4, 2}, sv = {0, 2, vh - 2}, sh = {2, vh - 4, 2};
        for (int i = 0; i < 3; i++) for (int j = 0; j < 3; j++)
            part(g, CUTTER, x + dx[i], y + dy[j], dw[i], dh[j], u + su[i], v + sv[j], sw[i], sh[j]);
    }

    static void scroller(GuiGraphics g, int x, int y, boolean on) { g.blit(CREATIVE, x, y, on ? 232 : 244, 0, 12, 15); }
    static void slot(GuiGraphics g, int x, int y) { g.blit(CHEST, x, y, 7, 17, 18, 18); }
    /** Marks the chosen cell with the highlighted button's colours. */
    static void chosen(GuiGraphics g, int x, int y) { button(g, x, y, 18, 18, BUTTON_HOVER); }

    /** A tab joined to the left edge of a window whose left side is at {@code left}. */
    static void tab(GuiGraphics g, int left, int y, boolean on) { g.blit(TABS, left - TAB_OUT, y, 32, on ? 92 : 64, 32, TAB_H); }

    static void arrowButton(GuiGraphics g, int x, int y, int w, int h, boolean up, boolean on, boolean hover) {
        button(g, x, y, w, h, !on ? BUTTON_OFF : hover ? BUTTON_HOVER : BUTTON);
        int cx = x + w / 2, ty = y + (h - 5) / 2;
        for (int r = 0; r < 5; r++) {
            int half = up ? r + 1 : 5 - r;
            g.fill(cx - half, ty + r, cx + half, ty + r + 1, on ? 0xFFFFFFFF : 0xFF7A7A7A);
        }
    }

    private UiArt() {}
}
