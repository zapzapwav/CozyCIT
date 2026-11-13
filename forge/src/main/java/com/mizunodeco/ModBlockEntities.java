package com.mizunodeco;

import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraftforge.registries.RegistryObject;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;

public final class ModBlockEntities {
    public static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES =
            DeferredRegister.create(ForgeRegistries.BLOCK_ENTITY_TYPES, MizunoDeco.MODID);

    public static final RegistryObject<BlockEntityType<FrameBlockEntity>> FRAME =
            BLOCK_ENTITIES.register("frame", () -> BlockEntityType.Builder.<FrameBlockEntity>of(
                    FrameBlockEntity::new,
                    ModBlocks.FRAMES.stream().map(b -> (Block) b.get()).toArray(Block[]::new)
            ).build(null));

    // Shelves are valid for the storage type TOO: before 1.1.0 they were plain storage blocks,
    // so worlds hold StorageBlockEntity data at those positions. Keeping them in this list lets
    // that data load instead of being discarded; ShelfBlock.migrate() then upgrades it in place.
    public static final RegistryObject<BlockEntityType<StorageBlockEntity>> STORAGE =
            BLOCK_ENTITIES.register("storage", () -> BlockEntityType.Builder.<StorageBlockEntity>of(
                    StorageBlockEntity::new,
                    java.util.stream.Stream.concat(ModBlocks.STORAGES.stream(), ModBlocks.SHELVES.stream())
                            .map(b -> (Block) b.get()).toArray(Block[]::new)
            ).build(null));

    public static final RegistryObject<BlockEntityType<ShelfBlockEntity>> SHELF =
            BLOCK_ENTITIES.register("shelf", () -> BlockEntityType.Builder.<ShelfBlockEntity>of(
                    ShelfBlockEntity::new,
                    ModBlocks.SHELVES.stream().map(b -> (Block) b.get()).toArray(Block[]::new)
            ).build(null));

    public static final RegistryObject<BlockEntityType<ClothCoverBlockEntity>> CLOTH_COVER =
            BLOCK_ENTITIES.register("cloth_cover", () -> BlockEntityType.Builder.<ClothCoverBlockEntity>of(
                    ClothCoverBlockEntity::new,
                    ModBlocks.CLOTHS.stream().map(b -> (Block) b.get()).toArray(Block[]::new)
            ).build(null));

    private ModBlockEntities() {}
}
