package com.mizunodeco;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderGetter;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/** Stores the table-like block a cloth cover replaced, so it can be rendered and restored. */
public class ClothCoverBlockEntity extends BlockEntity {
    private BlockState covered = Blocks.AIR.defaultBlockState();
    /** A doily lying on top of the cloth or countertop. */
    private BlockState over = Blocks.AIR.defaultBlockState();

    public ClothCoverBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.CLOTH_COVER.get(), pos, state);
    }

    public BlockState getCovered() { return covered; }

    public BlockState getOver() { return over; }

    public void setCovered(BlockState state) {
        this.covered = state;
        sync();
    }

    public void setOver(BlockState state) {
        this.over = state;
        sync();
    }

    private void sync() {
        setChanged();
        if (level != null && !level.isClientSide) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
        }
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        // level is null while chunks deserialize — fall back to the built-in registry lookup,
        // same pattern as vanilla PistonMovingBlockEntity.loadAdditional
        HolderGetter<Block> blocks = this.level != null
                ? this.level.holderLookup(Registries.BLOCK)
                : BuiltInRegistries.BLOCK.asLookup();
        covered = tag.contains("Covered")
                ? NbtUtils.readBlockState(blocks, tag.getCompound("Covered"))
                : Blocks.AIR.defaultBlockState();
        over = tag.contains("Over")
                ? NbtUtils.readBlockState(blocks, tag.getCompound("Over"))
                : Blocks.AIR.defaultBlockState();
        // the model's height depends on what was just read
        if (level != null && level.isClientSide) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 8);
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (!covered.isAir()) tag.put("Covered", NbtUtils.writeBlockState(covered));
        if (!over.isAir()) tag.put("Over", NbtUtils.writeBlockState(over));
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        saveAdditional(tag, registries);
        return tag;
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
