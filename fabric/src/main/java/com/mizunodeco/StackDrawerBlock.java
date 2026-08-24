package com.mizunodeco;

import java.util.EnumMap;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Slab-style stacking half-drawer (heritage "stackstorage"): a {@link StorageBlock} whose upper
 * drawer always renders; right-clicking it with ANOTHER copy of the same block stacks the paired
 * lower drawer into the SAME cell (property "double", consumed like a vanilla slab). Breaking a
 * doubled drawer pops the second item back on top of the one the static loot table drops, so a
 * double breaks into 2 items total. Both halves share the base block's one 27-slot inventory,
 * still opened by empty hand / other items via {@link StorageBlock#useWithoutItem}.
 */
public class StackDrawerBlock extends StorageBlock {
    public static final BooleanProperty DOUBLE = BooleanProperty.create("double");

    private final EnumMap<Direction, VoxelShape> lowerShapes = new EnumMap<>(Direction.class);

    public StackDrawerBlock(Properties props, VoxelShape upperNorthShape, VoxelShape lowerNorthShape,
                            boolean solid, int mode, boolean sit) {
        super(props, upperNorthShape, solid, mode, sit);
        registerDefaultState(this.stateDefinition.any()
                .setValue(FACING, Direction.NORTH).setValue(DOUBLE, false));
        for (Direction d : Direction.Plane.HORIZONTAL) lowerShapes.put(d, rotate(lowerNorthShape, d));
    }

    /** Same box rotation DecoBlock applies to its north shape (kept private there). */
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
        VoxelShape upper = super.getShape(state, level, pos, ctx);
        if (!state.getValue(DOUBLE)) return upper;
        return Shapes.or(upper, lowerShapes.getOrDefault(state.getValue(FACING), Shapes.block()));
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                              Player player, InteractionHand hand, BlockHitResult hit) {
        if (!state.getValue(DOUBLE) && stack.is(this.asItem())) {
            if (!level.isClientSide) {
                level.setBlock(pos, state.setValue(DOUBLE, true), 3);
                if (!player.isCreative()) stack.shrink(1);
                level.playSound(null, pos, SoundEvents.WOOD_PLACE, SoundSource.BLOCKS, 0.9F, 1.0F);
            }
            return ItemInteractionResult.sidedSuccess(level.isClientSide);
        }
        // other items / empty hand: fall through so useWithoutItem still opens the inventory
        return super.useItemOn(stack, state, level, pos, player, hand, hit);
    }

    @Override
    public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        // the static loot table drops ONE drawer; the stacked second one pops back here
        // (survival only — creative destroys drop nothing, matching vanilla loot behaviour)
        if (!level.isClientSide && state.getValue(DOUBLE) && !player.isCreative()) {
            Block.popResource(level, pos, new ItemStack(this));
        }
        return super.playerWillDestroy(level, pos, state, player);
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(DOUBLE);
    }
}
