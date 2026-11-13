package com.mizunodeco.client;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;

import com.mizunodeco.MizunoDeco;
import com.mizunodeco.ModBlocks;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.client.event.ScreenEvent;

/**
 * Draws a column of sub-category buttons on the left of the creative menu while the mod's single
 * tab is selected, so items can be browsed one category at a time (MrCrayfish-style). Rendered and
 * click-handled manually; every reflective call is guarded so it can never crash the game.
 */
@Mod.EventBusSubscriber(modid = MizunoDeco.MODID, value = Dist.CLIENT)
public final class CreativeTabGui {
    // Sub-category buttons are derived from the packs actually built (ModBlocks.PACK_NAMES), so a
    // Mizuno-only build shows no sub-tabs and a full build shows one per pack. Index -1 == "All".
    private static final int[] CATS = buildCats();
    private static final String[] NAMES = buildNames();
    private static final int SIZE = 22, GAP = 2;

    private static int[] buildCats() {
        int n = ModBlocks.PACK_NAMES.length;
        int[] a = new int[n + 1];
        a[0] = -1;
        for (int i = 0; i < n; i++) a[i + 1] = i;
        return a;
    }
    private static String[] buildNames() {
        int n = ModBlocks.PACK_NAMES.length;
        String[] a = new String[n + 1];
        a[0] = "All";
        for (int i = 0; i < n; i++) a[i + 1] = ModBlocks.PACK_NAMES[i];
        return a;
    }
    /** Author credit per button ("" = no second tooltip line). Index-aligned with NAMES. */
    private static String[] buildAuthors() {
        int n = ModBlocks.PACK_AUTHORS.length;
        String[] a = new String[n + 1];
        a[0] = "";
        for (int i = 0; i < n; i++) a[i + 1] = ModBlocks.PACK_AUTHORS[i];
        return a;
    }
    private static final String[] AUTHORS = buildAuthors();
    /** With a single pack the sub-category column adds nothing, so the tab behaves as a plain tab. */
    private static boolean subTabsDisabled() { return ModBlocks.PACK_NAMES.length <= 1; }

    private static boolean isOurTab() {
        try {
            Field f = CreativeModeInventoryScreen.class.getDeclaredField("selectedTab");
            f.setAccessible(true);
            return f.get(null) == MizunoDeco.TAB.get();
        } catch (Throwable t) { return false; }
    }

    private static ItemStack icon(int cat) {
        if (cat < 0) return new ItemStack(Items.BOOKSHELF);
        var p = ModBlocks.PACKS[cat];
        return p.isEmpty() ? new ItemStack(Items.OAK_PLANKS) : new ItemStack(p.get(0).get().asItem());
    }

    private static int originX(CreativeModeInventoryScreen s) { return s.getGuiLeft() - SIZE - 4; }
    private static int originY(CreativeModeInventoryScreen s) { return s.getGuiTop() + 6; }

    @SubscribeEvent
    static void onRender(ScreenEvent.Render.Post e) {
        if (subTabsDisabled()) return;
        if (!(e.getScreen() instanceof CreativeModeInventoryScreen s)) return;
        if (!isOurTab()) {
            // left our tab: the game repopulates the menu with the full list, so drop back to "All"
            // to keep the highlighted button in sync with what is actually shown next time we return.
            MizunoDeco.CATEGORY = -1;
            return;
        }
        GuiGraphics g = e.getGuiGraphics();
        int x = originX(s), y0 = originY(s);
        int mx = e.getMouseX(), my = e.getMouseY();
        int hover = -1;
        for (int i = 0; i < CATS.length; i++) {
            int y = y0 + i * (SIZE + GAP);
            boolean on = MizunoDeco.CATEGORY == CATS[i];
            boolean h = mx >= x && mx < x + SIZE && my >= y && my < y + SIZE;
            if (h) hover = i;
            g.fill(x, y, x + SIZE, y + SIZE, 0xFF000000);
            g.fill(x + 1, y + 1, x + SIZE - 1, y + SIZE - 1, (on || h) ? 0xFFFFFFFF : 0xFF8B8B8B);
            g.fill(x + 2, y + 2, x + SIZE - 2, y + SIZE - 2, on ? 0xFFC6C6C6 : 0xFF373737);
            g.renderItem(icon(CATS[i]), x + 3, y + 3);
        }
        if (hover >= 0) {
            if (AUTHORS[hover].isEmpty()) {
                g.renderTooltip(Minecraft.getInstance().font, Component.literal(NAMES[hover]), mx, my);
            } else {
                g.renderComponentTooltip(Minecraft.getInstance().font, java.util.List.of(
                        Component.literal(NAMES[hover]),
                        Component.literal("by " + AUTHORS[hover])
                                .withStyle(net.minecraft.ChatFormatting.GRAY)), mx, my);
            }
        }
    }

    @SubscribeEvent
    static void onClick(ScreenEvent.MouseButtonPressed.Pre e) {
        if (subTabsDisabled()) return;
        if (!(e.getScreen() instanceof CreativeModeInventoryScreen s) || !isOurTab()) return;
        double mx = e.getMouseX(), my = e.getMouseY();
        int x = originX(s), y0 = originY(s);
        for (int i = 0; i < CATS.length; i++) {
            int y = y0 + i * (SIZE + GAP);
            if (mx >= x && mx < x + SIZE && my >= y && my < y + SIZE) {
                select(s, CATS[i]);
                e.setCanceled(true);
                return;
            }
        }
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
            for (int i = 0; i < ModBlocks.PACKS.length; i++) {
                if (cat >= 0 && cat != i) continue;
                for (var b : ModBlocks.PACKS[i]) {
                    try { items.add(new ItemStack(b.get())); } catch (Throwable ignored) {}
                }
            }
            CreativeModeInventoryScreen.ItemPickerMenu menu =
                    (CreativeModeInventoryScreen.ItemPickerMenu) s.getMenu();
            menu.items.clear();
            menu.items.addAll(items);
            menu.scrollTo(0.0F);
        } catch (Throwable t) { /* never crash the creative screen */ }
    }

    private CreativeTabGui() {}
}
