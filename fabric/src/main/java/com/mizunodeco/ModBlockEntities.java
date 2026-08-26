package com.mizunodeco;

import java.util.function.Supplier;

import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;

public final class ModBlockEntities {
    public static BlockEntityType<FrameBlockEntity> FRAME_TYPE;
    /** Supplier so the shared logic classes can call {@code ModBlockEntities.FRAME.get()} on both loaders. */
    public static final Supplier<BlockEntityType<FrameBlockEntity>> FRAME = () -> FRAME_TYPE;

    public static BlockEntityType<StorageBlockEntity> STORAGE_TYPE;
    public static final Supplier<BlockEntityType<StorageBlockEntity>> STORAGE = () -> STORAGE_TYPE;

    public static BlockEntityType<ClothCoverBlockEntity> CLOTH_COVER_TYPE;
    public static final Supplier<BlockEntityType<ClothCoverBlockEntity>> CLOTH_COVER = () -> CLOTH_COVER_TYPE;

    public static BlockEntityType<ShelfBlockEntity> SHELF_TYPE;
    public static final Supplier<BlockEntityType<ShelfBlockEntity>> SHELF = () -> SHELF_TYPE;

    public static void init() {
        FRAME_TYPE = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE,
                ResourceLocation.fromNamespaceAndPath(MizunoDeco.MODID, "frame"),
                BlockEntityType.Builder.<FrameBlockEntity>of(
                        FrameBlockEntity::new, ModBlocks.FRAMES.toArray(new Block[0])).build(null));
        // Shelves are valid for the storage type TOO: before 1.1.0 they were plain storage
        // blocks, so worlds hold StorageBlockEntity data at those positions. Keeping them in
        // this list lets that data load; ShelfBlock.migrate() then upgrades it in place.
        Block[] storageBlocks = java.util.stream.Stream
                .concat(ModBlocks.STORAGES.stream(), ModBlocks.SHELVES.stream())
                .toArray(Block[]::new);
        STORAGE_TYPE = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE,
                ResourceLocation.fromNamespaceAndPath(MizunoDeco.MODID, "storage"),
                BlockEntityType.Builder.<StorageBlockEntity>of(
                        StorageBlockEntity::new, storageBlocks).build(null));
        CLOTH_COVER_TYPE = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE,
                ResourceLocation.fromNamespaceAndPath(MizunoDeco.MODID, "cloth_cover"),
                BlockEntityType.Builder.<ClothCoverBlockEntity>of(
                        ClothCoverBlockEntity::new, ModBlocks.CLOTHS.toArray(new Block[0])).build(null));
        SHELF_TYPE = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE,
                ResourceLocation.fromNamespaceAndPath(MizunoDeco.MODID, "shelf"),
                BlockEntityType.Builder.<ShelfBlockEntity>of(
                        ShelfBlockEntity::new, ModBlocks.SHELVES.toArray(new Block[0])).build(null));
    }

    private ModBlockEntities() {}
}
