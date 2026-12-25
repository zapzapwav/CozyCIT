package com.mizunodeco;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Invisible part of a piece that spans several cells (see {@link Footprint}). The state stores the
 * way back to the cell the piece was placed in; hitbox, clicks and breaking all belong to it.
 */
public class WideFillerBlock extends Block implements CitUseCompat {
    /** Offset from the piece to this part; x and z are stored + 2. */
    public static final IntegerProperty DX = IntegerProperty.create("dx", 0, 4);
    public static final IntegerProperty DY = IntegerProperty.create("dy", 0, 2);
    public static final IntegerProperty DZ = IntegerProperty.create("dz", 0, 4);

    public WideFillerBlock(Properties props) {
        super(props);
        registerDefaultState(this.stateDefinition.any().setValue(DX, 2).setValue(DY, 0).setValue(DZ, 2));
    }

    @Override
    public void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(DX, DY, DZ);
    }

    public static BlockState at(int dx, int dy, int dz) {
        return ModBlocks.WIDE_FILLER.get().defaultBlockState().setValue(DX, dx + 2).setValue(DY, dy).setValue(DZ, dz + 2);
    }

    /** The piece a part belongs to. */
    public record Master(BlockPos pos, BlockState state, DecoBlock block, int dx, int dy, int dz) {
        VoxelShape shape() { return block.footprint().shape(state.getValue(DecoBlock.FACING), dx, dy, dz); }
        VoxelShape outline() { return block.footprint().outline(state.getValue(DecoBlock.FACING), dx, dy, dz); }
    }

    /** Null when the piece is gone (or was turned away from this cell). */
    public static Master master(BlockGetter level, BlockPos pos, BlockState state) {
        int dx = state.getValue(DX) - 2, dy = state.getValue(DY), dz = state.getValue(DZ) - 2;
        BlockPos mp = pos.offset(-dx, -dy, -dz);
        BlockState ms = level.getBlockState(mp);
        return ms.getBlock() instanceof DecoBlock db && db.footprint() != null
                && db.footprint().has(ms.getValue(DecoBlock.FACING), dx, dy, dz)
                ? new Master(mp, ms, db, dx, dy, dz) : null;
    }

    // ---- looks and light: nothing to see here ------------------------------------------------

    @Override public RenderShape getRenderShape(BlockState state) { return RenderShape.INVISIBLE; }

    @Override public boolean propagatesSkylightDown(BlockState state, BlockGetter level, BlockPos pos) { return true; }

    @Override public float getShadeBrightness(BlockState state, BlockGetter level, BlockPos pos) { return 1.0F; }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        Master m = master(level, pos, state);
        VoxelShape s = m == null ? Shapes.empty() : m.outline();
        return s.isEmpty() ? Shapes.block() : s;   // a stray part must stay breakable
    }

    @Override
    public VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        Master m = master(level, pos, state);
        return m == null || !m.block().isSolid() ? Shapes.empty() : m.shape();
    }

    // ---- clicks go to the piece --------------------------------------------------------------

    @Override
    public InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                              Player player, InteractionHand hand, BlockHitResult hit) {
        Master m = master(level, pos, state);
        if (m == null) return InteractionResult.PASS;
        return m.block().useItemOn(stack, m.state(), level, m.pos(), player, hand, hit.withPosition(m.pos()));
    }

    @Override
    public InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        Master m = master(level, pos, state);
        if (m == null) return InteractionResult.PASS;
        if (m.block().isSeat() && m.dy() == 0) {      // sit where you clicked, not in the first cell
            InteractionResult rot = m.block().trySneakRotate(m.state(), level, m.pos(), player);
            return rot != null ? rot : DecoBlock.sitDown(level, pos, player, 0.45);
        }
        return m.block().useWithoutItem(m.state(), level, m.pos(), player, hit.withPosition(m.pos()));
    }

    /** 1.20.1 has a single use(); {@link CitUseCompat} restores the 1.20.5 split semantics. */
    @Override
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player,
                                 InteractionHand hand, BlockHitResult hit) {
        if (CushionBlock.isCushion(player.getItemInHand(hand)) && Seat.at(level, pos) != null) return InteractionResult.PASS;
        return citUse(state, level, pos, player, hand, hit);
    }

    @Override
    public ItemStack getCloneItemStack(BlockGetter level, BlockPos pos, BlockState state) {
        Master m = master(level, pos, state);
        return m == null ? ItemStack.EMPTY : new ItemStack(m.block());
    }

    /** The upper half of a tall cupboard door shares its cell just like the lower one. */
    @Override
    public boolean canBeReplaced(BlockState state, BlockPlaceContext ctx) {
        return super.canBeReplaced(state, ctx) || StorageBlock.letsIn(ctx);
    }

    // ---- the piece and its parts go together -------------------------------------------------

    @Override
    protected void spawnDestroyParticles(Level level, Player player, BlockPos pos, BlockState state) {
        Master m = master(level, pos, state);
        super.spawnDestroyParticles(level, player, pos, m == null ? state : m.state());
    }

    @Override
    public void playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        Master m = master(level, pos, state);
        super.playerWillDestroy(level, pos, state, player);
        if (m != null && !level.isClientSide) level.destroyBlock(m.pos(), !player.isCreative(), player);
    }

    @Override
    public void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean moved) {
        if (!newState.is(this)) {
            Master m = master(level, pos, state);        // blown up, or replaced by a command
            if (m != null && !newState.isAir() && m.block() instanceof StorageBlock b && b.isPanel() && PanelEntity.letInNow(level, pos)) {
                StorageBlock.makeWay(m.state(), level, m.pos(), newState);
                level.setBlock(m.pos(), Blocks.AIR.defaultBlockState(), 3);
            } else if (m != null) level.destroyBlock(m.pos(), true);
            CushionBlock.dropFrom(level, pos.above());
        }
        super.onRemove(state, level, pos, newState, moved);
    }

    @Override
    public BlockState updateShape(BlockState state, Direction dir, BlockState neighbor,
                                     LevelAccessor level, BlockPos pos, BlockPos neighborPos) {
        BlockPos mp = pos.offset(2 - state.getValue(DX), -state.getValue(DY), 2 - state.getValue(DZ));
        return neighborPos.equals(mp) && master(level, pos, state) == null
                ? Blocks.AIR.defaultBlockState() : state;
    }

    @Override
    public BlockState rotate(BlockState state, Rotation rot) {
        int x = state.getValue(DX) - 2, z = state.getValue(DZ) - 2;
        return switch (rot) {
            case CLOCKWISE_90 -> state.setValue(DX, 2 - z).setValue(DZ, 2 + x);
            case CLOCKWISE_180 -> state.setValue(DX, 2 - x).setValue(DZ, 2 - z);
            case COUNTERCLOCKWISE_90 -> state.setValue(DX, 2 + z).setValue(DZ, 2 - x);
            default -> state;
        };
    }
}
