package com.mizunodeco;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderGetter;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * A {@link StorageBlockEntity} (27-slot inventory) that additionally remembers up to eight guest
 * block states displayed in the shelf's compartments (see {@link ShelfBlock}). Guests are pure
 * decoration: rendered by ShelfRenderer, no block entity or ticking of their own.
 */
public class ShelfBlockEntity extends StorageBlockEntity {
    public static final int MAX_SLOTS = 8;

    private final BlockState[] guests = new BlockState[MAX_SLOTS];

    public ShelfBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.SHELF.get(), pos, state);
        java.util.Arrays.fill(guests, Blocks.AIR.defaultBlockState());
    }

    public BlockState getGuest(int slot) {
        return slot >= 0 && slot < MAX_SLOTS ? guests[slot] : Blocks.AIR.defaultBlockState();
    }

    public void setGuest(int slot, BlockState state) {
        if (slot < 0 || slot >= MAX_SLOTS) return;
        guests[slot] = state;
        setChanged();
        if (level != null && !level.isClientSide) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
        }
    }

    public boolean hasAnyGuest() {
        for (BlockState g : guests) if (!g.isAir()) return true;
        return false;
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        // level is null while chunks deserialize — same fallback as ClothCoverBlockEntity
        HolderGetter<Block> blocks = this.level != null
                ? this.level.holderLookup(Registries.BLOCK)
                : BuiltInRegistries.BLOCK.asLookup();
        for (int i = 0; i < MAX_SLOTS; i++) {
            guests[i] = tag.contains("Guest" + i)
                    ? NbtUtils.readBlockState(blocks, tag.getCompound("Guest" + i))
                    : Blocks.AIR.defaultBlockState();
        }
    }

    @Override
    public void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        for (int i = 0; i < MAX_SLOTS; i++) {
            if (!guests[i].isAir()) tag.put("Guest" + i, NbtUtils.writeBlockState(guests[i]));
        }
    }

    @Override
    public CompoundTag getUpdateTag() {
        // sync ONLY the guests to clients — the 27-slot inventory stays server-side like any chest
        CompoundTag tag = new CompoundTag();
        for (int i = 0; i < MAX_SLOTS; i++) {
            if (!guests[i].isAir()) tag.put("Guest" + i, NbtUtils.writeBlockState(guests[i]));
        }
        return tag;
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    /**
     * Guests can sit in the upper tier and half a block outside the cell, so the renderer needs a
     * bigger box than the block. 1.20.1 hangs this on the block entity (Forge's IForgeBlockEntity);
     * 1.21 moved it onto the renderer.
     */
    @Override
    public net.minecraft.world.phys.AABB getRenderBoundingBox() {
        BlockPos p = getBlockPos();
        return new net.minecraft.world.phys.AABB(
                p.getX() - 1, p.getY(), p.getZ() - 1, p.getX() + 2, p.getY() + 3, p.getZ() + 2);
    }
}
