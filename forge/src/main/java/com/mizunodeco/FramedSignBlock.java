package com.mizunodeco;

import java.util.EnumMap;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Trade sign that accepts the iron bracket / iron frame items: right-click the sign with either
 * item to dress it up (multipart blockstate overlays the bracket/frame models on the board).
 * Breaking the sign pops the applied irons back off. Placement behaves like the old mode-1
 * DecoBlock (sign faces the player).
 */
public class FramedSignBlock extends HorizontalDirectionalBlock implements CitUseCompat {
    public static final BooleanProperty BRACKET = BooleanProperty.create("bracket");
    public static final BooleanProperty FRAMED = BooleanProperty.create("framed");

    private final EnumMap<Direction, VoxelShape> shapes = new EnumMap<>(Direction.class);

    public FramedSignBlock(Properties props, VoxelShape northShape) {
        super(props);
        registerDefaultState(this.stateDefinition.any()
                .setValue(FACING, Direction.NORTH).setValue(BRACKET, false).setValue(FRAMED, false));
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
    public VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return Shapes.empty();
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        // old mode-1 (flip) convention: the board faces the player
        return this.defaultBlockState().setValue(FACING, ctx.getHorizontalDirection().getOpposite());
    }

    @Override
    public InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                              Player player, InteractionHand hand, BlockHitResult hit) {
        Item held = stack.getItem();
        BooleanProperty target = null;
        if (ModBlocks.SIGN_BRACKET != null && held == ModBlocks.SIGN_BRACKET.get() && !state.getValue(BRACKET)) target = BRACKET;
        if (ModBlocks.SIGN_FRAME != null && held == ModBlocks.SIGN_FRAME.get() && !state.getValue(FRAMED)) target = FRAMED;
        if (target == null) return InteractionResult.PASS;
        if (!level.isClientSide) {
            level.setBlock(pos, state.setValue(target, true), 3);
            if (!player.isCreative()) stack.shrink(1);
            level.playSound(null, pos, SoundEvents.CHAIN_PLACE, SoundSource.BLOCKS, 0.8F, 1.0F);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    public void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean moved) {
        if (!state.is(newState.getBlock())) {
            if (ModBlocks.SIGN_BRACKET != null && state.getValue(BRACKET))
                Block.popResource(level, pos, new ItemStack(ModBlocks.SIGN_BRACKET.get()));
            if (ModBlocks.SIGN_FRAME != null && state.getValue(FRAMED))
                Block.popResource(level, pos, new ItemStack(ModBlocks.SIGN_FRAME.get()));
        }
        super.onRemove(state, level, pos, newState, moved);
    }

    @Override
    public void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, BRACKET, FRAMED);
    }

    /** 1.20.1 has a single use(); {@link CitUseCompat} restores the 1.20.5 split semantics. */
    @Override
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player,
                                 InteractionHand hand, BlockHitResult hit) {
        return citUse(state, level, pos, player, hand, hit);
    }
}
