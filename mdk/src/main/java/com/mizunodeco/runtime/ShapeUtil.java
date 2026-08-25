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

    private ShapeUtil() {}

    /**
     * Union of the model's element boxes (clamped to the cell) so the hitbox follows the model
     * shape instead of a full cube; returns an empty list to fall back to the full block.
     * Port of generate_all.py:650-664 (elem_boxes, cap=24).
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
            // sorted((fr[i], to[i])) then clamp to 0..16 — generate_all.py:657-660
            float x0 = Math.min(fr.get(0).getAsFloat(), to.get(0).getAsFloat());
            float x1 = Math.max(fr.get(0).getAsFloat(), to.get(0).getAsFloat());
            float y0 = Math.min(fr.get(1).getAsFloat(), to.get(1).getAsFloat());
            float y1 = Math.max(fr.get(1).getAsFloat(), to.get(1).getAsFloat());
            float z0 = Math.min(fr.get(2).getAsFloat(), to.get(2).getAsFloat());
            float z1 = Math.max(fr.get(2).getAsFloat(), to.get(2).getAsFloat());
            x0 = clamp(x0); x1 = clamp(x1);
            y0 = clamp(y0); y1 = clamp(y1);
            z0 = clamp(z0); z1 = clamp(z1);
            // drop paper-thin slivers — generate_all.py:661
            if (x1 - x0 < 0.05f || y1 - y0 < 0.05f || z1 - z0 < 0.05f) continue;
            out.add(new float[]{x0, y0, z0, x1, y1, z1});
        }
        // "if not out or len(out)>cap: return None" — generate_all.py:663; empty list == None here
        if (out.isEmpty() || out.size() > CAP) return new ArrayList<>();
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
