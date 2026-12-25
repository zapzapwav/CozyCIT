package com.mizunodeco.client;

import java.util.ArrayList;
import java.util.List;

import com.mizunodeco.FurnitureWorkbench;
import com.mizunodeco.ModBlocks;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

/**
 * The pack tabs joined to the left edge of a window: "all" (-1) and one per installed pack. Three
 * show at a time; the arrows and the mouse wheel page through the rest. The column starts at the top
 * of the window and is exactly {@code height} tall: the arrows take what the tabs leave.
 */
final class SideTabs {
    private static final int VISIBLE = 3, ARROW_W = 20;
    private final int height, arrowH;
    private int offset;

    SideTabs(int height) {
        this.height = height;
        arrowH = (height - VISIBLE * UiArt.TAB_H - 5) / 2;
    }

    private static int count() { return ModBlocks.PACK_NAMES.length + 1; }
    private static int maxOffset() { return Math.max(0, count() - VISIBLE); }
    private int tabsTop(int top) { return top + arrowH + 2; }
    private int downTop(int top) { return top + height - arrowH; }
    private static boolean in(double mx, double my, int x, int y, int w, int h) { return mx >= x && mx < x + w && my >= y && my < y + h; }
    private boolean overUp(int left, int top, double mx, double my) { return in(mx, my, left - ARROW_W - 2, top, ARROW_W, arrowH); }
    private boolean overDown(int left, int top, double mx, double my) { return in(mx, my, left - ARROW_W - 2, downTop(top), ARROW_W, arrowH); }

    /** Pack index of the tab under the mouse (-1 = all), or -2. */
    int at(int left, int top, double mx, double my) {
        for (int s = 0; s < Math.min(VISIBLE, count()); s++)
            if (in(mx, my, left - 24, tabsTop(top) + s * UiArt.TAB_H, 24, UiArt.TAB_H - 1)) return offset + s - 1;
        return -2;
    }

    /** Pages so that the tab of this pack is among those shown. */
    void show(int pack) {
        int i = pack + 1;
        if (i < offset || i >= offset + VISIBLE) offset = i / VISIBLE * VISIBLE;
        offset = Math.min(offset, maxOffset());
    }

    void render(GuiGraphics g, int left, int top, int selected, int mx, int my) {
        offset = Math.min(offset, maxOffset());
        if (maxOffset() > 0) {
            int x = left - ARROW_W - 2;
            UiArt.arrowButton(g, x, top, ARROW_W, arrowH, true, offset > 0, overUp(left, top, mx, my));
            UiArt.arrowButton(g, x, downTop(top), ARROW_W, arrowH, false, offset < maxOffset(), overDown(left, top, mx, my));
        }
        for (int s = 0; s < Math.min(VISIBLE, count()); s++) {
            int pack = offset + s - 1, y = tabsTop(top) + s * UiArt.TAB_H;
            UiArt.tab(g, left, y, pack == selected);
            if (pack < 0) g.renderItem(new ItemStack(FurnitureWorkbench.BLOCK_ITEM.get()), left - 20, y + 5);
            else PackIcon.draw(g, pack, left - 21, y + 4, 18);
        }
    }

    void tooltip(GuiGraphics g, int left, int top, int mx, int my) {
        int t = at(left, top, mx, my);
        if (t == -2) return;
        List<Component> lines = new ArrayList<>();
        lines.add(t < 0 ? Component.translatable("mizunodeco.workbench.all") : Component.literal(ModBlocks.PACK_NAMES[t]));
        if (t >= 0 && !ModBlocks.PACK_AUTHORS[t].isEmpty())
            lines.add(Component.literal("by " + ModBlocks.PACK_AUTHORS[t]).withStyle(ChatFormatting.GRAY));
        g.renderComponentTooltip(Minecraft.getInstance().font, lines, mx, my);
    }

    /** True when an arrow took the click. */
    boolean clickArrow(int left, int top, double mx, double my) {
        if (maxOffset() == 0) return false;
        if (overUp(left, top, mx, my)) { page(-VISIBLE); return true; }
        if (overDown(left, top, mx, my)) { page(VISIBLE); return true; }
        return false;
    }

    /** Mouse wheel over the column: one tab per notch. */
    boolean scroll(int left, int top, double mx, double my, double delta) {
        if (maxOffset() == 0 || !in(mx, my, left - UiArt.TAB_OUT, top, UiArt.TAB_OUT, height)) return false;
        page(-(int) Math.signum(delta));
        return true;
    }

    private void page(int by) { offset = Math.max(0, Math.min(maxOffset(), offset + by)); }
}
