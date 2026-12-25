package com.mizunodeco;

import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * A {@link DecoBlock} that also holds items: right-click opens a 27-slot chest-style inventory.
 * Same placement/hitbox behaviour as a normal deco block, plus a backing {@link StorageBlockEntity}.
 */
public class StorageBlock extends DecoBlock implements EntityBlock {
    public StorageBlock(Properties props, VoxelShape northShape, boolean solid, int mode, boolean sit) {
        super(props, northShape, solid, mode, sit);
        AABB b = northShape.isEmpty() ? new AABB(0, 0, 0, 1, 1, 1) : northShape.bounds();
        panel = !(this instanceof ShelfBlock) && (mode == FLOOR && b.maxZ <= 0.25 || mode == FLIP && b.minZ >= 0.75);
    }

    // ---- cupboard doors and drawer fronts: they share their cell (see PanelEntity) -----------

    /** Only a thin front on the wall behind, the rest of its cell is free. */
    private final boolean panel;

    public boolean isPanel() { return panel; }

    /** All of the panel, measured from the cell it is in. */
    AABB panelBox(BlockState state) {
        Direction f = state.getValue(FACING);
        AABB box = panelShape(state).bounds();
        if (footprint() != null) for (int[] c : footprint().cells(f)) {
            VoxelShape s = footprint().shape(f, c[0], c[1], c[2]);
            if (!s.isEmpty()) box = box.minmax(s.bounds().move(c[0], c[1], c[2]));
        }
        return box;
    }

    VoxelShape panelShape(BlockState state) { return shapes.get(state.getValue(FACING)); }

    /** The panel this cell belongs to, or null when something else (or a turned one) is there. */
    private static WideFillerBlock.Master panelAt(BlockGetter level, BlockPos pos) {
        BlockState s = level.getBlockState(pos);
        WideFillerBlock.Master m = s.getBlock() instanceof WideFillerBlock ? WideFillerBlock.master(level, pos, s)
                : s.getBlock() instanceof StorageBlock b ? new WideFillerBlock.Master(pos, s, b, 0, 0, 0) : null;
        return m != null && m.block() instanceof StorageBlock b && b.panel && m.state().getValue(FINE) == 0 ? m : null;
    }

    /** Is there a panel here that looks the same way as {@code state} would? */
    static boolean panelFacing(Level level, BlockPos pos, BlockState state) {
        WideFillerBlock.Master m = panelAt(level, pos);
        return PanelEntity.taken(level, pos, state)
                || m != null && state.getBlock() instanceof DecoBlock d && m.block().frontOf(m.state()) == d.frontOf(state);
    }

    /** May a player's {@code state} go into this cell although a panel is there? */
    static boolean letsIn(Level level, BlockPos pos, BlockState state) {
        if (panelAt(level, pos) == null
                || state != null && state.getBlock() instanceof StorageBlock b && b.panel && panelFacing(level, pos, state)) return false;
        PanelEntity.letIn(level, pos);
        return true;
    }

    /** The same for the cell a player clicked into; a click on the panel itself still means the next cell. */
    static boolean letsIn(BlockPlaceContext ctx) {
        if (ctx.getPlayer() == null || ctx.replacingClickedOnBlock()) return false;
        return letsIn(ctx.getLevel(), ctx.getClickedPos(), ctx.getItemInHand().getItem() instanceof PanelItem i
                ? i.getBlock().getStateForPlacement(ctx) : null);
    }

    @Override
    protected boolean canBeReplaced(BlockState state, BlockPlaceContext ctx) {
        return super.canBeReplaced(state, ctx) || panel && letsIn(ctx);
    }

    /** Called while the block in {@code pos} is replaced: hangs the panel that was there up instead. */
    static void makeWay(BlockState state, Level level, BlockPos pos, BlockState newState) {
        if (!(state.getBlock() instanceof StorageBlock b) || !b.panel || newState.isAir() || !PanelEntity.letInNow(level, pos)
                || newState.is(b) && newState.getValue(FACING) == state.getValue(FACING)) return;
        PanelEntity.hang(level, pos, state, level.getBlockEntity(pos) instanceof StorageBlockEntity be ? be : null);
    }

    /** A panel goes on the wall that was clicked, also when the player looks at it from the side. */
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        BlockState state = super.getStateForPlacement(ctx);
        if (!panel || state == null) return state;
        if (ctx.getClickedFace().getAxis().isHorizontal() && !ctx.replacingClickedOnBlock())
            state = state.setValue(FACING, facingForFront(ctx.getClickedFace()));
        return PanelEntity.taken(ctx.getLevel(), ctx.getClickedPos(), state) ? null : state;
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new StorageBlockEntity(pos, state);
    }

    /** A doily or countertop in hand goes on top instead of opening it. */
    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                              Player player, InteractionHand hand, BlockHitResult hit) {
        return stack.getItem() instanceof ToppingItem && hit.getDirection() == Direction.UP
                ? ItemInteractionResult.SKIP_DEFAULT_BLOCK_INTERACTION
                : super.useItemOn(stack, state, level, pos, player, hand, hit);
    }

    /** With a countertop, its slab is part of the hitbox. */
    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        VoxelShape s = super.getShape(state, level, pos, ctx);
        return level.getBlockEntity(pos) instanceof StorageBlockEntity be && !be.getTopping().isAir()
                ? Shapes.or(s, ToppingBlock.slab(be.getTopping())) : s;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (player.isShiftKeyDown() && hit.getDirection() == Direction.UP
                && player.getMainHandItem().isEmpty() && player.getOffhandItem().isEmpty()
                && level.getBlockEntity(pos) instanceof StorageBlockEntity be && !be.getTopping().isAir()) {
            if (!level.isClientSide) {
                BlockState t = be.takeTopping();
                if (!player.isCreative()) Block.popResource(level, pos.above(), new ItemStack(t.getBlock()));
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
        InteractionResult rot = trySneakRotate(state, level, pos, player);
        if (rot != null) return rot;
        if (!level.isClientSide) {
            BlockEntity be = level.getBlockEntity(pos);
            if (be instanceof StorageBlockEntity sbe) {
                player.openMenu(sbe);
                level.playSound(null, pos, SoundEvents.BARREL_OPEN, SoundSource.BLOCKS,
                        0.5F, level.getRandom().nextFloat() * 0.1F + 0.9F);
            }
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean moved) {
        makeWay(state, level, pos, newState);
        if (!state.is(newState.getBlock())) {
            BlockEntity be = level.getBlockEntity(pos);
            if (be instanceof StorageBlockEntity sbe) {
                Containers.dropContents(level, pos, sbe);
                for (BlockState t; !(t = sbe.takeTopping()).isAir(); ) Block.popResource(level, pos, new ItemStack(t.getBlock()));
            }
        }
        super.onRemove(state, level, pos, newState, moved);
    }
}
