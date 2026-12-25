package com.mizunodeco.client;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;

import com.mizunodeco.FurnitureWorkbench;
import com.mizunodeco.MizunoDeco;
import com.mizunodeco.ModBlocks;

import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ScreenEvent;

/**
 * Draws the pack tabs ({@link SideTabs}) on the left of the creative menu while the mod's single
 * tab is selected, so items can be browsed one category at a time (MrCrayfish-style). Rendered and
 * click-handled manually; every reflective call is guarded so it can never crash the game.
 */
@EventBusSubscriber(modid = MizunoDeco.MODID, value = Dist.CLIENT)
public final class CreativeTabGui {
    /** As tall as from the top of the window to the bottom of the hotbar slots. */
    private static final SideTabs TABS = new SideTabs(129);
    /** Size of the list {@link #select} put in the menu; another size means the game refilled it. */
    private static int listed = -1;

    /** With a single pack the sub-category column adds nothing, so the tab behaves as a plain tab. */
    private static boolean subTabsDisabled() { return ModBlocks.PACK_NAMES.length <= 1; }

    private static boolean isOurTab() {
        try {
            Field f = CreativeModeInventoryScreen.class.getDeclaredField("selectedTab");
            f.setAccessible(true);
            return f.get(null) == MizunoDeco.TAB.get();
        } catch (Throwable t) { return false; }
    }

    /** Leaving or re-clicking the tab makes the game show the full list: keep the marked tab in step. */
    private static void backToAll() { MizunoDeco.CATEGORY = -1; TABS.show(-1); }

    /** Opening (or resizing) the menu refills it with the full list: go back to the pack last looked at. */
    @SubscribeEvent
    static void onInit(ScreenEvent.Init.Post e) {
        if (subTabsDisabled()) return;
        if (!(e.getScreen() instanceof CreativeModeInventoryScreen s) || !isOurTab()) return;
        if (MizunoDeco.CATEGORY != -1) select(s, MizunoDeco.CATEGORY);
        TABS.show(MizunoDeco.CATEGORY);
    }

    @SubscribeEvent
    static void onRender(ScreenEvent.Render.Post e) {
        if (subTabsDisabled()) return;
        if (!(e.getScreen() instanceof CreativeModeInventoryScreen s)) return;
        if (!isOurTab()) {
            backToAll();
            return;
        }
        // our own tab was clicked again: the game put the full list back
        if (MizunoDeco.CATEGORY != -1 && s.getMenu().items.size() != listed) backToAll();
        TABS.render(e.getGuiGraphics(), s.getGuiLeft(), s.getGuiTop(), MizunoDeco.CATEGORY, e.getMouseX(), e.getMouseY());
        TABS.tooltip(e.getGuiGraphics(), s.getGuiLeft(), s.getGuiTop(), e.getMouseX(), e.getMouseY());
    }

    @SubscribeEvent
    static void onClick(ScreenEvent.MouseButtonPressed.Pre e) {
        if (subTabsDisabled()) return;
        if (!(e.getScreen() instanceof CreativeModeInventoryScreen s) || !isOurTab()) return;
        if (TABS.clickArrow(s.getGuiLeft(), s.getGuiTop(), e.getMouseX(), e.getMouseY())) { e.setCanceled(true); return; }
        int t = TABS.at(s.getGuiLeft(), s.getGuiTop(), e.getMouseX(), e.getMouseY());
        if (t == -2) return;
        select(s, t);
        e.setCanceled(true);
    }

    @SubscribeEvent
    static void onScroll(ScreenEvent.MouseScrolled.Pre e) {
        if (subTabsDisabled()) return;
        if (!(e.getScreen() instanceof CreativeModeInventoryScreen s) || !isOurTab()) return;
        if (TABS.scroll(s.getGuiLeft(), s.getGuiTop(), e.getMouseX(), e.getMouseY(), e.getScrollDeltaY())) e.setCanceled(true);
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
