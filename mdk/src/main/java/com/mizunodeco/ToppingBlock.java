package com.mizunodeco;

import java.util.EnumMap;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Doilies and countertops. Put on a block they move into its cell like a tablecloth
 * ({@link ClothCoverBlock}), so the cell above stays free; where that is impossible they lie in a
 * cell of their own.
 */
public class ToppingBlock extends ClothCoverBlock implements Settle.Standing {
    public enum Cover implements StringRepresentable {
        /** In a cell of its own. */ NONE,
        /** The plain model on top of the host. */ LAID,
        /** A countertop that is the top pixel of a full block. */ THIN,
        /** A countertop as thick as a trapdoor, for table legs. */ THICK;

        @Override public String getSerializedName() { return name().toLowerCase(java.util.Locale.ROOT); }
    }

    public static final EnumProperty<Cover> COVER = EnumProperty.create("cover", Cover.class);
    /** Keeps a doily clear of tops that are a tenth of a pixel higher than the block. */
    public static final double CLEAR = 0.0085;
    private static final VoxelShape THIN_SLAB = Shapes.box(0, 15 / 16.0, 0, 1, 1, 1);
    private static final VoxelShape THICK_SLAB = Shapes.box(0, 13 / 16.0, 0, 1, 1, 1);

    private final EnumMap<Direction, VoxelShape> shapes = new EnumMap<>(Direction.class);
    private final boolean counter;

    public ToppingBlock(Properties props, VoxelShape northShape, boolean counter) {
        super(props);
        this.counter = counter;
        for (Direction d : Direction.Plane.HORIZONTAL) shapes.put(d, DecoBlock.rotate(northShape, d));
        registerDefaultState(this.stateDefinition.any().setValue(FACING, Direction.NORTH)
                .setValue(DecoBlock.FINE, 0).setValue(COVER, Cover.NONE));
    }

    public boolean isCounter() { return counter; }

    /** Does it share the cell of the block below it? */
    public boolean covers(BlockState state) { return state.getValue(COVER) != Cover.NONE; }

    @Override public boolean stands(BlockState state) { return !covers(state); }

    /** The form it takes on this host, or null when it cannot go into its cell. */
    BlockState on(BlockState host, BlockGetter level, BlockPos pos, Direction look) {
        double h = Settle.height(host, level, pos);
        Cover c;
        if (!counter) c = h < 1 / 16.0 ? null : Cover.LAID;
        else if (h < 1 / 8.0) c = null;               // a rug: it goes on top as a block of its own
        else if (h >= 15.6 / 16) c = Cover.THIN;
        else if (host.getBlock() instanceof TableLegBlock || h >= 12.9 / 16) c = Cover.THICK;
        else c = Settle.surface(host, level, pos) < 1 ? Cover.LAID : null;
        return c == null ? null : defaultBlockState().setValue(FACING, look.getOpposite()).setValue(COVER, c);
    }

    /** Hitbox that a form adds to its host's. */
    static VoxelShape slab(BlockState topping) {
        return switch (topping.getValue(COVER)) {
            case THIN -> THIN_SLAB;
            case THICK -> THICK_SLAB;
            default -> Shapes.empty();
        };
    }

    private static VoxelShape slab(BlockState topping, BlockGetter level, BlockPos pos) {
        double sunk = Settle.sunk(topping, level, pos);
        return sunk == 0 ? slab(topping) : slab(topping).move(0, sunk, 0);
    }

    /** Height of the surface once this form lies on a host of the given height. */
    public static double topOver(BlockState topping, double host) {
        return switch (topping.getValue(COVER)) {
            case THIN, THICK -> 1;
            case LAID -> ((ToppingBlock) topping.getBlock()).counter ? Math.min(1, host + 1 / 16.0) : host;
            default -> 1;
        };
    }

    /** Where the model has to go in the host's cell. */
    Vec3 lift(BlockState state, BlockGetter level, BlockPos pos) {
        if (state.getValue(COVER) != Cover.LAID) return Vec3.ZERO;
        BlockState host = covered(level, pos);
        return host == null ? Vec3.ZERO : new Vec3(0, Settle.height(host, level, pos) + (counter ? 0 : CLEAR), 0);
    }

    @Override
    double top(BlockState state, BlockGetter level, BlockPos pos) {
        if (!covers(state)) return Math.min(1, Math.max(0, shapes.get(state.getValue(FACING)).max(Direction.Axis.Y)));
        BlockState host = covered(level, pos);
        return host == null ? 1 : topOver(state, Settle.height(host, level, pos));
    }

    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return covers(state) ? super.newBlockEntity(pos, state) : null;
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return covers(state) ? Shapes.or(super.getShape(state, level, pos, ctx), slab(state, level, pos))
                : shapes.getOrDefault(state.getValue(FACING), Shapes.block());
    }

    @Override
    protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return covers(state) ? Shapes.or(super.getCollisionShape(state, level, pos, ctx), slab(state, level, pos)) : Shapes.empty();
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        return defaultBlockState().setValue(FACING, ctx.getHorizontalDirection().getOpposite());
    }

    /** Sneak + empty hand turns the topping and leaves its host alone; a countertop stays square. */
    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        InteractionResult r = DecoBlock.sneakRotate(counter && covers(state) ? state.setValue(DecoBlock.FINE, 3) : state,
                level, pos, player);
        return r != null ? r : InteractionResult.PASS;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(COVER);
    }
}
