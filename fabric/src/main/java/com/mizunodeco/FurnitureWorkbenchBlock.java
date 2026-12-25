package com.mizunodeco;

import com.mojang.serialization.MapCodec;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Opens the furniture workbench screen. */
public class FurnitureWorkbenchBlock extends HorizontalDirectionalBlock implements Settle.Standing {
    public static final MapCodec<FurnitureWorkbenchBlock> CODEC = simpleCodec(FurnitureWorkbenchBlock::new);
    private static final VoxelShape SHAPE = Shapes.or(Block.box(0, 11, 0, 16, 14, 16), Block.box(1, 0, 1, 15, 11, 15));

    @Override public boolean stands(BlockState state) { return false; }

    @Override public boolean floors(BlockState state) { return true; }

    public FurnitureWorkbenchBlock(Properties p) {
        super(p);
        registerDefaultState(stateDefinition.any().setValue(FACING, net.minecraft.core.Direction.NORTH));
    }

    @Override protected MapCodec<? extends HorizontalDirectionalBlock> codec() { return CODEC; }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(FACING); }
    @Override public BlockState getStateForPlacement(BlockPlaceContext c) {
        return defaultBlockState().setValue(FACING, c.getHorizontalDirection().getOpposite());
    }
    @Override protected VoxelShape getShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c) { return SHAPE; }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!level.isClientSide) {
            player.openMenu(new SimpleMenuProvider((id, inv, p) ->
                    new FurnitureWorkbenchMenu(id, inv, ContainerLevelAccess.create(level, pos)),
                    Component.translatable("block.mizunodeco.furniture_workbench")));
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
}
