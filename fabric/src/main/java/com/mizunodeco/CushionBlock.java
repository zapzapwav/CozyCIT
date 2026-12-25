package com.mizunodeco;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Pillows and plush toys. They live in the cell above whatever they lie on, but are drawn (and
 * hit) where they would really end up: down on the seat and against its backrest, on a bed, a
 * slab or a carpet. The shift is the block's model offset, the thing that jiggles vanilla
 * flowers, so it needs no block states and follows when the block below changes.
 */
public class CushionBlock extends DecoBlock {
    public CushionBlock(Properties props, VoxelShape northShape, boolean solid, int mode) {
        super(props, northShape, solid, mode, false);
    }

    public static boolean isCushion(ItemStack stack) {
        return stack.getItem() instanceof BlockItem bi && bi.getBlock() instanceof CushionBlock;
    }

    /** The model offset, see {@link Settle#offset}. */
    public static Vec3 settle(BlockState state, BlockGetter level, BlockPos pos) {
        if (level == null || !(state.getBlock() instanceof CushionBlock cb)) return Vec3.ZERO;
        BlockPos below = pos.below();
        Seat seat = Seat.at(level, below);
        if (seat == null) {
            BlockState host = level.getBlockState(below);
            double top = Settle.surface(host, level, below);
            if (top < 1) top += Settle.sunk(host, level, below);
            else {
                VoxelShape s = host.getCollisionShape(level, below);
                top = s.isEmpty() ? 1 : s.max(Direction.Axis.Y, 0.5, 0.5);
            }
            return top > -1 && top < 1 ? new Vec3(0, top - 1, 0) : Vec3.ZERO;
        }
        // lean on the backrest; without one lie in the middle of the seat
        Direction back = seat.front().getOpposite();
        VoxelShape own = cb.shapes.getOrDefault(state.getValue(FACING), Shapes.block());
        boolean positive = back.getAxisDirection() == Direction.AxisDirection.POSITIVE;
        double rear = positive ? own.max(back.getAxis()) - 0.5 : 0.5 - own.min(back.getAxis());
        double front = positive ? own.min(back.getAxis()) - 0.5 : 0.5 - own.max(back.getAxis());
        double slide = seat.back() == Seat.NO_BACK ? -(rear + front) / 2 : seat.back() / 16 - rear;
        slide = Math.max(-0.5, Math.min(0.5, slide));
        double x = back.getStepX() * slide, z = back.getStepZ() * slide;
        double a = Math.toRadians(22.5 * seat.fine());
        return new Vec3(x * Math.cos(a) - z * Math.sin(a), Math.min(0, seat.top() / 16 - 1) + Settle.sunk(level.getBlockState(below), level, below),
                x * Math.sin(a) + z * Math.cos(a));
    }

    @Override public boolean stands(BlockState state) { return true; }

    /** On a seat it looks the way the seat does. */
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        BlockState state = super.getStateForPlacement(ctx);
        Seat seat = Seat.at(ctx.getLevel(), ctx.getClickedPos().below());
        return seat == null || state == null ? state
                : state.setValue(FACING, facingForFront(seat.front())).setValue(FINE, seat.fine());
    }

    /** A cushion does not get in the way of sitting down. */
    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        InteractionResult rot = trySneakRotate(state, level, pos, player);
        if (rot != null) return rot;
        Seat seat = Seat.at(level, pos.below());
        return seat == null ? InteractionResult.PASS
                : sitDown(level, pos.below(), player, Math.min(0.55, Math.max(0.3, seat.top() / 16 - 0.15)));
    }

    /** Called when a seat goes away: what lay on it comes off as an item. */
    static void dropFrom(Level level, BlockPos pos) {
        if (!level.isClientSide && level.getBlockState(pos).getBlock() instanceof CushionBlock) level.destroyBlock(pos, true);
    }
}
