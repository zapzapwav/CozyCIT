package com.mizunodeco;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/** 27-slot storage backing a drawer / cabinet / shelf / storage-painting. Uses the vanilla 3-row
 *  chest menu so no custom screen is needed. */
public class StorageBlockEntity extends RandomizableContainerBlockEntity {
    private NonNullList<ItemStack> items = NonNullList.withSize(27, ItemStack.EMPTY);

    public StorageBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.STORAGE.get(), pos, state);
    }

    /** For subclasses with their own block entity type (shelves). */
    protected StorageBlockEntity(net.minecraft.world.level.block.entity.BlockEntityType<?> type,
                                 BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    @Override public int getContainerSize() { return 27; }
    @Override protected NonNullList<ItemStack> getItems() { return items; }
    @Override protected void setItems(NonNullList<ItemStack> list) { this.items = list; }
    @Override protected Component getDefaultName() { return Component.translatable("container.chest"); }
    @Override protected AbstractContainerMenu createMenu(int id, Inventory inv) { return ChestMenu.threeRows(id, inv, this); }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        saveToppings(tag);
        if (!this.trySaveLootTable(tag)) ContainerHelper.saveAllItems(tag, this.items, registries);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        loadToppings(tag);
        this.items = NonNullList.withSize(this.getContainerSize(), ItemStack.EMPTY);
        if (!this.tryLoadLootTable(tag)) ContainerHelper.loadAllItems(tag, this.items, registries);
    }

    // ---- doily and countertop lying on it (ToppingItem) ---------------------------------------

    private static final BlockState NOTHING = net.minecraft.world.level.block.Blocks.AIR.defaultBlockState();
    /** Bottom first; at most a countertop with a doily on it. */
    private BlockState topping = NOTHING, over = NOTHING;

    public BlockState getTopping() { return topping; }

    public BlockState getOver() { return over; }

    boolean canTakeTopping(BlockState t) {
        return topping.isAir() || over.isAir() && ((ToppingBlock) topping.getBlock()).isCounter()
                && !((ToppingBlock) t.getBlock()).isCounter();
    }

    void addTopping(BlockState t) {
        if (topping.isAir()) topping = t;
        else over = t.setValue(ToppingBlock.COVER, ToppingBlock.Cover.LAID);
        syncToppings();
    }

    /** Takes the uppermost one off; AIR when there is none. */
    BlockState takeTopping() {
        BlockState t = over.isAir() ? topping : over;
        if (over.isAir()) topping = NOTHING; else over = NOTHING;
        if (!t.isAir()) syncToppings();
        return t;
    }

    private void syncToppings() {
        setChanged();
        if (level != null && !level.isClientSide) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
    }

    private void saveToppings(CompoundTag tag) {
        if (!topping.isAir()) tag.put("Topping", net.minecraft.nbt.NbtUtils.writeBlockState(topping));
        if (!over.isAir()) tag.put("Over", net.minecraft.nbt.NbtUtils.writeBlockState(over));
    }

    private static BlockState readTopping(CompoundTag tag, String key) {
        BlockState s = tag.contains(key) ? net.minecraft.nbt.NbtUtils.readBlockState(
                net.minecraft.core.registries.BuiltInRegistries.BLOCK.asLookup(), tag.getCompound(key)) : NOTHING;
        return s.getBlock() instanceof ToppingBlock ? s : NOTHING;     // its pack may be gone
    }

    private void loadToppings(CompoundTag tag) {
        topping = readTopping(tag, "Topping");
        over = readTopping(tag, "Over");
        if (level != null && level.isClientSide) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 8);
    }

    /** Clients only need the toppings, the inventory stays on the server like any chest's. */
    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        saveToppings(tag);
        return tag;
    }

    @Override
    public net.minecraft.network.protocol.Packet<net.minecraft.network.protocol.game.ClientGamePacketListener> getUpdatePacket() {
        return net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket.create(this);
    }
}
