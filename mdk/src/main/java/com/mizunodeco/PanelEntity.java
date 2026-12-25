package com.mizunodeco;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.NonNullList;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.Container;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.AABB;

/**
 * A cupboard door or drawer front that shares its cell. On its own it is a {@link StorageBlock};
 * when something else goes into the same cell it is hung on the wall behind instead, the way an
 * item frame is, and keeps what it holds.
 */
public class PanelEntity extends Entity implements Container, MenuProvider {
    private static final EntityDataAccessor<BlockState> STATE =
            SynchedEntityData.defineId(PanelEntity.class, EntityDataSerializers.BLOCK_STATE);

    private NonNullList<ItemStack> items = NonNullList.withSize(27, ItemStack.EMPTY);
    /** The saved state of a piece whose pack is missing right now, so that it returns with the pack. */
    private CompoundTag lost;
    private int hits, lastHit;

    public PanelEntity(EntityType<?> type, Level level) {
        super(type, level);
        this.noPhysics = true;
        this.setNoGravity(true);
    }

    // ---- sharing a cell ----------------------------------------------------------------------

    /** The last cell a player's piece was let into although a panel is there. */
    private static Level askedLevel;
    private static BlockPos askedPos = BlockPos.ZERO;
    private static long askedAt;

    static void letIn(Level level, BlockPos pos) {
        if (level.isClientSide) return;
        askedLevel = level;
        askedPos = pos.immutable();
        askedAt = level.getGameTime();
    }

    /** Is the block here being replaced by what a player just placed (not by a command or an explosion)? */
    static boolean letInNow(Level level, BlockPos pos) {
        return askedLevel == level && askedAt == level.getGameTime() && askedPos.distManhattan(pos) <= 3;
    }

    /** Is there already a hanging panel that looks the same way in this place? */
    static boolean taken(Level level, BlockPos pos, BlockState state) {
        if (!(state.getBlock() instanceof StorageBlock b)) return false;
        AABB box = b.panelBox(state).move(pos).deflate(0.01);
        for (PanelEntity p : level.getEntitiesOfClass(PanelEntity.class, box))
            if (p.state().getBlock() instanceof StorageBlock o && o.frontOf(p.state()) == b.frontOf(state)) return true;
        return false;
    }

    /** Hangs a panel in this cell; what {@code from} holds moves along. */
    static void hang(Level level, BlockPos pos, BlockState state, Container from) {
        PanelEntity p = ModEntities.PANEL.get().create(level);
        if (p == null) return;
        p.setPos(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5);
        p.setState(state);
        if (from != null) {
            for (int i = 0; i < Math.min(p.items.size(), from.getContainerSize()); i++)
                p.items.set(i, from.removeItemNoUpdate(i));
            if (from instanceof StorageBlockEntity be) p.setCustomName(be.getCustomName());
        }
        level.addFreshEntity(p);
    }

    // ---- the piece ---------------------------------------------------------------------------

    public BlockState state() { return entityData.get(STATE); }

    private void setState(BlockState state) {
        entityData.set(STATE, state);
        setBoundingBox(makeBoundingBox());
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (STATE.equals(key)) setBoundingBox(makeBoundingBox());
    }

    @Override
    protected AABB makeBoundingBox() {
        return state().getBlock() instanceof StorageBlock b
                ? b.panelBox(state()).move(getX() - 0.5, getY(), getZ() - 0.5) : super.makeBoundingBox();
    }

    @Override
    public void tick() {
        // another mod forbade the placing and the block was put back: it still has everything
        if (!level().isClientSide && tickCount <= 2 && level().getBlockState(blockPosition()) == state()) {
            items.clear();
            discard();
        }
    }

    @Override public boolean isPickable() { return !isRemoved() && !state().isAir(); }

    @Override public PushReaction getPistonPushReaction() { return PushReaction.IGNORE; }

    @Override public boolean isIgnoringBlockTriggers() { return true; }

    @Override public boolean shouldRenderAtSqrDistance(double d) { return d < 128 * 128; }

    @Override protected Component getTypeName() { return state().getBlock().getName(); }

    @Override public ItemStack getPickResult() { return new ItemStack(state().getBlock()); }

    @Override
    public float rotate(Rotation rot) {
        setState(state().rotate(rot));
        return super.rotate(rot);
    }

    @Override
    public float mirror(Mirror mirror) {
        setState(state().mirror(mirror));
        return super.mirror(mirror);
    }

    // ---- use and breaking --------------------------------------------------------------------

    @Override
    public InteractionResult interact(Player player, InteractionHand hand) {
        if (state().isAir() || player.isSpectator()) return InteractionResult.PASS;
        ItemStack held = player.getItemInHand(hand);
        if (state().getBlock() instanceof StackDrawerBlock d && !state().getValue(StackDrawerBlock.DOUBLE) && held.is(d.asItem())) {
            if (!level().isClientSide) {
                setState(state().setValue(StackDrawerBlock.DOUBLE, true));
                if (!player.isCreative()) held.shrink(1);
                playSound(SoundEvents.WOOD_PLACE, 0.9F, 1.0F);
            }
            return InteractionResult.sidedSuccess(level().isClientSide);
        }
        if (!level().isClientSide) {
            player.openMenu(this);
            level().playSound(null, blockPosition(), SoundEvents.BARREL_OPEN, SoundSource.BLOCKS,
                    0.5F, random.nextFloat() * 0.1F + 0.9F);
        }
        return InteractionResult.sidedSuccess(level().isClientSide);
    }

    /** Players who may not build here cannot break it either. */
    @Override
    public boolean skipAttackInteraction(Entity by) {
        return by instanceof Player p && (!p.mayBuild() || !level().mayInteract(p, blockPosition()));
    }

    /** Comes off at the third hit, so that a slip does not spill what is inside. */
    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (level().isClientSide || isRemoved()) return true;
        boolean blast = source.is(DamageTypeTags.IS_EXPLOSION);
        if (!blast && !(source.getDirectEntity() instanceof Player)) return false;
        boolean creative = !blast && ((Player) source.getDirectEntity()).isCreative();
        if (tickCount - lastHit > 60) hits = 0;
        lastHit = tickCount;
        if (!creative && !blast && ++hits < 3) {
            playSound(state().getSoundType().getHitSound(), 0.6F, 0.8F);
            return true;
        }
        level().levelEvent(2001, blockPosition(), Block.getId(state()));
        if (!creative && level().getGameRules().getBoolean(GameRules.RULE_DOENTITYDROPS)) {
            spawnAtLocation(getPickResult());
            if (state().getBlock() instanceof StackDrawerBlock && state().getValue(StackDrawerBlock.DOUBLE))
                spawnAtLocation(getPickResult());
        }
        kill();
        return true;
    }

    @Override
    public void remove(RemovalReason reason) {
        if (!level().isClientSide && reason.shouldDestroy()) Containers.dropContents(level(), this, this);
        super.remove(reason);
    }

    // ---- contents ----------------------------------------------------------------------------

    @Override public int getContainerSize() { return items.size(); }
    @Override public boolean isEmpty() { return items.stream().allMatch(ItemStack::isEmpty); }
    @Override public ItemStack getItem(int slot) { return items.get(slot); }
    @Override public ItemStack removeItem(int slot, int n) { return ContainerHelper.removeItem(items, slot, n); }
    @Override public ItemStack removeItemNoUpdate(int slot) { return ContainerHelper.takeItem(items, slot); }
    @Override public void setItem(int slot, ItemStack stack) { items.set(slot, stack); }
    @Override public void setChanged() {}
    @Override public boolean stillValid(Player player) { return !isRemoved() && player.distanceToSqr(this) <= 64; }
    @Override public void clearContent() { items.clear(); }

    @Override
    public AbstractContainerMenu createMenu(int id, Inventory inv, Player player) { return ChestMenu.threeRows(id, inv, this); }

    @Override
    public Component getDisplayName() {
        return hasCustomName() ? super.getDisplayName() : Component.translatable("container.chest");
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) { builder.define(STATE, Blocks.AIR.defaultBlockState()); }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        tag.put("State", lost != null ? lost : NbtUtils.writeBlockState(state()));
        ContainerHelper.saveAllItems(tag, items, registryAccess());
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        BlockState s = NbtUtils.readBlockState(BuiltInRegistries.BLOCK.asLookup(), tag.getCompound("State"));
        lost = s.getBlock() instanceof StorageBlock ? null : tag.getCompound("State");
        setState(lost == null ? s : Blocks.AIR.defaultBlockState());
        items = NonNullList.withSize(27, ItemStack.EMPTY);
        ContainerHelper.loadAllItems(tag, items, registryAccess());
    }
}
