package com.mizunodeco;

import java.util.EnumMap;

import com.mojang.serialization.MapCodec;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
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
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** A vertically-stacked multi-block decoration (e.g. a folding screen). */
public class MultiDecoBlock extends HorizontalDirectionalBlock implements Settle.Standing {
    public static final IntegerProperty SEGMENT = IntegerProperty.create("segment", 0, 2);

    public static final MapCodec<MultiDecoBlock> CODEC =
            simpleCodec(p -> new MultiDecoBlock(p, 3));

    @Override
    protected MapCodec<? extends HorizontalDirectionalBlock> codec() { return CODEC; }

    private final int segments;
    private final EnumMap<Direction, VoxelShape> shapes = new EnumMap<>(Direction.class);

    public MultiDecoBlock(Properties props, int segments) {
        super(props);
        this.segments = segments;
        registerDefaultState(this.stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(SEGMENT, 0));
        VoxelShape base = Shapes.box(0, 0, 0.375, 1, 1, 0.625);
        for (Direction d : Direction.Plane.HORIZONTAL) shapes.put(d, rotate(base, d));
    }

    @Override public boolean stands(BlockState state) { return false; }

    @Override public boolean floors(BlockState state) { return true; }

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
        return out[0];
    }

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
        Level level = ctx.getLevel();
        BlockPos pos = ctx.getClickedPos();
        for (int k = 1; k < segments; k++) {
            if (!level.getBlockState(pos.above(k)).canBeReplaced()) return null;
        }
        return this.defaultBlockState()
                .setValue(FACING, ctx.getHorizontalDirection())
                .setValue(SEGMENT, 0);
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity placer, ItemStack stack) {
        for (int k = 1; k < segments; k++) {
            level.setBlock(pos.above(k), state.setValue(SEGMENT, k), 3);
        }
    }

    @Override
    public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        if (!level.isClientSide) {
            int seg = state.getValue(SEGMENT);
            BlockPos base = pos.below(seg);
            if (!player.isCreative()) {
                Block.popResource(level, base, new ItemStack(this));
            }
            for (int k = 0; k < segments; k++) {
                BlockPos p = base.above(k);
                if (p.equals(pos)) continue;
                BlockState bs = level.getBlockState(p);
                if (bs.is(this)) {
                    level.setBlock(p, Blocks.AIR.defaultBlockState(), 35);
                }
            }
        }
        return super.playerWillDestroy(level, pos, state, player);
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, SEGMENT);
    }
}
