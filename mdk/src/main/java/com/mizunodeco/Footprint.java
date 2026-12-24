package com.mizunodeco;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.mizunodeco.runtime.ShapeUtil;

import net.minecraft.core.Direction;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * The cells a big piece fills besides the one it is placed in, with the hitbox of each. Every
 * extra cell holds an invisible {@link WideFillerBlock} that hands all interaction back to the
 * piece. Cells and boxes are given for FACING=north and turned here for the other three.
 */
public final class Footprint {
    private final int[][][] cells = new int[4][][];
    @SuppressWarnings("unchecked")
    private final Map<Integer, VoxelShape>[] solid = new Map[4], outline = new Map[4];

    /**
     * @param cells offsets {dx,dy,dz} of the extra cells
     * @param boxes model boxes in pixels, not clamped to the cell
     * @param open  see-through compartments that can be clicked but not bumped into
     */
    public Footprint(int[][] cells, List<float[]> boxes, List<float[]> open) {
        for (Direction f : Direction.Plane.HORIZONTAL) {
            int i = f.get2DDataValue();
            this.cells[i] = new int[cells.length][];
            solid[i] = new HashMap<>();
            outline[i] = new HashMap<>();
        }
        for (int n = 0; n < cells.length; n++) {
            int[] c = cells[n];
            VoxelShape s = union(ShapeUtil.cellBoxes(boxes, c[0], c[1], c[2]));
            VoxelShape o = Shapes.or(s, union(ShapeUtil.cellBoxes(open, c[0], c[1], c[2])));
            for (Direction f : Direction.Plane.HORIZONTAL) {
                int i = f.get2DDataValue();
                int[] t = turn(c, f);
                this.cells[i][n] = t;
                solid[i].put(key(t[0], t[1], t[2]), DecoBlock.rotate(s, f));
                outline[i].put(key(t[0], t[1], t[2]), DecoBlock.rotate(o, f));
            }
        }
    }

    private static int key(int dx, int dy, int dz) { return (dx + 8) << 8 | (dy + 8) << 4 | (dz + 8); }

    private static VoxelShape union(float[][] boxes) {
        VoxelShape s = Shapes.empty();
        for (float[] b : boxes)
            s = Shapes.or(s, Shapes.box(b[0] / 16, b[1] / 16, b[2] / 16, b[3] / 16, b[4] / 16, b[5] / 16));
        return s;
    }

    private static int[] turn(int[] c, Direction facing) {
        return switch (facing) {
            case EAST  -> new int[]{-c[2], c[1], c[0]};
            case SOUTH -> new int[]{-c[0], c[1], -c[2]};
            case WEST  -> new int[]{c[2], c[1], -c[0]};
            default    -> c;
        };
    }

    /** Offsets of the extra cells for a piece with this FACING. */
    public int[][] cells(Direction facing) { return cells[facing.get2DDataValue()]; }

    public boolean has(Direction facing, int dx, int dy, int dz) {
        return solid[facing.get2DDataValue()].containsKey(key(dx, dy, dz));
    }

    public VoxelShape shape(Direction facing, int dx, int dy, int dz) {
        return solid[facing.get2DDataValue()].getOrDefault(key(dx, dy, dz), Shapes.empty());
    }

    public VoxelShape outline(Direction facing, int dx, int dy, int dz) {
        return outline[facing.get2DDataValue()].getOrDefault(key(dx, dy, dz), Shapes.empty());
    }
}
