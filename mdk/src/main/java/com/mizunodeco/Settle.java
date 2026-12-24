package com.mizunodeco;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Lets things stand on furniture that is lower than a full block. They live in the cell above, but
 * are drawn and hit where the tabletop really is. The shift is the block's model offset (what
 * jiggles vanilla flowers), so it needs no block states and follows when the table changes.
 * BlockStateBaseMixin hooks this up for every {@link Standing} block, flower pots and cakes.
 */
public final class Settle {
    /** A block that can stand on something; the states for which it does not (wall forms) say no. */
    public interface Standing {
        boolean stands(BlockState state);
    }

    private static final Map<VoxelShape, Double> FLAT = new ConcurrentHashMap<>();

    /** How far the model is moved. */
    public static Vec3 offset(BlockState state, BlockGetter level, BlockPos pos) {
        if (level == null) return Vec3.ZERO;
        Block b = state.getBlock();
        if (b instanceof CushionBlock) return CushionBlock.settle(state, level, pos);
        if (b instanceof ToppingBlock t && t.covers(state)) return t.lift(state, level, pos);
        return drop(state, level, pos);
    }

    /** How far the hitbox is moved: the same, except for a topping, whose hitbox is its host's. */
    public static Vec3 shapeShift(BlockState state, BlockGetter level, BlockPos pos) {
        return level == null || state.getBlock() instanceof ToppingBlock t && t.covers(state)
                ? Vec3.ZERO : offset(state, level, pos);
    }

    private static Vec3 drop(BlockState state, BlockGetter level, BlockPos pos) {
        if (state.getBlock() instanceof Standing st && !st.stands(state)) return Vec3.ZERO;
        BlockPos below = pos.below();
        BlockState host = level.getBlockState(below);
        if (!isOurs(host.getBlock())) return Vec3.ZERO;
        double y = surface(host, level, below) - 1;
        if (y > -0.001) y = 0;
        if (settles(host.getBlock()))      // a pile on a low table
            y += shapeShift(host, level, below).y;
        return y < -0.001 ? new Vec3(0, Math.max(-1.5, y), 0) : Vec3.ZERO;
    }

    private static boolean isOurs(Block b) {
        return b instanceof DecoBlock || b instanceof WideFillerBlock || b instanceof ClothCoverBlock
                || b instanceof SofaBlock;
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
        return s.isEmpty() ? 1 : Math.min(1, s.max(Direction.Axis.Y));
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
        if (top >= 1 || top < 1 / 8.0) return 1;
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
            BlockPos up = cell.above();
            BlockState s = level.getBlockState(up);
            if (!settles(s.getBlock())) return null;
            if (shapeShift(s, level, up).y > -0.01) return null;
            BlockHitResult h = s.getShape(level, up, CollisionContext.of(viewer)).clip(from, to, up);
            if (h == null || h.getLocation().distanceToSqr(from) >= nearest[0] - 1.0e-7) return null;
            nearest[0] = h.getLocation().distanceToSqr(from);
            Vec3 at = h.getLocation();       // the server wants the hit inside the block's own cell
            best[0] = new BlockHitResult(new Vec3(at.x, Math.max(at.y, up.getY()), at.z), h.getDirection(), up, false);
            return null;
        }, c -> null);
        return best[0];
    }

    /** Blocks whose model and hitbox this class moves. */
    public static boolean settles(Block b) {
        return b instanceof Standing || b instanceof net.minecraft.world.level.block.FlowerPotBlock
                || b instanceof net.minecraft.world.level.block.CakeBlock;
    }

    private Settle() {}
}
