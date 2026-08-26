package com.mizunodeco;

import java.util.EnumMap;
import java.util.List;

import com.mojang.serialization.MapCodec;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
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
public class DecoBlock extends HorizontalDirectionalBlock {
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

    /**
     * FACING value that makes this block's visual front point toward {@code front}. FLIP-mode
     * blocks store their front direction in FACING; every other mode stores the opposite (their
     * blockstate y-rotations compensate). Used by shelf displays to face guests outward.
     */
    public Direction facingForFront(Direction front) {
        return mode == FLIP ? front : front.getOpposite();
    }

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
        for (Direction d : Direction.Plane.HORIZONTAL) shapes.put(d, rotate(northShape, d));
    }

    private static VoxelShape rotate(VoxelShape shape, Direction dir) {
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
        return out[0].isEmpty() ? Shapes.block() : out[0];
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
        if (!level.isClientSide) {
            AABB area = new AABB(pos);
            List<SeatEntity> existing = level.getEntitiesOfClass(SeatEntity.class, area);
            if (existing.isEmpty() && player.getVehicle() == null) {
                SeatEntity seat = ModEntities.SEAT.get().create(level);
                if (seat != null) {
                    double h = Math.min(0.55, Math.max(0.30, seatHeight(state, level, pos)));
                    seat.setPos(pos.getX() + 0.5, pos.getY() + h, pos.getZ() + 0.5);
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

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, FINE);
    }
}
