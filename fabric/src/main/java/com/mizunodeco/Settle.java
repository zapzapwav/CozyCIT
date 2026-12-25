package com.mizunodeco;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.CarpetBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Lets things stand on furniture that is lower than a full block, and on rugs. They live in the cell above, but
 * are drawn and hit where the tabletop really is. The shift is the block's model offset (what
 * jiggles vanilla flowers), so it needs no block states and follows when the table changes.
 * BlockStateBaseMixin hooks this up for every {@link Standing} block, flower pots and cakes.
 */
public final class Settle {
    /** A block that can stand on something; the states for which it does not (wall forms) say no. */
    public interface Standing {
        boolean stands(BlockState state);

        /** Stands on the floor, so with a rug or carpet under it, it comes down to the floor too. */
        default boolean floors(BlockState state) { return stands(state); }
    }

    /** Lower than this it is a rug, not a table. */
    private static final double RUG = 1 / 8.0;

    private static final Map<VoxelShape, Double> FLAT = new ConcurrentHashMap<>();

    /** How far the model is moved. */
    public static Vec3 offset(BlockState state, BlockGetter level, BlockPos pos) {
        if (level == null) return Vec3.ZERO;
        Block b = state.getBlock();
        if (b instanceof CushionBlock) return CushionBlock.settle(state, level, pos);
        if (covers(state)) {
            Vec3 lift = b instanceof ToppingBlock t ? t.lift(state, level, pos) : Vec3.ZERO;
            double sunk = sunk(state, level, pos);
            return sunk == 0 ? lift : lift.add(0, sunk, 0);
        }
        return drop(state, level, pos);
    }

    /** How far the hitbox is moved: the same, except for a cover, whose hitbox is its host's. */
    public static Vec3 shapeShift(BlockState state, BlockGetter level, BlockPos pos) {
        return level == null || covers(state) ? Vec3.ZERO : offset(state, level, pos);
    }

    /** Does it share its cell with the piece it lies on? */
    private static boolean covers(BlockState state) {
        return state.getBlock() instanceof ClothCoverBlock && !(state.getBlock() instanceof ToppingBlock t && !t.covers(state));
    }

    /** How far below its own cell a piece really stands (0 or negative), for anything placed by its position. */
    public static double sunk(BlockState state, BlockGetter level, BlockPos pos) {
        if (level == null || !settles(state.getBlock())) return 0;
        if (!covers(state)) return shapeShift(state, level, pos).y;
        BlockState host = ((ClothCoverBlock) state.getBlock()).covered(level, pos);
        return host == null ? 0 : sunk(host, level, pos);
    }

    private static Vec3 drop(BlockState state, BlockGetter level, BlockPos pos) {
        Block b = state.getBlock();
        if (b instanceof ShelfTopBlock) {          // the parts of a piece go where the piece goes
            BlockState shelf = level.getBlockState(pos.below());
            return shelf.getBlock() instanceof ShelfBlock ? drop(shelf, level, pos.below()) : Vec3.ZERO;
        }
        if (b instanceof WideFillerBlock) {
            WideFillerBlock.Master m = WideFillerBlock.master(level, pos, state);
            return m == null ? Vec3.ZERO : drop(m.state(), level, m.pos());
        }
        boolean table = !(b instanceof Standing s) || s.stands(state);
        if (!table && !((Standing) b).floors(state)) return Vec3.ZERO;
        double y = dropOnto(level, pos.below(), table);
        if (b instanceof DecoBlock d && d.footprint() != null) {        // held up by the highest thing under it
            for (int[] c : d.footprint().cells(state.getValue(DecoBlock.FACING)))
                if (c[1] == 0) y = Math.max(y, dropOnto(level, pos.offset(c[0], -1, c[2]), table));
            if (y == Double.NEGATIVE_INFINITY) y = 0;
        } else if (y == Double.NEGATIVE_INFINITY) y = 0;
        return y < -0.001 ? new Vec3(0, Math.max(-2, y), 0) : Vec3.ZERO;
    }

    /** How far something comes down onto this block; without end where there is nothing to stand on. */
    private static double dropOnto(BlockGetter level, BlockPos pos, boolean table) {
        BlockState host = level.getBlockState(pos);
        Block b = host.getBlock();
        if (b instanceof CarpetBlock) return -15 / 16.0;
        if (host.isAir()) return Double.NEGATIVE_INFINITY;
        if (!isOurs(b)) return 0;
        double top = surface(host, level, pos);
        double y = top < RUG || table && top < 0.999 ? top - 1 : 0;
        return y + sunk(host, level, pos);         // a pile on a low table
    }

    /** Is this something that only stands on a low table, not on the floor? */
    static boolean onTable(BlockState state, BlockGetter level, BlockPos pos) {
        if (!settles(state.getBlock()) || sunk(state, level, pos) == 0) return false;
        BlockState below = level.getBlockState(pos.below());
        double top = isOurs(below.getBlock()) ? surface(below, level, pos.below()) : 1;
        return top >= RUG && top < 0.999;
    }

    private static boolean isOurs(Block b) {
        return b instanceof DecoBlock || b instanceof WideFillerBlock || b instanceof ClothCoverBlock
                || b instanceof SofaBlock || b instanceof TableBlock || b instanceof MultiDecoBlock
                || b instanceof FurnitureWorkbenchBlock;
    }

    /** Height at which things stand on this block; 1 when there is no tabletop below that. */
    static double surface(BlockState host, BlockGetter level, BlockPos pos) {
        Seat seat = Seat.at(level, pos);
        if (seat != null) return Math.min(1, seat.top() / 16);
        Block b = host.getBlock();
        if (b instanceof CushionBlock) return 1;
        if (b instanceof ClothCoverBlock c) return c.top(host, level, pos);
        if (b instanceof WideFillerBlock) {
            WideFillerBlock.Master m = WideFillerBlock.master(level, pos, host);
            return m == null ? 1 : flat(m.shape());
        }
        if (b instanceof StorageBlock s && level.getBlockEntity(pos) instanceof StorageBlockEntity be && !be.getTopping().isAir())
            return toppedSurface(be, s.bodyShape(host));
        if (b instanceof DecoBlock d) return flat(d.bodyShape(host));
        return 1;
    }

    /** Top of what is there, tabletop or not. */
    public static double height(BlockState host, BlockGetter level, BlockPos pos) {
        double y = surface(host, level, pos);
        if (y < 1) return y;
        VoxelShape s = host.getShape(level, pos);
        return s.isEmpty() ? 1 : Math.min(1, s.max(Direction.Axis.Y) - sunk(host, level, pos));
    }

    private static double toppedSurface(StorageBlockEntity be, VoxelShape body) {
        return ToppingBlock.topOver(be.getTopping(), bodyHeight(body));
    }

    private static double bodyHeight(VoxelShape body) {
        double y = flat(body);
        return y < 1 || body.isEmpty() ? y : Math.min(1, body.max(Direction.Axis.Y));
    }

    /** Height of a piece of furniture without its topping, for drawing the topping. */
    public static double bodyHeight(BlockState state) {
        return state.getBlock() instanceof DecoBlock d ? bodyHeight(d.bodyShape(state)) : 1;
    }

    private static double flat(VoxelShape shape) { return FLAT.computeIfAbsent(shape, Settle::findFlat); }

    /** The highest level that covers half the cell, with nothing sticking out above it. */
    private static double findFlat(VoxelShape shape) {
        if (shape.isEmpty()) return 1;
        double top = shape.max(Direction.Axis.Y);
        if (top >= 1) return 1;
        boolean[] hit = new boolean[256];
        double[] best = {0};
        shape.forAllBoxes((x0, y0, z0, x1, y1, z1) -> {
            if (y1 < top - 1.5 / 16) return;
            boolean any = false;
            for (int x = 0; x < 16; x++)
                for (int z = 0; z < 16; z++)
                    if ((x + 0.5) / 16 > x0 && (x + 0.5) / 16 < x1 && (z + 0.5) / 16 > z0 && (z + 0.5) / 16 < z1)
                        any = hit[x * 16 + z] = true;
            if (any && (x1 - x0) * (z1 - z0) > 0.05) best[0] = Math.max(best[0], y1);
        });
        int n = 0;
        for (boolean h : hit) if (h) n++;
        return n >= 128 && best[0] > 0 ? best[0] : 1;
    }

    /**
     * The game only tests a block when the line of sight crosses its cell, so something lowered
     * into the cell below could be looked at but not hit. Returns such a block when it is the
     * nearest thing in sight, else null.
     */
    public static BlockHitResult pick(Entity viewer, double reach, float partialTick, HitResult found) {
        Level level = viewer.level();
        Vec3 from = viewer.getEyePosition(partialTick);
        Vec3 to = from.add(viewer.getViewVector(partialTick).scale(reach));
        double[] nearest = {found.getType() == HitResult.Type.MISS ? reach * reach : found.getLocation().distanceToSqr(from)};
        BlockHitResult[] best = {null};
        BlockGetter.<Object, Object>traverseBlocks(from, to, level, (c, cell) -> {
            for (int i = 1; i <= 2; i++) {         // a pile on a low table on a rug reaches two cells down
                BlockPos up = cell.above(i);
                BlockState s = level.getBlockState(up);
                if (!settles(s.getBlock()) || sunk(s, level, up) > (i == 1 ? -0.01 : -1.01)) continue;
                BlockHitResult h = s.getShape(level, up, CollisionContext.of(viewer)).clip(from, to, up);
                if (h == null || h.getLocation().distanceToSqr(from) >= nearest[0] - 1.0e-7) continue;
                nearest[0] = h.getLocation().distanceToSqr(from);
                best[0] = inCell(h);
            }
            return null;
        }, c -> null);
        if (best[0] == null && found instanceof BlockHitResult h && h.getType() == HitResult.Type.BLOCK
                && h.getLocation().y < h.getBlockPos().getY() && settles(level.getBlockState(h.getBlockPos()).getBlock()))
            return inCell(h);
        return best[0];
    }

    /** The server refuses a click that is not in the block's own cell. */
    private static BlockHitResult inCell(BlockHitResult h) {
        Vec3 at = h.getLocation();
        return new BlockHitResult(new Vec3(at.x, Math.max(at.y, h.getBlockPos().getY()), at.z),
                h.getDirection(), h.getBlockPos(), h.isInside());
    }

    /**
     * Where on a piece the player clicked, as if the piece stood in its own cell. A click on one that
     * came down was moved for the server (see {@link #inCell}), so there the line of sight is asked again.
     */
    static Vec3 clicked(Player player, BlockHitResult hit, BlockState state, Level level, BlockPos pos, VoxelShape shape) {
        double sunk = sunk(state, level, pos);
        if (sunk == 0) return hit.getLocation();
        Vec3 from = player.getEyePosition().subtract(0, sunk, 0);
        BlockHitResult h = shape.clip(from, from.add(player.getViewVector(1).scale(8)), pos);
        return h == null ? hit.getLocation() : h.getLocation();
    }

    /** Blocks whose model and hitbox this class moves. */
    public static boolean settles(Block b) {
        return b instanceof Standing || b instanceof ClothCoverBlock || b instanceof WideFillerBlock
                || b instanceof ShelfTopBlock || b instanceof net.minecraft.world.level.block.FlowerPotBlock
                || b instanceof net.minecraft.world.level.block.CakeBlock;
    }

    private Settle() {}
}
