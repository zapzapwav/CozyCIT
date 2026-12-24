package com.mizunodeco.runtime;

import java.util.ArrayList;
import java.util.List;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Voxel-shape helpers for the runtime converter. */
public final class ShapeUtil {

    private static final int CAP = 24;
    /** thinnest a hitbox slab may get (model units) — a paper-thin but still clickable panel */
    private static final float MIN_THICK = 0.5f;

    private ShapeUtil() {}

    /**
     * Union of the model's element boxes (clamped to the cell) so the hitbox follows the model
     * shape instead of a full cube; returns an empty list to fall back to the full block.
     * Zero-thickness planes (the erstwhile paper leaves are modelled as flat sheets) are fattened
     * to {@link #MIN_THICK} rather than dropped — dropping them left only the pinhead-sized tape
     * elements, so the block was effectively unclickable.
     * Over the cap the union is collapsed to the single enclosing box — detailed models (the
     * erstwhile drawers run to 81 elements) would otherwise cost far too much as a VoxelShape,
     * and the enclosing box is still much tighter than the full cube.
     * Port of generate_all.py:720-740 (elem_boxes, cap=24).
     */
    public static List<float[]> elemBoxes(JsonArray elements) {
        List<float[]> out = new ArrayList<>();
        if (elements == null) return out;
        for (JsonElement je : elements) {
            if (!je.isJsonObject()) continue;
            JsonObject e = je.getAsJsonObject();
            JsonArray fr = e.has("from") && e.get("from").isJsonArray() ? e.getAsJsonArray("from") : null;
            JsonArray to = e.has("to") && e.get("to").isJsonArray() ? e.getAsJsonArray("to") : null;
            if (fr == null || to == null || fr.size() < 3 || to.size() < 3) continue;
            // sorted((fr[i], to[i])), thin axes fattened, then clamped to 0..16
            float[] b = new float[6];
            for (int i = 0; i < 3; i++) {
                float lo = Math.min(fr.get(i).getAsFloat(), to.get(i).getAsFloat());
                float hi = Math.max(fr.get(i).getAsFloat(), to.get(i).getAsFloat());
                if (hi - lo < MIN_THICK) {   // zero-thickness planes (paper, decals) would make a
                    float c = (lo + hi) / 2; // degenerate, unclickable shape — give them substance
                    lo = c - MIN_THICK / 2;
                    hi = c + MIN_THICK / 2;
                }
                b[i] = clamp(lo);
                b[i + 3] = clamp(hi);
            }
            // nothing left after clamping == the element lies outside the cell — generate_all.py:661
            if (b[3] - b[0] < 0.05f || b[4] - b[1] < 0.05f || b[5] - b[2] < 0.05f) continue;
            out.add(b);
        }
        // "if not out: return None" — empty list == None here
        if (out.isEmpty()) return new ArrayList<>();
        if (out.size() > CAP) {
            float[] bb = out.get(0).clone();
            for (float[] b : out) {
                bb[0] = Math.min(bb[0], b[0]); bb[1] = Math.min(bb[1], b[1]); bb[2] = Math.min(bb[2], b[2]);
                bb[3] = Math.max(bb[3], b[3]); bb[4] = Math.max(bb[4], b[4]); bb[5] = Math.max(bb[5], b[5]);
            }
            List<float[]> one = new ArrayList<>();
            one.add(bb);
            return one;
        }
        return out;
    }

    /**
     * Element boxes WITHOUT the cell clamp — for the shelf-top filler shape, which needs the
     * model's true y 16..31 extent (the tall shelves overflow their cell on purpose).
     */
    public static List<float[]> elemBoxesRaw(JsonArray elements) {
        List<float[]> out = new ArrayList<>();
        if (elements == null) return out;
        for (JsonElement je : elements) {
            if (!je.isJsonObject()) continue;
            JsonObject e = je.getAsJsonObject();
            JsonArray fr = e.has("from") && e.get("from").isJsonArray() ? e.getAsJsonArray("from") : null;
            JsonArray to = e.has("to") && e.get("to").isJsonArray() ? e.getAsJsonArray("to") : null;
            if (fr == null || to == null || fr.size() < 3 || to.size() < 3) continue;
            float x0 = Math.min(fr.get(0).getAsFloat(), to.get(0).getAsFloat());
            float x1 = Math.max(fr.get(0).getAsFloat(), to.get(0).getAsFloat());
            float y0 = Math.min(fr.get(1).getAsFloat(), to.get(1).getAsFloat());
            float y1 = Math.max(fr.get(1).getAsFloat(), to.get(1).getAsFloat());
            float z0 = Math.min(fr.get(2).getAsFloat(), to.get(2).getAsFloat());
            float z1 = Math.max(fr.get(2).getAsFloat(), to.get(2).getAsFloat());
            if (x1 - x0 < 0.05f || y1 - y0 < 0.05f || z1 - z0 < 0.05f) continue;
            out.add(new float[]{x0, y0, z0, x1, y1, z1});
        }
        return out;
    }

    /**
     * The part of unclamped boxes that lies in the cell (cx,cy,cz), in that cell's own 0..16
     * space: the hitbox of one part of a multi-cell piece. Same fattening and cap as elemBoxes.
     */
    public static float[][] cellBoxes(List<float[]> raw, int cx, int cy, int cz) {
        float[] o = {cx * 16f, cy * 16f, cz * 16f};
        List<float[]> out = new ArrayList<>();
        next:
        for (float[] b : raw) {
            float[] c = new float[6];
            for (int i = 0; i < 3; i++) {
                float lo = b[i], hi = b[i + 3];
                if (hi - lo < MIN_THICK) { float m = (lo + hi) / 2; lo = m - MIN_THICK / 2; hi = m + MIN_THICK / 2; }
                c[i] = clamp(lo - o[i]);
                c[i + 3] = clamp(hi - o[i]);
                if (c[i + 3] - c[i] < 0.05f) continue next;
            }
            out.add(c);
        }
        if (out.size() > CAP) {
            float[] bb = out.get(0).clone();
            for (float[] b : out) for (int i = 0; i < 3; i++) {
                bb[i] = Math.min(bb[i], b[i]);
                bb[i + 3] = Math.max(bb[i + 3], b[i + 3]);
            }
            return new float[][]{bb};
        }
        return out.toArray(new float[0][]);
    }

    /** Every element's {x0,y0,z0,x1,y1,z1} as authored, flat sheets included, nothing clamped. */
    public static List<float[]> allBoxes(JsonArray elements) {
        List<float[]> out = new ArrayList<>();
        if (elements == null) return out;
        for (JsonElement je : elements) {
            JsonObject e = je.getAsJsonObject();
            JsonArray f = e.getAsJsonArray("from"), t = e.getAsJsonArray("to");
            if (f == null || t == null) continue;
            float[] b = new float[6];
            for (int i = 0; i < 3; i++) {
                b[i] = Math.min(f.get(i).getAsFloat(), t.get(i).getAsFloat());
                b[i + 3] = Math.max(f.get(i).getAsFloat(), t.get(i).getAsFloat());
            }
            out.add(b);
        }
        return out;
    }

    /** Boxes (0..16 model space) -> VoxelShape union; null/empty -> full cube. */
    public static VoxelShape union(List<float[]> boxes) {
        if (boxes == null || boxes.isEmpty()) return Shapes.block();
        VoxelShape shape = null;
        for (float[] b : boxes) {
            VoxelShape s = Shapes.box(b[0] / 16.0, b[1] / 16.0, b[2] / 16.0,
                                      b[3] / 16.0, b[4] / 16.0, b[5] / 16.0);
            shape = shape == null ? s : Shapes.or(shape, s);
        }
        return shape;
    }

    private static float clamp(float v) {
        return Math.max(0f, Math.min(16f, v));
    }
}
