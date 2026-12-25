package com.mizunodeco;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Table leg / trestle that accepts a vanilla wooden trapdoor as its tabletop: right-click the leg
 * with a trapdoor and it merges into the SAME cell as a 3px top slab (y 13..16), so the whole
 * table occupies one block and decorations can sit directly on it. Breaking the leg pops the
 * trapdoor back off. The tabletop texture follows the trapdoor wood used.
 */
public class TableLegBlock extends DecoBlock {
    public enum Top implements StringRepresentable {
        NONE, OAK, SPRUCE, BIRCH, JUNGLE, ACACIA, DARK_OAK, MANGROVE, CHERRY, BAMBOO, CRIMSON, WARPED;

        @Override public String getSerializedName() { return name().toLowerCase(java.util.Locale.ROOT); }
    }

    public static final EnumProperty<Top> TOP = EnumProperty.create("top", Top.class);
    private static final VoxelShape TOP_SLAB = Shapes.box(0, 13 / 16.0, 0, 1, 1, 1);
    /**
     * The leg's shapes with a top on them. Joining shapes is slow, and the game asks for them many
     * times per state while it starts, on Forge again whenever a server is joined.
     */
    private final java.util.Map<VoxelShape, VoxelShape> topped = new java.util.concurrent.ConcurrentHashMap<>();

    private VoxelShape topped(VoxelShape leg) { return topped.computeIfAbsent(leg, s -> Shapes.or(s, TOP_SLAB)); }

    public TableLegBlock(Properties props, VoxelShape northShape, boolean solid) {
        super(props, northShape, solid, 0, false);
        registerDefaultState(this.stateDefinition.any()
                .setValue(FACING, net.minecraft.core.Direction.NORTH).setValue(TOP, Top.NONE));
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        VoxelShape base = super.getShape(state, level, pos, ctx);
        return state.getValue(TOP) == Top.NONE ? base : topped(base);
    }

    @Override public boolean floors(BlockState state) { return true; }

    @Override
    VoxelShape bodyShape(BlockState state) {
        return state.getValue(TOP) == Top.NONE ? super.bodyShape(state) : TOP_SLAB;
    }

    @Override
    protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        VoxelShape base = super.getCollisionShape(state, level, pos, ctx);
        return state.getValue(TOP) == Top.NONE ? base : topped(base);
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                              Player player, InteractionHand hand, BlockHitResult hit) {
        if (state.getValue(TOP) == Top.NONE && stack.getItem() instanceof BlockItem bi
                && bi.getBlock() instanceof TrapDoorBlock) {
            String path = BuiltInRegistries.BLOCK.getKey(bi.getBlock()).getPath();
            if (path.endsWith("_trapdoor")) {
                String wood = path.substring(0, path.length() - "_trapdoor".length());
                for (Top t : Top.values()) {
                    if (t != Top.NONE && t.getSerializedName().equals(wood)) {
                        if (!level.isClientSide) {
                            level.setBlock(pos, state.setValue(TOP, t), 3);
                            if (!player.isCreative()) stack.shrink(1);
                            level.playSound(null, pos, SoundEvents.WOOD_PLACE, SoundSource.BLOCKS, 0.9F, 1.0F);
                        }
                        return ItemInteractionResult.sidedSuccess(level.isClientSide);
                    }
                }
            }
        }
        return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean moved) {
        if (!state.is(newState.getBlock())) {
            Top top = state.getValue(TOP);
            if (top != Top.NONE) {
                Block td = BuiltInRegistries.BLOCK.get(
                        ResourceLocation.withDefaultNamespace(top.getSerializedName() + "_trapdoor"));
                Block.popResource(level, pos, new ItemStack(td));
            }
        }
        super.onRemove(state, level, pos, newState, moved);
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(TOP);
    }
}
