package com.mizunodeco;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/** Stores the item displayed by a decorative item frame. */
public class FrameBlockEntity extends BlockEntity {
    private ItemStack item = ItemStack.EMPTY;
    private int rotation = 0;

    public FrameBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.FRAME.get(), pos, state);
    }

    public ItemStack getItem() { return item; }
    public int getRotation() { return rotation; }

    public void setItem(ItemStack stack) { this.item = stack; changed(); }
    public void setRotation(int r) { this.rotation = r & 7; changed(); }

    private void changed() {
        setChanged();
        if (level != null && !level.isClientSide) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
        }
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        item = tag.contains("Item") ? ItemStack.of(tag.getCompound("Item")) : ItemStack.EMPTY;
        rotation = tag.getInt("Rot");
    }

    @Override
    public void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        if (!item.isEmpty()) tag.put("Item", item.save(new CompoundTag()));
        tag.putInt("Rot", rotation);
    }

    @Override
    public CompoundTag getUpdateTag() {
        CompoundTag tag = new CompoundTag();
        saveAdditional(tag);
        return tag;
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
