package com.mizunodeco;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.EnumMap;

/**
 * A 2x1 wall picture (erstwhile mushroom charts) that accepts the pack's picture-frame items:
 * right-click the chart with any of the 11 frames to wrap it (frame=1..11 multipart overlays the
 * frame model on the picture), sneak + empty hand or breaking the chart pops the frame back off.
 * Same apply-item pattern as the mizuno trade-sign irons (FramedSignBlock), generalized to a
 * frame index because there are eleven variants instead of two.
 */
public class FramedChartBlock extends HorizontalDirectionalBlock implements CitUseCompat {
    /** 0 = bare chart; 1..11 = index+1 into ModBlocks.CHART_FRAME_ITEMS. */
    public static final IntegerProperty CHART_FRAME = IntegerProperty.create("frame", 0, 11);

    private final EnumMap<Direction, VoxelShape> shapes = new EnumMap<>(Direction.class);

    public FramedChartBlock(Properties props, VoxelShape northShape) {
        super(props);
        registerDefaultState(this.stateDefinition.any()
                .setValue(FACING, Direction.NORTH).setValue(CHART_FRAME, 0));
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
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return shapes.getOrDefault(state.getValue(FACING), Shapes.block());
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        return this.defaultBlockState().setValue(FACING, ctx.getHorizontalDirection().getOpposite());
    }

    private static void popFrame(Level level, BlockPos pos, BlockState state) {
        int f = state.getValue(CHART_FRAME);
        if (f > 0 && f <= ModBlocks.CHART_FRAME_ITEMS.size()) {
            Block.popResource(level, pos, new ItemStack(ModBlocks.CHART_FRAME_ITEMS.get(f - 1).get()));
        }
    }

    @Override
    public InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                              Player player, InteractionHand hand, BlockHitResult hit) {
        for (int i = 0; i < ModBlocks.CHART_FRAME_ITEMS.size(); i++) {
            if (stack.is(ModBlocks.CHART_FRAME_ITEMS.get(i).get())) {
                if (!level.isClientSide) {
                    popFrame(level, pos, state);
                    level.setBlock(pos, state.setValue(CHART_FRAME, i + 1), 3);
                    if (!player.isCreative()) stack.shrink(1);
                    level.playSound(null, pos, SoundEvents.ITEM_FRAME_ADD_ITEM, SoundSource.BLOCKS, 0.8F, 1.0F);
                }
                return InteractionResult.sidedSuccess(level.isClientSide);
            }
        }
        return CitUseCompat.super.useItemOn(stack, state, level, pos, player, hand, hit);
    }

    @Override
    public InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (player.isShiftKeyDown() && state.getValue(CHART_FRAME) > 0) {
            if (!level.isClientSide) {
                popFrame(level, pos, state);
                level.setBlock(pos, state.setValue(CHART_FRAME, 0), 3);
                level.playSound(null, pos, SoundEvents.ITEM_FRAME_REMOVE_ITEM, SoundSource.BLOCKS, 0.8F, 1.0F);
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
        return InteractionResult.PASS;
    }

    @Override
    public void playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        if (!level.isClientSide) popFrame(level, pos, state);
        super.playerWillDestroy(level, pos, state, player);
    }

    @Override
    public void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, CHART_FRAME);
    }

    /** 1.20.1 has a single use(); {@link CitUseCompat} restores the 1.20.5 split semantics. */
    @Override
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player,
                                 InteractionHand hand, BlockHitResult hit) {
        return citUse(state, level, pos, player, hand, hit);
    }
}
