package com.mizunodeco.client;

import com.mizunodeco.MizunoDeco;
import com.mizunodeco.ModBlocks;
import com.mizunodeco.runtime.PackCovers;
import com.mojang.blaze3d.systems.RenderSystem;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** The picture on a pack's tab: its cover, or one of its pieces when the cover shows nothing. */
final class PackIcon {
    static void draw(GuiGraphics g, int pack, int x, int y, int size) {
        String key = MizunoDeco.CATEGORY_KEYS[pack];
        if (!PackCovers.has(key)) {
            g.renderItem(piece(pack), x + (size - 16) / 2, y + (size - 16) / 2);
            return;
        }
        RenderSystem.enableBlend();
        g.blit(ResourceLocation.fromNamespaceAndPath(MizunoDeco.MODID, PackCovers.path(key)), x, y, size, size,
                0F, 0F, PackCovers.SIZE, PackCovers.SIZE, PackCovers.SIZE, PackCovers.SIZE);
        if (!PackCovers.isShared(key)) return;
        g.pose().pushPose();
        g.pose().translate(x + size - 11, y + size - 11, 0);
        g.pose().scale(0.75F, 0.75F, 1F);
        g.renderItem(piece(pack), 0, 0);
        g.pose().popPose();
    }

    private static ItemStack piece(int pack) {
        var p = ModBlocks.PACKS[pack];
        return new ItemStack(p.isEmpty() ? Items.OAK_PLANKS : p.get(0).get().asItem());
    }

    private PackIcon() {}
}
