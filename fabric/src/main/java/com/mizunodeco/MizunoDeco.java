package com.mizunodeco;

import java.util.List;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.itemgroup.v1.FabricItemGroup;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;

public class MizunoDeco implements ModInitializer {
    public static final String MODID = "mizunodeco";

    /** Which sub-category the single creative tab currently shows (-1 = all). Set by the tab GUI. */
    public static volatile int CATEGORY = -1;
    /**
     * Pack keys in sub-category order. Reassigned from the manifest's pack list by
     * ModBlocks.initRuntime (onInitialize, before any GUI code runs) so it always matches
     * ModBlocks.PACKS / PACK_NAMES index-for-index instead of assuming all five packs exist.
     */
    public static String[] CATEGORY_KEYS = {"mizuno"};

    /** The single merged creative tab. The left sub-category buttons (CreativeTabGui) filter it. */
    public static CreativeModeTab MAIN_TAB;

    @Override
    public void onInitialize() {
        // Runtime CIT converter: scans <gamedir>/resourcepacks for the player's installed Mizuno
        // pack, converts models/textures in memory and calls ModBlocks.initRuntime. When no pack
        // is installed it logs a warning and registers nothing (the tab guards empty lists).
        // Must run BEFORE ModBlockEntities.init(), which reads ModBlocks.FRAMES/STORAGES.
        com.mizunodeco.runtime.CitFurniture.bootstrap(
                net.fabricmc.loader.api.FabricLoader.getInstance().getGameDir());
        FurnitureWorkbench.init();
        CraftFurniturePayload.register();
        ModEntities.init();
        ModBlockEntities.init();

        MAIN_TAB = FabricItemGroup.builder()
                .title(Component.translatable("itemGroup." + MODID))
                .icon(() -> {
                    List<Block> p0 = ModBlocks.PACKS[0];
                    return new ItemStack(p0.isEmpty() ? Items.OAK_PLANKS : p0.get(0).asItem());
                })
                .displayItems((params, output) -> {
                    // The tab always holds ALL items; the left sub-category buttons filter the
                    // creative menu's slot list directly (see CreativeTabGui). Guard each item.
                    output.accept(FurnitureWorkbench.BLOCK_ITEM.get());
                    output.accept(FurnitureWorkbench.PARTS.get());
                    for (List<Block> pk : ModBlocks.PACKS) {
                        for (Block b : pk) {
                            try { output.accept(b); } catch (Throwable ignored) {}
                        }
                    }
                    for (var it : ModBlocks.EXTRA_ITEMS) {
                        try { output.accept(it); } catch (Throwable ignored) {}
                    }
                })
                .build();
        Registry.register(BuiltInRegistries.CREATIVE_MODE_TAB,
                ResourceLocation.fromNamespaceAndPath(MODID, "main"), MAIN_TAB);
    }
}
