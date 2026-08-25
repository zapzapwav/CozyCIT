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
        registerDefaultState(this.stateDefinition.any().setValue(FACING, Direction.NORTH));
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

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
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
        builder.add(FACING);
    }
}
