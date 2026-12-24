package com.mizunodeco;

import java.util.EnumMap;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;

/**
 * Lamp with two forms in ONE item (Mizuno's torch-family lamps): place on the ground -> floor
 * lamp (base model), on a wall -> wall-mounted lamp (_wall model). Right-click toggles the light
 * on/off (LIT). Register with Properties.lightLevel(s -> s.getValue(LampBlock.LIT) ? L : 0).
 *
 * FACING follows the old two-block conventions: floor form gets the player's horizontal look
 * direction, the wall form faces away from the wall (the horizontal clicked face).
 */
public class LampBlock extends Block implements CitUseCompat, Settle.Standing {
    public static final EnumProperty<AttachFace> FACE = BlockStateProperties.ATTACH_FACE;
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final BooleanProperty LIT = BlockStateProperties.LIT;

    private final EnumMap<AttachFace, EnumMap<Direction, VoxelShape>> shapes = new EnumMap<>(AttachFace.class);

    public LampBlock(Properties props, VoxelShape floorShape, VoxelShape wallShape) {
        super(props);
        registerDefaultState(this.stateDefinition.any()
                .setValue(FACE, AttachFace.FLOOR).setValue(FACING, Direction.NORTH).setValue(LIT, true));
        put(AttachFace.FLOOR, floorShape);
        put(AttachFace.WALL, wallShape);
        put(AttachFace.CEILING, floorShape);   // unused, but the property space includes it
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
        return Shapes.empty();
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        Direction clicked = ctx.getClickedFace();
        if (clicked.getAxis().isVertical()) {
            return defaultBlockState().setValue(FACE, AttachFace.FLOOR)
                    .setValue(FACING, ctx.getHorizontalDirection());
        }
        // torch-family wall models are authored facing INTO the wall (old mode-0 convention),
        // so the state facing points at the wall — opposite of the clicked face.
        return defaultBlockState().setValue(FACE, AttachFace.WALL).setValue(FACING, clicked.getOpposite());
    }

    @Override
    public InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        boolean lit = !state.getValue(LIT);
        level.setBlock(pos, state.setValue(LIT, lit), 3);
        level.playSound(null, pos,
                lit ? SoundEvents.FLINTANDSTEEL_USE : SoundEvents.CANDLE_EXTINGUISH,
                SoundSource.BLOCKS, 0.8F, lit ? 1.0F : 0.9F);
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    public void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACE, FACING, LIT);
    }

    /** 1.20.1 has a single use(); {@link CitUseCompat} restores the 1.20.5 split semantics. */
    @Override
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player,
                                 InteractionHand hand, BlockHitResult hit) {
        return citUse(state, level, pos, player, hand, hit);
    }
}
