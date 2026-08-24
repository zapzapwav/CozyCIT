package com.mizunodeco;

import java.util.EnumMap;

import com.mojang.serialization.MapCodec;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Decorative item frame that mounts on any of the 6 faces (wall, floor, ceiling), like a vanilla
 * item frame: right-click to place an item, right-click again to rotate it, break to drop it.
 * FACING is the direction the front of the frame points. Kept identical to the NeoForge version so
 * the shared 6-variant blockstate JSON is valid on both loaders.
 */
public class FrameBlock extends Block implements EntityBlock {
    public static final DirectionProperty FACING = BlockStateProperties.FACING;
    public static final MapCodec<FrameBlock> CODEC = simpleCodec(FrameBlock::new);

    private final EnumMap<Direction, VoxelShape> shapes = new EnumMap<>(Direction.class);

    public FrameBlock(Properties props) {
        super(props);
        registerDefaultState(this.stateDefinition.any().setValue(FACING, Direction.NORTH));
        double a = 0.0625, b = 0.9375, t = 0.0625;  // thin panel hugging the mounted face
        shapes.put(Direction.NORTH, Shapes.box(a, a, 0.0, b, b, t));
        shapes.put(Direction.SOUTH, Shapes.box(a, a, 1.0 - t, b, b, 1.0));
        shapes.put(Direction.WEST,  Shapes.box(0.0, a, a, t, b, b));
        shapes.put(Direction.EAST,  Shapes.box(1.0 - t, a, a, 1.0, b, b));
        shapes.put(Direction.UP,    Shapes.box(a, 0.0, a, b, t, b));
        shapes.put(Direction.DOWN,  Shapes.box(a, 1.0 - t, a, b, 1.0, b));
    }

    @Override protected MapCodec<? extends Block> codec() { return CODEC; }

    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new FrameBlockEntity(pos, state); }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return shapes.getOrDefault(state.getValue(FACING), Shapes.block());
    }

    @Override
    protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return Shapes.empty();
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        Direction clicked = ctx.getClickedFace();
        // floor/ceiling placement follows the clicked face; walls keep facing the player
        Direction facing = clicked.getAxis().isVertical() ? clicked : ctx.getHorizontalDirection();
        return this.defaultBlockState().setValue(FACING, facing);
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                              Player player, InteractionHand hand, BlockHitResult hit) {
        if (level.getBlockEntity(pos) instanceof FrameBlockEntity fe && fe.getItem().isEmpty() && !stack.isEmpty()) {
            if (!level.isClientSide) {
                fe.setItem(stack.copyWithCount(1));
                if (!player.isCreative()) stack.shrink(1);
            }
            return ItemInteractionResult.sidedSuccess(level.isClientSide);
        }
        return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (level.getBlockEntity(pos) instanceof FrameBlockEntity fe && !fe.getItem().isEmpty()) {
            if (!level.isClientSide) fe.setRotation(fe.getRotation() + 1);
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
        return InteractionResult.PASS;
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean moved) {
        if (!state.is(newState.getBlock())) {
            if (level.getBlockEntity(pos) instanceof FrameBlockEntity fe && !fe.getItem().isEmpty()) {
                Block.popResource(level, pos, fe.getItem());
            }
            super.onRemove(state, level, pos, newState, moved);
        }
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
    }
}
