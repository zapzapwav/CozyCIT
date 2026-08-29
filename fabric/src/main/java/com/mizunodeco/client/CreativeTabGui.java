package com.mizunodeco.client;

import java.util.ArrayList;
import java.util.List;

import com.mizunodeco.MizunoDeco;
import com.mizunodeco.ModBlocks;

import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;

/**
 * Fabric port of the left-side sub-category buttons for the mod's single creative tab. Everything uses
 * public API only (Fabric remaps to intermediary at runtime, so hardcoded-name reflection / access
 * wideners would be fragile with the manual remap here). "Our tab is selected" is inferred from the
 * first visible item belonging to this mod; the GUI corner is computed from the screen size.
 */
public final class CreativeTabGui {
    // Sub-category buttons are derived from the packs actually built (ModBlocks.PACK_NAMES), so a
    // Mizuno-only build shows no sub-tabs and a full build shows one per pack. Index -1 == "All".
    private static final int[] CATS = buildCats();
    private static final String[] NAMES = buildNames();
    private static final String[] AUTHORS = buildAuthors();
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
    /** With a single pack the sub-category column adds nothing, so the tab behaves as a plain tab. */
    private static boolean subTabsDisabled() { return ModBlocks.PACK_NAMES.length <= 1; }
    // vanilla CreativeModeInventoryScreen image size (constant), used to locate the GUI corner
    private static final int IMG_W = 195, IMG_H = 136;

    public static void init() {
        ScreenEvents.AFTER_INIT.register((client, screen, w, h) -> {
            if (screen instanceof CreativeModeInventoryScreen s) {
                ScreenEvents.afterRender(screen).register((scr, g, mx, my, td) -> onRender(s, g, mx, my));
                ScreenMouseEvents.allowMouseClick(screen).register((scr, mx, my, btn) -> onClick(s, mx, my));
            }
        });
    }

    private static CreativeModeInventoryScreen.ItemPickerMenu menu(CreativeModeInventoryScreen s) {
        return (CreativeModeInventoryScreen.ItemPickerMenu) s.getMenu();
    }

    /** True when the creative menu is currently showing our tab (its items are all this mod's). */
    private static boolean isOurTab(CreativeModeInventoryScreen s) {
        try {
            var items = menu(s).items;
            if (items.isEmpty()) return false;
            ResourceLocation id = BuiltInRegistries.ITEM.getKey(items.get(0).getItem());
            return id != null && MizunoDeco.MODID.equals(id.getNamespace());
        } catch (Throwable t) { return false; }
    }

    private static ItemStack icon(int cat) {
        if (cat < 0) return new ItemStack(Items.BOOKSHELF);
        List<Block> p = ModBlocks.PACKS[cat];
        return p.isEmpty() ? new ItemStack(Items.OAK_PLANKS) : new ItemStack(p.get(0).asItem());
    }

    private static int originX(CreativeModeInventoryScreen s) { return (s.width - IMG_W) / 2 - SIZE - 4; }
    private static int originY(CreativeModeInventoryScreen s) { return (s.height - IMG_H) / 2 + 6; }

    private static void onRender(CreativeModeInventoryScreen s, GuiGraphics g, int mx, int my) {
        if (subTabsDisabled()) return;
        if (!isOurTab(s)) {
            MizunoDeco.CATEGORY = -1;   // left our tab -> keep the highlight in sync on return
            return;
        }
        int x = originX(s), y0 = originY(s);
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

    /** @return false to cancel the click (we handled it), true to let the screen process it. */
    private static boolean onClick(CreativeModeInventoryScreen s, double mx, double my) {
        if (subTabsDisabled()) return true;
        if (!isOurTab(s)) return true;
        int x = originX(s), y0 = originY(s);
        for (int i = 0; i < CATS.length; i++) {
            int y = y0 + i * (SIZE + GAP);
            if (mx >= x && mx < x + SIZE && my >= y && my < y + SIZE) {
                select(s, CATS[i]);
                return false;
            }
        }
        return true;
    }

    private static void select(CreativeModeInventoryScreen s, int cat) {
        try {
            MizunoDeco.CATEGORY = cat;
            List<ItemStack> items = new ArrayList<>();
            for (int i = 0; i < ModBlocks.PACKS.length; i++) {
                if (cat >= 0 && cat != i) continue;
                for (Block b : ModBlocks.PACKS[i]) {
                    try { items.add(new ItemStack(b)); } catch (Throwable ignored) {}
                }
            }
            var m = menu(s);
            m.items.clear();
            m.items.addAll(items);
            m.scrollTo(0.0F);
        } catch (Throwable t) { /* never crash the creative screen */ }
    }

    private CreativeTabGui() {}
}
