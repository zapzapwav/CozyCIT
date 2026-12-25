package com.mizunodeco.client;

import java.util.ArrayList;
import java.util.List;

import com.mizunodeco.FurnitureWorkbench;
import com.mizunodeco.MizunoDeco;
import com.mizunodeco.ModBlocks;
import com.mizunodeco.mixin.client.CreativeScreenAccessor;

import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.world.item.ItemStack;

/**
 * Draws the pack tabs ({@link SideTabs}) on the left of the creative menu while the mod's single
 * tab is selected, so items can be browsed one category at a time (MrCrayfish-style). The GUI corner
 * is computed from the screen size.
 */
public final class CreativeTabGui {
    /** As tall as from the top of the window to the bottom of the hotbar slots. */
    private static final SideTabs TABS = new SideTabs(129);
    /** Size of the list {@link #select} put in the menu; another size means the game refilled it. */
    private static int listed = -1;
    // vanilla CreativeModeInventoryScreen image size (constant), used to locate the GUI corner
    private static final int IMG_W = 195, IMG_H = 136;

    /** With a single pack the sub-category column adds nothing, so the tab behaves as a plain tab. */
    private static boolean subTabsDisabled() { return ModBlocks.PACK_NAMES.length <= 1; }

    private static boolean isOurTab() { return CreativeScreenAccessor.mizunodeco$selectedTab() == MizunoDeco.MAIN_TAB; }
    private static int left(CreativeModeInventoryScreen s) { return (s.width - IMG_W) / 2; }
    private static int top(CreativeModeInventoryScreen s) { return (s.height - IMG_H) / 2; }

    public static void init() {
        ScreenEvents.AFTER_INIT.register((client, screen, w, h) -> {
            if (subTabsDisabled() || !(screen instanceof CreativeModeInventoryScreen s)) return;
            onInit(s);
            ScreenEvents.afterRender(screen).register((scr, g, mx, my, td) -> onRender(s, g, mx, my));
            ScreenMouseEvents.allowMouseClick(screen).register((scr, mx, my, btn) -> onClick(s, mx, my));
            ScreenMouseEvents.allowMouseScroll(screen).register((scr, mx, my, dx, dy) ->
                    !isOurTab() || !TABS.scroll(left(s), top(s), mx, my, dy));
        });
    }

    /** Leaving or re-clicking the tab makes the game show the full list: keep the marked tab in step. */
    private static void backToAll() { MizunoDeco.CATEGORY = -1; TABS.show(-1); }

    /** Opening (or resizing) the menu refills it with the full list: go back to the pack last looked at. */
    private static void onInit(CreativeModeInventoryScreen s) {
        if (!isOurTab()) return;
        if (MizunoDeco.CATEGORY != -1) select(s, MizunoDeco.CATEGORY);
        TABS.show(MizunoDeco.CATEGORY);
    }

    private static void onRender(CreativeModeInventoryScreen s, GuiGraphics g, int mx, int my) {
        if (!isOurTab()) {
            backToAll();
            return;
        }
        // our own tab was clicked again: the game put the full list back
        if (MizunoDeco.CATEGORY != -1 && s.getMenu().items.size() != listed) backToAll();
        TABS.render(g, left(s), top(s), MizunoDeco.CATEGORY, mx, my);
        TABS.tooltip(g, left(s), top(s), mx, my);
    }

    /** @return false to cancel the click (we handled it), true to let the screen process it. */
    private static boolean onClick(CreativeModeInventoryScreen s, double mx, double my) {
        if (!isOurTab()) return true;
        if (TABS.clickArrow(left(s), top(s), mx, my)) return false;
        int t = TABS.at(left(s), top(s), mx, my);
        if (t == -2) return true;
        select(s, t);
        return false;
    }

    /**
     * Repopulate the creative menu's visible slot list with just the chosen category, then reset the
     * scroll. This is the mechanism MrCrayfish's mod uses: the tab itself always holds every item, and
     * the filtering happens here by rewriting {@code ItemPickerMenu.items} directly (public field).
     */
    private static void select(CreativeModeInventoryScreen s, int cat) {
        try {
            MizunoDeco.CATEGORY = cat;
            List<ItemStack> items = new ArrayList<>();
            if (cat < 0) {
                items.add(new ItemStack(FurnitureWorkbench.BLOCK_ITEM.get()));
                items.add(new ItemStack(FurnitureWorkbench.PARTS.get()));
            }
            for (var e : FurnitureWorkbench.entries()) if (cat < 0 || cat == e.pack()) items.add(new ItemStack(e.item()));
            CreativeModeInventoryScreen.ItemPickerMenu menu =
                    (CreativeModeInventoryScreen.ItemPickerMenu) s.getMenu();
            menu.items.clear();
            menu.items.addAll(items);
            listed = items.size();
            menu.scrollTo(0.0F);
        } catch (Throwable t) { /* never crash the creative screen */ }
    }

    private CreativeTabGui() {}
}
