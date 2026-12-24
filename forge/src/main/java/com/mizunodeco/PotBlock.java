package com.mizunodeco;

import java.util.EnumMap;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;

/**
 * Multi-form decorative block in ONE item: the model depends on the face it is placed against
 * (face=floor|wall|ceiling blockstate). Used for Mizuno's potted plants, tulip/leather/plate
 * wall pairs, pennants and string lights.
 *
 * hasFloor=false  -> a wall-style item (pennant): clicks on top faces give the WALL form.
 * hasCeiling=false-> no hanging form: clicks on bottom faces fall back to floor (or wall).
 * wallOpposite    -> the wall model faces INTO the wall (the no-flip authoring convention:
 *                    tulips/leather/bowls/pennants); otherwise it faces the player (flip).
 * solid          -> the floor and wall forms block movement (planters, window boxes).
 */
public class PotBlock extends Block implements CitUseCompat, Settle.Standing {
    public static final EnumProperty<AttachFace> FACE = BlockStateProperties.ATTACH_FACE;
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;

    private final EnumMap<AttachFace, EnumMap<Direction, VoxelShape>> shapes = new EnumMap<>(AttachFace.class);
    private final boolean hasFloor;
    private final boolean hasCeiling;
    private final boolean wallOpposite;
    private final boolean solid;

    public PotBlock(Properties props, VoxelShape floorShape, VoxelShape wallShape, VoxelShape ceilingShape,
                    boolean hasFloor, boolean hasCeiling, boolean wallOpposite, boolean solid) {
        super(props);
        this.hasFloor = hasFloor;
        this.hasCeiling = hasCeiling;
        this.wallOpposite = wallOpposite;
        this.solid = solid;
        registerDefaultState(this.stateDefinition.any()
                .setValue(FACE, hasFloor ? AttachFace.FLOOR : AttachFace.WALL)
                .setValue(FACING, Direction.NORTH));
        put(AttachFace.FLOOR, floorShape);
        put(AttachFace.WALL, wallShape);
        put(AttachFace.CEILING, ceilingShape);
    }

    @Override public boolean stands(BlockState state) { return state.getValue(FACE) == AttachFace.FLOOR; }

    private void put(AttachFace face, VoxelShape north) {
        EnumMap<Direction, VoxelShape> m = new EnumMap<>(Direction.class);
        for (Direction d : Direction.Plane.HORIZONTAL) m.put(d, rotate(north, d));
        shapes.put(face, m);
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
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return shapes.get(state.getValue(FACE)).getOrDefault(state.getValue(FACING), Shapes.block());
    }

    @Override
    public VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return solid && state.getValue(FACE) != AttachFace.CEILING ? getShape(state, level, pos, ctx) : Shapes.empty();
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        Direction clicked = ctx.getClickedFace();
        Direction look = ctx.getHorizontalDirection();
        if (clicked == Direction.UP) {
            return hasFloor
                    ? defaultBlockState().setValue(FACE, AttachFace.FLOOR).setValue(FACING, look)
                    : defaultBlockState().setValue(FACE, AttachFace.WALL).setValue(FACING, look);
        }
        if (clicked == Direction.DOWN) {
            if (hasCeiling) return defaultBlockState().setValue(FACE, AttachFace.CEILING).setValue(FACING, look);
            return hasFloor
                    ? defaultBlockState().setValue(FACE, AttachFace.FLOOR).setValue(FACING, look)
                    : defaultBlockState().setValue(FACE, AttachFace.WALL).setValue(FACING, look);
        }
        Direction wallFacing = wallOpposite ? clicked.getOpposite() : clicked;
        return defaultBlockState().setValue(FACE, AttachFace.WALL).setValue(FACING, wallFacing);
    }

    @Override
    public void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACE, FACING, DecoBlock.FINE);
    }

    @Override
    public net.minecraft.world.InteractionResult useWithoutItem(BlockState state, net.minecraft.world.level.Level level,
            BlockPos pos, net.minecraft.world.entity.player.Player player, net.minecraft.world.phys.BlockHitResult hit) {
        // floor pots and hanging baskets fine-rotate; wall baskets stay flush with their wall
        if (state.getValue(FACE) != AttachFace.WALL) {
            net.minecraft.world.InteractionResult rot = DecoBlock.sneakRotate(state, level, pos, player);
            if (rot != null) return rot;
        }
        return CitUseCompat.super.useWithoutItem(state, level, pos, player, hit);
    }

    /** 1.20.1 has a single use(); {@link CitUseCompat} restores the 1.20.5 split semantics. */
    @Override
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player,
                                 InteractionHand hand, BlockHitResult hit) {
        return citUse(state, level, pos, player, hand, hit);
    }
}
