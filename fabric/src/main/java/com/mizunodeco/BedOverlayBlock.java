package com.mizunodeco;

import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Deco bed that drapes over a placed vanilla bed. When placed above a vanilla bed (BedDecoItem
 * retargets the placement to the cell above the bed's FOOT part), the facing snaps to the bed's
 * facing so the overlay always aligns with the bed underneath.
 *
 * <p>It also hosts the blanket layer. {@link #BLANKET} is 0 for none, else index+1 into
 * {@link ModBlocks#BLANKET_ITEMS}; a multipart blockstate draws that blanket's "_onbed" model on
 * top of the bed. The same class, registered with an empty model as
 * {@link ModBlocks#BLANKET_LAYER}, carries a blanket on a bare vanilla bed — so a blanket behaves
 * the same whether or not a deco frame is on the bed, and either can be added or removed first.
 */
public class BedOverlayBlock extends DecoBlock {
    /** 0 = no blanket; 1..16 = index+1 into ModBlocks.BLANKET_ITEMS. */
    public static final IntegerProperty BLANKET = IntegerProperty.create("blanket", 0, 16);

    /** True for the bare-bed carrier, which must vanish once its blanket is taken off. */
    private final boolean carrier;

    public BedOverlayBlock(Properties props, VoxelShape northShape, boolean solid) {
        this(props, northShape, solid, false);
    }

    public BedOverlayBlock(Properties props, VoxelShape northShape, boolean solid, boolean carrier) {
        super(props, northShape, solid, DecoBlock.BED, false);
        this.carrier = carrier;
        registerDefaultState(this.stateDefinition.any()
                .setValue(FACING, net.minecraft.core.Direction.NORTH)
                .setValue(FINE, 0)
                .setValue(BLANKET, 0));
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        BlockState below = ctx.getLevel().getBlockState(ctx.getClickedPos().below());
        BlockState placed = below.getBlock() instanceof BedBlock
                ? this.defaultBlockState().setValue(FACING, below.getValue(BedBlock.FACING))
                : super.getStateForPlacement(ctx);
        if (placed == null) return null;
        // putting a frame on an already-blanketed bed replaces the carrier: keep the blanket
        BlockState replacing = ctx.getLevel().getBlockState(ctx.getClickedPos());
        if (replacing.hasProperty(BLANKET) && replacing.getValue(BLANKET) > 0) {
            placed = placed.setValue(BLANKET, replacing.getValue(BLANKET));
        }
        return placed;
    }

    /**
     * Any removal that is not the frame taking the blanket over drops it, so a blanket is never
     * destroyed silently by something else being placed into the carrier's cell.
     */
    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean moved) {
        if (!state.is(newState.getBlock()) && !(newState.getBlock() instanceof BedOverlayBlock)) {
            popBlanket(level, pos, state);
        }
        super.onRemove(state, level, pos, newState, moved);
    }

    /** A blanket sits flat on the bed, so turning it in 22.5 degree steps would only skew it. */
    @Override
    protected boolean canFineRotate(BlockState state) { return false; }

    // ---- blanket layer ----------------------------------------------------------------------

    /** Puts blanket index+1 on the host at pos, returning the blanket it displaced (or empty). */
    public static void setBlanket(Level level, BlockPos pos, BlockState state, int index) {
        popBlanket(level, pos, state);
        level.setBlock(pos, state.setValue(BLANKET, index + 1), 3);
        level.playSound(null, pos, SoundEvents.WOOL_PLACE, SoundSource.BLOCKS, 0.8F, 1.0F);
    }

    private static void popBlanket(Level level, BlockPos pos, BlockState state) {
        if (!state.hasProperty(BLANKET)) return;
        int b = state.getValue(BLANKET);
        if (b > 0 && b <= ModBlocks.BLANKET_ITEMS.size()) {
            Block.popResource(level, pos, new ItemStack(ModBlocks.BLANKET_ITEMS.get(b - 1).get()));
        }
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                              Player player, InteractionHand hand, BlockHitResult hit) {
        int idx = ModBlocks.blanketIndex(stack);
        if (idx >= 0) {
            if (!level.isClientSide) {
                setBlanket(level, pos, state, idx);
                if (!player.isCreative()) stack.shrink(1);
            }
            return ItemInteractionResult.sidedSuccess(level.isClientSide);
        }
        return super.useItemOn(stack, state, level, pos, player, hand, hit);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (player.isShiftKeyDown() && state.getValue(BLANKET) > 0) {
            if (!level.isClientSide) {
                popBlanket(level, pos, state);
                // the carrier exists only to hold a blanket: take it off and it goes away
                level.setBlock(pos, carrier ? Blocks.AIR.defaultBlockState()
                                            : state.setValue(BLANKET, 0), 3);
                level.playSound(null, pos, SoundEvents.WOOL_BREAK, SoundSource.BLOCKS, 0.8F, 1.0F);
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
        return super.useWithoutItem(state, level, pos, player, hit);
    }

    @Override
    public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        if (!level.isClientSide) popBlanket(level, pos, state);
        return super.playerWillDestroy(level, pos, state, player);
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(BLANKET);
    }
}
