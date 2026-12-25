package com.mizunodeco.client;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import com.mizunodeco.CraftFurniturePayload;
import com.mizunodeco.FurnitureWorkbench;
import com.mizunodeco.FurnitureWorkbenchMenu;
import com.mizunodeco.ModBlocks;

import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

/** Pick a piece (pack tabs, search, scrolling grid) on the left, make it on the right. */
public class FurnitureWorkbenchScreen extends AbstractContainerScreen<FurnitureWorkbenchMenu> {
    private static final int COLS = 9, ROWS = 6, CELL = 18;
    private static final int GRID_X = 7, GRID_Y = 17, BAR_X = 172, BAR_W = 14, THUMB = 15;
    private static final int SIDE_X = 190, SIDE_W = 79, PREVIEW_H = 56;
    private static final int PARTS_Y = 139, BATCH = 8;
    /** The lower button ends level with the hotbar slots. */
    private static final int BUTTON_H = 20, BATCH_Y = 215 - BUTTON_H, MAKE_Y = BATCH_Y - BUTTON_H - 3;
    private static final int INK = UiArt.TEXT, INK_SOFT = 0x707070, RED = 0xA03030;

    /** A piece with the text the search looks through: shown name, id and pack name. */
    private record Piece(ItemStack stack, int pack, String text) {}

    // remembered while the game runs, so reopening the workbench continues where you were
    private static int tab = -1, row = 0;
    private static String query = "";
    private static ItemStack chosen = ItemStack.EMPTY;
    private static int chosenPack = 0;

    private final List<Piece> all = new ArrayList<>();
    private List<Piece> shown = List.of();
    private EditBox search;
    private Button make, makeMany;
    private static final SideTabs TABS = new SideTabs(GRID_Y + ROWS * CELL);
    private boolean dragging;

    public FurnitureWorkbenchScreen(FurnitureWorkbenchMenu menu, Inventory inv, Component title) {
        super(menu, inv, title);
        imageWidth = 276;
        imageHeight = 222;
        for (FurnitureWorkbench.Entry e : FurnitureWorkbench.entries()) {
            ItemStack s = new ItemStack(e.item());
            all.add(new Piece(s, e.pack(), (s.getHoverName().getString() + " " + BuiltInRegistries.ITEM.getKey(e.item()).getPath()
                    + " " + ModBlocks.PACK_NAMES[e.pack()]).toLowerCase(Locale.ROOT)));
        }
        if (tab >= ModBlocks.PACK_NAMES.length) tab = -1;
    }

    @Override
    protected void init() {
        super.init();
        search = new EditBox(font, leftPos + SIDE_X - 47, topPos + 3, SIDE_W + 47, 12, Component.translatable("mizunodeco.workbench.search"));
        search.setMaxLength(50);
        search.setHint(Component.translatable("mizunodeco.workbench.search").withStyle(ChatFormatting.GRAY));
        search.setValue(query);
        search.setResponder(q -> { query = q; row = 0; filter(); });
        addRenderableWidget(search);
        make = addRenderableWidget(Button.builder(Component.translatable("mizunodeco.workbench.make"), b -> make(1))
                .bounds(leftPos + SIDE_X, topPos + MAKE_Y, SIDE_W, BUTTON_H).build());
        makeMany = addRenderableWidget(Button.builder(Component.translatable("mizunodeco.workbench.make_many", BATCH), b -> make(BATCH))
                .bounds(leftPos + SIDE_X, topPos + BATCH_Y, SIDE_W, BUTTON_H).build());
        TABS.show(tab);
        filter();
    }

    private void filter() {
        String[] words = query.toLowerCase(Locale.ROOT).trim().split("\\s+");
        List<Piece> out = new ArrayList<>();
        next:
        for (Piece p : all) {
            if (tab >= 0 && p.pack != tab) continue;
            for (String w : words) if (!p.text.contains(w)) continue next;
            out.add(p);
        }
        shown = out;
        row = Math.max(0, Math.min(row, maxRow()));
    }

    private int maxRow() { return Math.max(0, (shown.size() + COLS - 1) / COLS - ROWS); }
    private boolean creative() { return minecraft.player.getAbilities().instabuild; }
    private int parts() { return FurnitureWorkbench.countParts(minecraft.player.getInventory()); }
    private boolean canMake() { return !chosen.isEmpty() && (creative() || parts() >= FurnitureWorkbench.COST); }

    // ---------------------------------------------------------------- drawing

    private boolean over(int x, int y, int w, int h, double mx, double my) {
        return mx >= leftPos + x && mx < leftPos + x + w && my >= topPos + y && my < topPos + y + h;
    }

    /** Index into {@link #shown} of the grid cell under the mouse, or -1. */
    private int pieceAt(double mx, double my) {
        if (!over(GRID_X, GRID_Y, COLS * CELL, ROWS * CELL, mx, my)) return -1;
        int i = (row + (int) (my - topPos - GRID_Y) / CELL) * COLS + (int) (mx - leftPos - GRID_X) / CELL;
        return i < shown.size() ? i : -1;
    }

    @Override
    protected void renderBg(GuiGraphics g, float partial, int mx, int my) {
        int x = leftPos, y = topPos;
        UiArt.chestWindow(g, x, y, imageWidth);
        TABS.render(g, x, y, tab, mx, my);
        int hover = pieceAt(mx, my);
        for (int c = 0; c < COLS * ROWS; c++) {
            int cx = x + GRID_X + c % COLS * CELL, cy = y + GRID_Y + c / COLS * CELL, i = row * COLS + c;
            if (i >= shown.size()) break;
            ItemStack s = shown.get(i).stack;
            if (!chosen.isEmpty() && s.is(chosen.getItem())) UiArt.chosen(g, cx, cy);
            g.renderItem(s, cx + 1, cy + 1);
            if (i == hover) renderSlotHighlight(g, cx + 1, cy + 1, 0);
        }
        UiArt.groove(g, x + BAR_X, y + GRID_Y, ROWS * CELL);
        int ty = y + GRID_Y + 1 + (maxRow() == 0 ? 0 : (ROWS * CELL - 2 - THUMB) * row / maxRow());
        UiArt.scroller(g, x + BAR_X + 1, ty, maxRow() > 0);
        side(g);
    }

    private void side(GuiGraphics g) {
        int x = leftPos + SIDE_X, y = topPos;
        UiArt.well(g, x, y + GRID_Y, SIDE_W, PREVIEW_H);
        int ly = y + GRID_Y + PREVIEW_H + 4;
        if (chosen.isEmpty()) {
            for (FormattedCharSequence l : font.split(Component.translatable("mizunodeco.workbench.pick"), SIDE_W)) {
                g.drawString(font, l, x, ly, INK_SOFT, false);
                ly += 10;
            }
        } else {
            g.pose().pushPose();
            g.pose().translate(x + SIDE_W / 2f - 24, y + GRID_Y + 4, 0);
            g.pose().scale(3, 3, 1);
            g.renderItem(chosen, 0, 0);
            g.pose().popPose();
            List<FormattedCharSequence> lines = font.split(chosen.getHoverName(), SIDE_W);
            for (int i = 0; i < Math.min(3, lines.size()); i++, ly += 10) g.drawString(font, lines.get(i), x, ly, INK, false);
            fitted(g, Component.literal(ModBlocks.PACK_NAMES[chosenPack]), x, ly + 1, SIDE_W, INK_SOFT);
        }
        // what a piece costs
        g.drawString(font, Component.translatable("mizunodeco.workbench.needs"), x, y + 128, INK, false);
        ItemStack parts = new ItemStack(FurnitureWorkbench.PARTS.get());
        UiArt.slot(g, x, y + PARTS_Y);
        g.renderItem(parts, x + 1, y + PARTS_Y + 1);
        boolean enough = creative() || parts() >= FurnitureWorkbench.COST;
        fitted(g, parts.getHoverName(), x + CELL + 3, y + PARTS_Y + 1, SIDE_W - CELL - 3, INK);
        fitted(g, creative() ? Component.translatable("mizunodeco.workbench.free")
                : Component.translatable("mizunodeco.workbench.cost", FurnitureWorkbench.COST, parts()),
                x + CELL + 3, y + PARTS_Y + 10, SIDE_W - CELL - 3, enough ? INK_SOFT : RED);
    }

    /** One line of text, shrunk when it is wider than the space rather than cut. */
    private void fitted(GuiGraphics g, Component text, int x, int y, int w, int color) {
        float k = Math.min(1F, w / (float) font.width(text));
        g.pose().pushPose();
        g.pose().translate(x, y + (1 - k) * 4, 0);
        g.pose().scale(k, k, 1);
        g.drawString(font, text, 0, 0, color, false);
        g.pose().popPose();
    }

    @Override
    protected void renderLabels(GuiGraphics g, int mx, int my) {
        g.drawString(font, title, 8, 5, INK, false);
        g.drawString(font, playerInventoryTitle, 8, 128, INK, false);
        if (shown.isEmpty()) {
            Component msg = Component.translatable(all.isEmpty() ? "mizunodeco.workbench.no_packs" : "mizunodeco.workbench.nothing");
            List<FormattedCharSequence> lines = font.split(msg, COLS * CELL - 16);
            int y = GRID_Y + (ROWS * CELL - lines.size() * 11) / 2;
            for (FormattedCharSequence l : lines) {
                int tw = font.width(l), tx = GRID_X + (COLS * CELL - tw) / 2;
                g.fill(tx - 4, y - 2, tx + tw + 4, y + 9, 0xC0101010);
                g.drawString(font, l, tx, y, 0xFFFFFF, false);
                y += 11;
            }
        }
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float partial) {
        make.active = makeMany.active = canMake();
        super.render(g, mx, my, partial);
        renderTooltip(g, mx, my);
        TABS.tooltip(g, leftPos, topPos, mx, my);
        int i = pieceAt(mx, my);
        if (i >= 0) g.renderComponentTooltip(font, List.of(shown.get(i).stack.getHoverName(),
                Component.literal(ModBlocks.PACK_NAMES[shown.get(i).pack]).withStyle(ChatFormatting.GRAY)), mx, my);
        else if (over(SIDE_X, PARTS_Y, SIDE_W, CELL, mx, my)) g.renderComponentTooltip(font, List.of(
                new ItemStack(FurnitureWorkbench.PARTS.get()).getHoverName(),
                Component.translatable("mizunodeco.workbench.parts_recipe").withStyle(ChatFormatting.GRAY)), mx, my);
    }

    // ---------------------------------------------------------------- input

    private void click() { minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F)); }

    private void make(int n) {
        ClientPlayNetworking.send(new CraftFurniturePayload(BuiltInRegistries.ITEM.getKey(chosen.getItem()), n));
    }

    private void scrollTo(double my) {
        double at = (my - topPos - GRID_Y - 1 - THUMB / 2.0) / (ROWS * CELL - 2 - THUMB);
        row = (int) Math.round(Math.max(0, Math.min(1, at)) * maxRow());
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (!search.isMouseOver(mx, my)) search.setFocused(false);
        if (button == 1 && search.isMouseOver(mx, my)) { search.setValue(""); return true; }
        if (button == 0) {
            if (TABS.clickArrow(leftPos, topPos, mx, my)) { click(); return true; }
            int t = TABS.at(leftPos, topPos, mx, my), i = pieceAt(mx, my);
            if (t != -2) { tab = t; row = 0; filter(); click(); return true; }
            if (i >= 0) { chosen = shown.get(i).stack; chosenPack = shown.get(i).pack; click(); return true; }
            if (over(BAR_X, GRID_Y, BAR_W, ROWS * CELL, mx, my)) { dragging = true; scrollTo(my); return true; }
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (dragging) { scrollTo(my); return true; }
        return super.mouseDragged(mx, my, button, dx, dy);
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        dragging = false;
        return super.mouseReleased(mx, my, button);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double sx, double sy) {
        if (TABS.scroll(leftPos, topPos, mx, my, sy)) return true;
        if (!over(GRID_X, GRID_Y, BAR_X + BAR_W - GRID_X, ROWS * CELL, mx, my)) return super.mouseScrolled(mx, my, sx, sy);
        row = Math.max(0, Math.min(maxRow(), row - (int) Math.signum(sy)));
        return true;
    }

    /** While the search box has the keyboard, letters such as E must not close the screen. */
    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (search.isFocused() && key != org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE) {
            search.keyPressed(key, scan, mods);
            return true;
        }
        return super.keyPressed(key, scan, mods);
    }
}
