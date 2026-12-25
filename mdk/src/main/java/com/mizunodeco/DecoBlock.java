package com.mizunodeco;

import java.util.EnumMap;
import java.util.List;

import com.mojang.serialization.MapCodec;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Generic decorative block. Placement mode:
 * 0 floor, 1 flip(180), 2 ceiling, 3 bed, 4 wall-mount(face clicked wall).
 * When {@code sit} is true, right-clicking seats the player.
 */
public class DecoBlock extends HorizontalDirectionalBlock implements Settle.Standing {
    public static final int FLOOR = 0, FLIP = 1, CEILING = 2, BED = 3, WALL_MOUNT = 4;

    /**
     * Extra y-rotation in 22.5° steps on top of FACING: total = facing + fine * 22.5°, giving
     * the vanilla-sign 16 directions. Sneak + empty hand cycles it (see trySneakRotate); fine > 0
     * is rendered by the client's FineRotatedModel wrapper — fine == 0 is the plain baked model,
     * and the static blockstates need no change because unlisted properties match any value.
     * The hitbox stays axis-aligned (VoxelShapes can't rotate arbitrarily).
     */
    public static final net.minecraft.world.level.block.state.properties.IntegerProperty FINE =
            net.minecraft.world.level.block.state.properties.IntegerProperty.create("fine", 0, 3);

    public static final MapCodec<DecoBlock> CODEC =
            simpleCodec(p -> new DecoBlock(p, Shapes.block(), true, 0, false));

    @Override
    protected MapCodec<? extends HorizontalDirectionalBlock> codec() { return CODEC; }

    private final boolean solid;
    private final int mode;
    private final boolean sit;
    protected final EnumMap<Direction, VoxelShape> shapes = new EnumMap<>(Direction.class);
    private Footprint footprint;
    private float[] seat;
    private boolean rests, floor;

    /**
     * FACING value that makes this block's visual front point toward {@code front}. FLIP-mode
     * blocks store their front direction in FACING; every other mode stores the opposite (their
     * blockstate y-rotations compensate). Used by shelf displays to face guests outward.
     */
    public Direction facingForFront(Direction front) {
        return mode == FLIP ? front : front.getOpposite();
    }

    /** The way this block's front points. */
    public Direction frontOf(BlockState state) { return facingForFront(state.getValue(FACING)); }

    /** Set right after construction: the other cells of a big piece, and where one sits on a seat. */
    void setup(Footprint footprint, float[] seat, boolean rests, boolean floor) {
        this.footprint = footprint;
        this.seat = seat;
        this.rests = rests;
        this.floor = floor;
    }

    /** It has a base to stand on, so it comes down onto low tables (see {@link Settle}). */
    @Override public boolean stands(BlockState state) { return rests; }

    @Override public boolean floors(BlockState state) { return rests || floor; }

    /** The piece itself in its own cell, for finding its tabletop. */
    VoxelShape bodyShape(BlockState state) { return shapes.getOrDefault(state.getValue(FACING), Shapes.block()); }

    /** Null for everything that fits its cell. */
    public Footprint footprint() { return footprint; }

    /** {height, distance to the backrest} in pixels, null when nobody sits here (see {@link Seat}). */
    public float[] seat() { return seat; }

    public boolean isSeat() { return sit; }

    public boolean isSolid() { return solid; }

    public DecoBlock(Properties props, VoxelShape northShape, boolean solid, int mode, boolean sit) {
        super(props);
        this.solid = solid;
        this.mode = mode;
        this.sit = sit;
        // guard hasProperty: a subclass overriding createBlockStateDefinition without calling
        // super won't have FINE, and must not crash the whole registry event
        BlockState def = this.stateDefinition.any().setValue(FACING, Direction.NORTH);
        if (def.hasProperty(FINE)) def = def.setValue(FINE, 0);
        registerDefaultState(def);
        for (Direction d : Direction.Plane.HORIZONTAL) shapes.put(d, northShape.isEmpty() ? Shapes.block() : rotate(northShape, d));
    }

    static VoxelShape rotate(VoxelShape shape, Direction dir) {
        VoxelShape[] out = { Shapes.empty() };
        shape.forAllBoxes((x0, y0, z0, x1, y1, z1) -> {
            VoxelShape b;
            switch (dir) {
                case EAST  -> b = Shapes.box(1 - z1, y0, x0, 1 - z0, y1, x1);
                case SOUTH -> b = Shapes.box(1 - x1, y0, 1 - z1, 1 - x0, y1, 1 - z0);
                case WEST  -> b = Shapes.box(z0, y0, 1 - x1, z1, y1, 1 - x0);
                default    -> b = Shapes.box(x0, y0, z0, x1, y1, z1);
            }
            out[0] = Shapes.or(out[0], b);
        });
        return out[0];
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return shapes.getOrDefault(state.getValue(FACING), Shapes.block());
    }

    @Override
    protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return solid ? getShape(state, level, pos, ctx) : Shapes.empty();
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        Direction facing;
        if (mode == WALL_MOUNT) {
            // attach to the wall the player is looking at
            facing = ctx.getHorizontalDirection();
        } else if (mode == FLIP) {
            facing = ctx.getHorizontalDirection().getOpposite();
        } else {
            facing = ctx.getHorizontalDirection();
        }
        return this.defaultBlockState().setValue(FACING, facing);
    }

    /** Whether sneak-rotation applies to this state; subclasses veto wall/ceiling forms etc. */
    protected boolean canFineRotate(BlockState state) { return true; }

    /**
     * Sneak + both hands empty -> advance the block 22.5° clockwise (fine 0->3, then the next
     * FACING). Called at the head of every use handler in the DecoBlock family; returns null
     * when the click is not a rotation gesture so the caller continues with its own behaviour.
     */
    protected InteractionResult trySneakRotate(BlockState state, Level level, BlockPos pos, Player player) {
        placeParts(level, pos, state);      // pieces from before they had parts get them on a click
        if (!canFineRotate(state)) return null;
        return sneakRotate(state, level, pos, player);
    }

    /** One 22.5° step: fine 0->3, then wrap and turn FACING clockwise (when the state has one). */
    public static BlockState advanceFine(BlockState state) {
        int f = state.getValue(FINE) + 1;
        if (f <= 3) return state.setValue(FINE, f);
        BlockState next = state.setValue(FINE, 0);
        if (next.hasProperty(HorizontalDirectionalBlock.FACING)) {
            next = next.setValue(HorizontalDirectionalBlock.FACING,
                    next.getValue(HorizontalDirectionalBlock.FACING).getClockWise());
        }
        return next;   // no facing property: 4 fine steps cover 0-67.5°, enough for 90°-symmetric blocks
    }

    /**
     * Sneak + both hands empty -> advance one 22.5° step. Static so blocks outside the DecoBlock
     * hierarchy (pots, sofas, connecting tables, cloth covers) can share the gesture; returns
     * null when the click is not a rotation gesture so callers continue with their own behaviour.
     */
    public static InteractionResult sneakRotate(BlockState state, Level level, BlockPos pos, Player player) {
        if (!player.isShiftKeyDown()) return null;
        if (!player.getMainHandItem().isEmpty() || !player.getOffhandItem().isEmpty()) return null;
        if (!state.hasProperty(FINE)) return null;
        if (state.getBlock() instanceof DecoBlock db && db.footprint != null) return db.turnWhole(state, level, pos);
        if (!level.isClientSide) {
            level.setBlock(pos, advanceFine(state), 3);
            level.playSound(null, pos, net.minecraft.sounds.SoundEvents.ITEM_FRAME_ROTATE_ITEM,
                    net.minecraft.sounds.SoundSource.BLOCKS, 0.6F, 1.0F);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        InteractionResult rot = trySneakRotate(state, level, pos, player);
        if (rot != null) return rot;
        if (!sit) return InteractionResult.PASS;
        return sitDown(level, pos, player, Math.min(0.55, Math.max(0.30, seatHeight(state, level, pos))));
    }

    /** Seats the player {@code height} blocks above the bottom of this cell, unless it is taken. */
    static InteractionResult sitDown(Level level, BlockPos pos, Player player, double height) {
        if (!level.isClientSide) {
            double sunk = Settle.sunk(level.getBlockState(pos), level, pos);      // the chair may stand on a rug
            List<SeatEntity> existing = level.getEntitiesOfClass(SeatEntity.class, new AABB(pos).move(0, sunk, 0));
            if (existing.isEmpty() && player.getVehicle() == null) {
                SeatEntity seat = ModEntities.SEAT.get().create(level);
                if (seat != null) {
                    seat.setPos(pos.getX() + 0.5, pos.getY() + sunk + height, pos.getZ() + 0.5);
                    level.addFreshEntity(seat);
                    player.startRiding(seat);
                }
            }
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    private double seatHeight(BlockState state, Level level, BlockPos pos) {
        VoxelShape s = getShape(state, level, pos, CollisionContext.empty());
        return s.isEmpty() ? 0.4 : Math.max(0.3, s.max(Direction.Axis.Y) - 0.15);
    }

    /** A cushion in hand goes onto the seat instead of sitting down. */
    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                              Player player, InteractionHand hand, BlockHitResult hit) {
        return seat != null && CushionBlock.isCushion(stack) ? ItemInteractionResult.SKIP_DEFAULT_BLOCK_INTERACTION
                : super.useItemOn(stack, state, level, pos, player, hand, hit);
    }

    // ---- pieces that span several cells ------------------------------------------------------

    /** May the part of the piece at {@code pos} go into this cell? */
    private boolean partFits(Level level, BlockPos pos, BlockPos cell, BlockState state) {
        BlockState there = level.getBlockState(cell);
        if (there.canBeReplaced()) return !level.isOutsideBuildHeight(cell);
        if (there.getBlock() instanceof ShelfTopBlock) return cell.equals(pos.above());   // our old filler
        WideFillerBlock.Master m = there.getBlock() instanceof WideFillerBlock
                ? WideFillerBlock.master(level, cell, there) : null;
        return m != null && m.pos().equals(pos) || StorageBlock.letsIn(level, cell, state);
    }

    /** Are all extra cells free (and, for a new piece, is nobody standing in them)? */
    boolean footprintFits(Level level, BlockPos pos, BlockState state, boolean fresh) {
        if (footprint == null) return true;
        Direction f = state.getValue(FACING);
        for (int[] c : footprint.cells(f)) {
            BlockPos p = pos.offset(c[0], c[1], c[2]);
            if (!partFits(level, pos, p, state)) return false;
            if (fresh && solid && !level.isUnobstructed(null, footprint.shape(f, c[0], c[1], c[2])
                    .move(p.getX(), p.getY(), p.getZ()))) return false;
        }
        return true;
    }

    /** Puts the missing parts where there is room for them. */
    void placeParts(Level level, BlockPos pos, BlockState state) {
        if (footprint == null || level.isClientSide || state.getValue(FINE) != 0) return;
        for (int[] c : footprint.cells(state.getValue(FACING))) {
            BlockPos p = pos.offset(c[0], c[1], c[2]);
            BlockState part = WideFillerBlock.at(c[0], c[1], c[2]);
            if (level.getBlockState(p) != part && partFits(level, pos, p, state)) level.setBlock(p, part, 3);
        }
    }

    /** Sneak-rotation of a big piece: a quarter turn, to the next side where all of it fits. */
    private InteractionResult turnWhole(BlockState state, Level level, BlockPos pos) {
        if (!level.isClientSide) {
            BlockState next = state.setValue(FINE, 0);
            for (int i = 0; i < 3; i++) {
                next = next.setValue(FACING, next.getValue(FACING).getClockWise());
                if (!footprintFits(level, pos, next, false)) continue;
                level.setBlock(pos, next, 3);
                removeParts(level, pos, state);
                placeParts(level, pos, next);
                level.playSound(null, pos, net.minecraft.sounds.SoundEvents.ITEM_FRAME_ROTATE_ITEM,
                        net.minecraft.sounds.SoundSource.BLOCKS, 0.6F, 1.0F);
                break;
            }
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    /** Clears the parts {@code old} had, once the piece itself is gone or turned. */
    private void removeParts(Level level, BlockPos pos, BlockState old) {
        for (int[] c : footprint.cells(old.getValue(FACING))) {
            BlockPos p = pos.offset(c[0], c[1], c[2]);
            BlockState there = level.getBlockState(p);
            if (there == WideFillerBlock.at(c[0], c[1], c[2]) && WideFillerBlock.master(level, p, there) == null)
                level.setBlock(p, Blocks.AIR.defaultBlockState(), 3);
        }
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        placeParts(level, pos, state);
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean moved) {
        super.onRemove(state, level, pos, newState, moved);
        if (state.is(newState.getBlock())) return;
        if (footprint != null) removeParts(level, pos, state);
        if (seat != null) CushionBlock.dropFrom(level, pos.above());
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, FINE);
    }
}
