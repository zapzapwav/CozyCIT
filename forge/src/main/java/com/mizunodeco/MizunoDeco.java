package com.mizunodeco;

import com.mizunodeco.runtime.CitFurniture;
import com.mizunodeco.runtime.GeneratedPack;

import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.packs.PackType;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.fml.loading.FMLPaths;
import net.minecraftforge.event.AddPackFindersEvent;
import net.minecraftforge.registries.RegistryObject;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;

@Mod(MizunoDeco.MODID)
public class MizunoDeco {
    public static final String MODID = "mizunodeco";

    /** Which sub-category the single creative tab currently shows (-1 = all). Set by the tab GUI. */
    public static volatile int CATEGORY = -1;
    /**
     * Pack keys in sub-category order. Reassigned from the manifest's pack list by
     * ModBlocks.initRuntime (mod construction, before any GUI code runs) so it always matches
     * ModBlocks.PACKS / PACK_NAMES index-for-index instead of assuming all five packs exist.
     */
    public static String[] CATEGORY_KEYS = {"mizuno"};

    public static final DeferredRegister<CreativeModeTab> TABS =
            DeferredRegister.create(Registries.CREATIVE_MODE_TAB, MODID);

    public static final RegistryObject<CreativeModeTab> TAB =
            TABS.register("main", () -> CreativeModeTab.builder()
                    .title(Component.translatable("itemGroup." + MODID))
                    .icon(() -> {
                        var p0 = ModBlocks.PACKS[0];
                        return new ItemStack(p0.isEmpty() ? Items.OAK_PLANKS : p0.get(0).get().asItem());
                    })
                    .displayItems((params, output) -> {
                        // The tab always holds ALL items; the left sub-category buttons filter the
                        // creative menu's slot list directly (see CreativeTabGui). Guard each item so
                        // one bad block can never truncate the rest of the tab.
                        output.accept(FurnitureWorkbench.BLOCK_ITEM.get());
                        output.accept(FurnitureWorkbench.PARTS.get());
                        for (int i = 0; i < ModBlocks.PACKS.length; i++) {
                            for (var b : ModBlocks.PACKS[i]) {
                                try { output.accept(b.get()); } catch (Throwable ignored) {}
                            }
                        }
                        for (var it : ModBlocks.EXTRA_ITEMS) {
                            try { output.accept(it.get()); } catch (Throwable ignored) {}
                        }
                    })
                    .build());

    public MizunoDeco() {
        // 1.20.1 hands the mod bus out through the loading context instead of the constructor
        IEventBus modBus = FMLJavaModLoadingContext.get().getModEventBus();

        // Runtime converter: reads the CIT packs the player installed themselves, converts their
        // models/textures in memory and registers the blocks (CitFurniture.bootstrap calls
        // ModBlocks.initRuntime — nothing from any pack ships in this jar).
        CitFurniture.bootstrap(FMLPaths.GAMEDIR.get());

        FurnitureWorkbench.init();
        FurnitureWorkbench.MENUS.register(modBus);
        CraftFurniturePayload.register();
        ModBlocks.BLOCKS.register(modBus);
        ModBlocks.ITEMS.register(modBus);
        ModEntities.ENTITIES.register(modBus);
        ModBlockEntities.BLOCK_ENTITIES.register(modBus);
        TABS.register(modBus);

        modBus.addListener(this::addPacks);
    }

    /** Serves the blockstates/models/textures we derived from the player's pack. */
    private void addPacks(AddPackFindersEvent event) {
        if (event.getPackType() != PackType.CLIENT_RESOURCES) return;
        if (CitFurniture.generatedFiles().isEmpty()) return;
        event.addRepositorySource(consumer ->
                consumer.accept(GeneratedPack.asPack(CitFurniture.generatedFiles())));
    }
}
