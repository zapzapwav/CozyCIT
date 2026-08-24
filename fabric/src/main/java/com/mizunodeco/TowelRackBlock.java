package com.mizunodeco;

import java.util.EnumMap;

import com.mojang.serialization.MapCodec;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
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

/** Towel rack: right-click with a towel to drape it, right-click again to take it back. */
public class TowelRackBlock extends HorizontalDirectionalBlock {
    public static final IntegerProperty TOWEL = IntegerProperty.create("towel", 0, 32);
    public static final MapCodec<TowelRackBlock> CODEC = simpleCodec(TowelRackBlock::new);

    private final EnumMap<Direction, VoxelShape> shapes = new EnumMap<>(Direction.class);

    public TowelRackBlock(Properties props) {
        super(props);
        registerDefaultState(this.stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(TOWEL, 0));
        VoxelShape base = Shapes.box(0.0, 0.85, 0.0, 1.0, 1.0, 0.2);
        for (Direction d : Direction.Plane.HORIZONTAL) shapes.put(d, rotate(base, d));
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
        return out[0];
    }

    @Override protected MapCodec<? extends HorizontalDirectionalBlock> codec() { return CODEC; }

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
        return this.defaultBlockState().setValue(FACING, ctx.getHorizontalDirection());
    }

    private static int towelIndex(String regName) {
        for (int i = 0; i < ModBlocks.TOWEL_NAMES.length; i++) {
            if (regName.equals(MizunoDeco.MODID + ":" + ModBlocks.TOWEL_NAMES[i])) return i;
        }
        return -1;
    }

    private static ItemStack towelStack(int value) {
        Block b = BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath(MizunoDeco.MODID, ModBlocks.TOWEL_NAMES[value - 1]));
        return new ItemStack(b);
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                              Player player, InteractionHand hand, BlockHitResult hit) {
        if (state.getValue(TOWEL) == 0 && stack.getItem() instanceof BlockItem bi) {
            int idx = towelIndex(BuiltInRegistries.BLOCK.getKey(bi.getBlock()).toString());
            if (idx >= 0) {
                if (!level.isClientSide) {
                    level.setBlock(pos, state.setValue(TOWEL, idx + 1), 3);
                    if (!player.isCreative()) stack.shrink(1);
                }
                return ItemInteractionResult.sidedSuccess(level.isClientSide);
            }
        }
        return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        int t = state.getValue(TOWEL);
        if (t > 0) {
            if (!level.isClientSide) {
                Block.popResource(level, pos, towelStack(t));
                level.setBlock(pos, state.setValue(TOWEL, 0), 3);
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
        return InteractionResult.PASS;
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean moved) {
        if (!state.is(newState.getBlock())) {
            int t = state.getValue(TOWEL);
            if (t > 0) Block.popResource(level, pos, towelStack(t));
            super.onRemove(state, level, pos, newState, moved);
        }
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, TOWEL);
    }
}
