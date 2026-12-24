package com.mizunodeco.runtime;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.LinkedHashMap;
import java.util.Map;

import javax.imageio.ImageIO;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;

/**
 * Pure JSON-model / geometry helpers for the runtime CIT converter. Every method is a faithful
 * port of the referenced function in generate_all.py (line numbers in the comments).
 */
public final class ModelOps {

    private ModelOps() {}

    // ---- numeric helpers -------------------------------------------------------------------

    /** Python round(v, 4) — banker's rounding (HALF_EVEN), like CPython. */
    public static double round4(double v) {
        return BigDecimal.valueOf(v).setScale(4, RoundingMode.HALF_EVEN).doubleValue();
    }

    /** Python round(v, 3). */
    public static double round3(double v) {
        return BigDecimal.valueOf(v).setScale(3, RoundingMode.HALF_EVEN).doubleValue();
    }

    /** get double at index i of a JSON array. */
    public static double gd(JsonArray a, int i) { return a.get(i).getAsDouble(); }

    /** set double at index i of a JSON array. */
    public static void sd(JsonArray a, int i, double v) { a.set(i, new JsonPrimitive(v)); }

    public static JsonArray arr(double... vs) {
        JsonArray a = new JsonArray();
        for (double v : vs) a.add(v);
        return a;
    }

    /** Face value {"texture":tex,"uv":[u0,v0,u1,v1]} (key order matches the Python dicts). */
    public static JsonObject face(String tex, double u0, double v0, double u1, double v1) {
        JsonObject f = new JsonObject();
        f.addProperty("texture", tex);
        f.add("uv", arr(u0, v0, u1, v1));
        return f;
    }

    /** String value of a JSON element, or null when not a string primitive. */
    public static String asStr(JsonElement e) {
        return (e != null && e.isJsonPrimitive() && e.getAsJsonPrimitive().isString())
                ? e.getAsString() : null;
    }

    // ---- text helpers ----------------------------------------------------------------------

    /** port of generate_all.py:69 sanitize_tex — lowercase, non [a-z0-9_.-] -> "_". */
    public static String sanitizeTex(String s) {
        return s.toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z0-9_.\\-]", "_");
    }

    /** port of generate_all.py:71-77 parse_props — simple key=value lines. */
    public static Map<String, String> parseProps(String text) {
        Map<String, String> d = new LinkedHashMap<>();
        for (String line : text.split("\r?\n", -1)) {
            line = line.strip();
            if (line.isEmpty() || line.startsWith("#") || !line.contains("=")) continue;
            int i = line.indexOf('=');
            d.put(line.substring(0, i).strip(), line.substring(i + 1).strip());
        }
        return d;
    }

    // ---- geometry passes -------------------------------------------------------------------

    /** port of generate_all.py:305-314 bounds_of — {minX,minY,minZ,maxX,maxY,maxZ}. */
    public static double[] boundsOf(JsonArray elements) {
        double[] a = {99, 99, 99};
        double[] b = {-99, -99, -99};
        boolean got = false;
        for (JsonElement je : elements) {
            JsonObject e = je.getAsJsonObject();
            JsonArray fr = e.has("from") ? e.getAsJsonArray("from") : null;
            JsonArray to = e.has("to") ? e.getAsJsonArray("to") : null;
            if (fr == null || to == null) continue;
            got = true;
            for (int i = 0; i < 3; i++) {
                a[i] = Math.min(a[i], Math.min(gd(fr, i), gd(to, i)));
                b[i] = Math.max(b[i], Math.max(gd(fr, i), gd(to, i)));
            }
        }
        if (!got) return new double[]{0, 0, 0, 16, 16, 16};
        return new double[]{a[0], a[1], a[2], b[0], b[1], b[2]};
    }

    /** generate_all.py FACE_ST: axis and sign of a face's texture run, {s axis, s sign, t axis, t sign}. */
    private static final Map<String, int[]> FACE_ST = Map.of(
            "up", new int[]{0, 1, 2, 1}, "down", new int[]{0, 1, 2, -1},
            "north", new int[]{0, -1, 1, -1}, "south", new int[]{0, 1, 1, -1},
            "west", new int[]{2, 1, 1, -1}, "east", new int[]{2, -1, 1, -1});

    /** port of generate_all.py crop_element: cut to lo..hi along one axis, cropping the texture. */
    public static void cropElement(JsonObject e, int axis, double lo, double hi) {
        JsonArray from = e.getAsJsonArray("from"), to = e.getAsJsonArray("to");
        double f = gd(from, axis), t = gd(to, axis);
        double a = (lo - f) / (t - f), b = (hi - f) / (t - f);
        for (Map.Entry<String, JsonElement> en : e.getAsJsonObject("faces").entrySet()) {
            JsonObject fc = en.getValue().getAsJsonObject();
            int[] run = FACE_ST.get(en.getKey());
            if (run == null || !fc.has("uv")) continue;
            int rot = fc.has("rotation") ? fc.get("rotation").getAsInt() : 0;
            JsonArray uv = fc.getAsJsonArray("uv");
            for (int st = 0; st < 2; st++) {
                if (run[st * 2] != axis) continue;
                boolean fwd = run[st * 2 + 1] > 0;
                double p = fwd ? a : 1 - b, q = fwd ? b : 1 - a;
                int i = rot % 180 == 0 ? st : 1 - st;
                if (rot == 180 || (rot == 90 && st == 0) || (rot == 270 && st == 1)) {
                    double o = p; p = 1 - q; q = 1 - o;
                }
                double u0 = gd(uv, i), u1 = gd(uv, i + 2);
                sd(uv, i, round4(u0 + (u1 - u0) * p));
                sd(uv, i + 2, round4(u0 + (u1 - u0) * q));
            }
        }
        sd(from, axis, lo);
        sd(to, axis, hi);
    }

    /** port of generate_all.py scale_elements — scales from/to and rotation.origin about the cell's floor centre. */
    public static void scaleElements(JsonArray elements, double[] s) {
        for (JsonElement je : elements) {
            JsonObject e = je.getAsJsonObject();
            for (String k : new String[]{"from", "to"}) {
                if (e.has(k)) e.add(k, scaled(e.getAsJsonArray(k), s));
            }
            JsonObject r = e.has("rotation") ? e.getAsJsonObject("rotation") : null;
            if (r != null && r.has("origin")) r.add("origin", scaled(r.getAsJsonArray("origin"), s));
        }
    }

    private static JsonArray scaled(JsonArray p, double[] s) {
        return arr(round4((gd(p, 0) - 8) * s[0] + 8), round4(gd(p, 1) * s[1]), round4((gd(p, 2) - 8) * s[2] + 8));
    }

    /** port of generate_all.py tilt_elements — leans a straight piece as a whole about the X axis. */
    public static void tiltElements(JsonArray elements, double angle) {
        for (JsonElement je : elements) {
            JsonObject r = new JsonObject();
            r.addProperty("angle", angle);
            r.addProperty("axis", "x");
            r.add("origin", arr(8, 8, 8));
            je.getAsJsonObject().add("rotation", r);
        }
    }

    /** port of generate_all.py:316-321 shift_elements — shifts from/to AND rotation.origin (no rounding). */
    public static void shiftElements(JsonArray elements, double dx, double dy, double dz) {
        for (JsonElement je : elements) {
            JsonObject e = je.getAsJsonObject();
            for (String k : new String[]{"from", "to"}) {
                if (!e.has(k)) continue;
                JsonArray p = e.getAsJsonArray(k);
                e.add(k, arr(gd(p, 0) + dx, gd(p, 1) + dy, gd(p, 2) + dz));
            }
            JsonObject r = e.has("rotation") ? e.getAsJsonObject("rotation") : null;
            if (r != null && r.has("origin")) {
                JsonArray o = r.getAsJsonArray("origin");
                r.add("origin", arr(gd(o, 0) + dx, gd(o, 1) + dy, gd(o, 2) + dz));
            }
        }
    }

    /** port of generate_all.py:419-436 rotate_x90 — (x,y,z) -> (x, 16-z, y); faces up->south->down->north->up. */
    public static void rotateX90(JsonArray elements) {
        for (JsonElement je : elements) {
            JsonObject e = je.getAsJsonObject();
            if (e.has("from") && e.has("to")) {
                JsonArray fr = e.getAsJsonArray("from"), to = e.getAsJsonArray("to");
                double x0 = gd(fr, 0), y0 = gd(fr, 1), z0 = gd(fr, 2);
                double x1 = gd(to, 0), y1 = gd(to, 1), z1 = gd(to, 2);
                e.add("from", arr(x0, 16 - z1, y0));
                e.add("to", arr(x1, 16 - z0, y1));
            }
            if (e.has("faces")) e.add("faces", remapFaces(e.getAsJsonObject("faces"),
                    Map.of("up", "south", "south", "down", "down", "north", "north", "up")));
            JsonObject r = e.has("rotation") ? e.getAsJsonObject("rotation") : null;
            if (r != null) {
                if (r.has("origin")) {
                    JsonArray o = r.getAsJsonArray("origin");
                    r.add("origin", arr(gd(o, 0), 16 - gd(o, 2), gd(o, 1)));
                }
                String ax = asStr(r.get("axis"));
                if ("y".equals(ax)) r.addProperty("axis", "z");
                else if ("z".equals(ax)) {
                    r.addProperty("axis", "y");
                    r.addProperty("angle", -(r.has("angle") ? r.get("angle").getAsDouble() : 0.0));
                }
            }
        }
    }

    /**
     * port of generate_all.py:388-403 rotate_y_180 — (x,y,z) -> (16-x, y, 16-z); faces n<->s,
     * e<->w. Safe for any rotation axis (x/z rotation angles negate, y unchanged).
     */
    public static void rotateY180(JsonArray elements) {
        Map<String, String> rm = Map.of("north", "south", "south", "north",
                "east", "west", "west", "east");
        for (JsonElement je : elements) {
            JsonObject e = je.getAsJsonObject();
            if (e.has("from") && e.has("to")) {
                JsonArray fr = e.getAsJsonArray("from"), to = e.getAsJsonArray("to");
                double x0 = gd(fr, 0), y0 = gd(fr, 1), z0 = gd(fr, 2);
                double x1 = gd(to, 0), y1 = gd(to, 1), z1 = gd(to, 2);
                e.add("from", arr(16 - x1, y0, 16 - z1));
                e.add("to", arr(16 - x0, y1, 16 - z0));
            }
            if (e.has("faces")) e.add("faces", remapFaces(e.getAsJsonObject("faces"), rm));
            JsonObject r = e.has("rotation") ? e.getAsJsonObject("rotation") : null;
            if (r != null) {
                if (r.has("origin")) {
                    JsonArray o = r.getAsJsonArray("origin");
                    r.add("origin", arr(16 - gd(o, 0), gd(o, 1), 16 - gd(o, 2)));
                }
                String ax = asStr(r.get("axis"));
                if ("x".equals(ax) || "z".equals(ax)) {
                    r.addProperty("angle", -(r.has("angle") ? r.get("angle").getAsDouble() : 0.0));
                }
            }
        }
    }

    /**
     * port of generate_all.py:405-423 rotate_x90_up — rotate -90 about X: (x,y,z) -> (x, z, 16-y)
     * (stands a hanging model upright, mount on top); faces up->north->down->south->up.
     */
    public static void rotateX90Up(JsonArray elements) {
        Map<String, String> fm = Map.of("up", "north", "north", "down",
                "down", "south", "south", "up");
        for (JsonElement je : elements) {
            JsonObject e = je.getAsJsonObject();
            if (e.has("from") && e.has("to")) {
                JsonArray fr = e.getAsJsonArray("from"), to = e.getAsJsonArray("to");
                double x0 = gd(fr, 0), y0 = gd(fr, 1), z0 = gd(fr, 2);
                double x1 = gd(to, 0), y1 = gd(to, 1), z1 = gd(to, 2);
                e.add("from", arr(x0, z0, 16 - y1));
                e.add("to", arr(x1, z1, 16 - y0));
            }
            if (e.has("faces")) e.add("faces", remapFaces(e.getAsJsonObject("faces"), fm));
            JsonObject r = e.has("rotation") ? e.getAsJsonObject("rotation") : null;
            if (r != null) {
                if (r.has("origin")) {
                    JsonArray o = r.getAsJsonArray("origin");
                    r.add("origin", arr(gd(o, 0), gd(o, 2), 16 - gd(o, 1)));
                }
                String ax = asStr(r.get("axis"));
                if ("y".equals(ax)) {
                    r.addProperty("axis", "z");
                    r.addProperty("angle", -(r.has("angle") ? r.get("angle").getAsDouble() : 0.0));
                } else if ("z".equals(ax)) {
                    r.addProperty("axis", "y");
                }
            }
        }
    }

    /**
     * port of generate_all.py:449-480 split_segments — split a re-anchored (bottom at y=0) model
     * into N vertical 16px segments. Only valid when all element rotations are about the Y axis
     * (Y unaffected). Per band: x/z untouched, y clamped to the band and translated to 0..16,
     * rotation origins y-translated; "up" faces only survive in the band containing the element
     * top, "down" only in the band containing the bottom, side faces get their uv v-range sliced
     * proportionally. NO rounding (the Python does none here).
     */
    public static JsonArray[] splitSegments(JsonArray elements, int n) {
        JsonArray[] segs = new JsonArray[n];
        for (int i = 0; i < n; i++) segs[i] = new JsonArray();
        for (JsonElement je : elements) {
            JsonObject e = je.getAsJsonObject();
            JsonArray fr = e.getAsJsonArray("from"), to = e.getAsJsonArray("to");
            double ey0 = Math.min(gd(fr, 1), gd(to, 1));      // :452
            double ey1 = Math.max(gd(fr, 1), gd(to, 1));
            for (int k = 0; k < n; k++) {
                double lo = 16.0 * k, hi = lo + 16.0;         // :454
                double ylo = Math.max(ey0, lo), yhi = Math.min(ey1, hi);
                if (yhi - ylo <= 0.01) continue;              // :456
                JsonObject ne = e.deepCopy();
                ne.add("from", arr(gd(fr, 0), ylo - lo, gd(fr, 2)));   // :458 (x/z from ORIGINAL from/to)
                ne.add("to", arr(gd(to, 0), yhi - lo, gd(to, 2)));
                JsonObject r = ne.has("rotation") && ne.get("rotation").isJsonObject()
                        ? ne.getAsJsonObject("rotation") : null;
                if (r != null && r.has("origin")) {                    // :460-462
                    JsonArray o = r.getAsJsonArray("origin");
                    r.add("origin", arr(gd(o, 0), gd(o, 1) - lo, gd(o, 2)));
                }
                JsonObject nf = new JsonObject();                      // :463-477
                JsonObject fcs = e.has("faces") && e.get("faces").isJsonObject()
                        ? e.getAsJsonObject("faces") : new JsonObject();
                for (Map.Entry<String, JsonElement> fe : fcs.entrySet()) {
                    String fk = fe.getKey();
                    if (fk.equals("up")) {                             // :465-467 — element top in band
                        if (lo - 0.01 <= ey1 && ey1 <= hi + 0.01) nf.add("up", fe.getValue().deepCopy());
                        continue;
                    }
                    if (fk.equals("down")) {                           // :468-470 — element bottom in band
                        if (lo - 0.01 <= ey0 && ey0 <= hi + 0.01) nf.add("down", fe.getValue().deepCopy());
                        continue;
                    }
                    JsonElement fv2e = fe.getValue().deepCopy();       // :471
                    JsonObject fv = fe.getValue().isJsonObject() ? fe.getValue().getAsJsonObject() : null;
                    JsonArray uv = fv != null && fv.has("uv") && fv.get("uv").isJsonArray()
                            ? fv.getAsJsonArray("uv") : null;
                    if (uv != null && uv.size() == 4 && (ey1 - ey0) > 0.001) {   // :472-476
                        double u0 = gd(uv, 0), v0 = gd(uv, 1), u1 = gd(uv, 2), v1 = gd(uv, 3);
                        double ftop = (ey1 - yhi) / (ey1 - ey0);
                        double fbot = (ey1 - ylo) / (ey1 - ey0);
                        fv2e.getAsJsonObject().add("uv",
                                arr(u0, v0 + (v1 - v0) * ftop, u1, v0 + (v1 - v0) * fbot));
                    }
                    nf.add(fk, fv2e);
                }
                ne.add("faces", nf);                                   // :478 (kept even when empty)
                segs[k].add(ne);
            }
        }
        return segs;
    }

    /** Rebuild a faces object with keys remapped (unmapped keys keep their name, order preserved). */
    public static JsonObject remapFaces(JsonObject faces, Map<String, String> map) {
        JsonObject nf = new JsonObject();
        for (Map.Entry<String, JsonElement> en : faces.entrySet()) {
            nf.add(map.getOrDefault(en.getKey(), en.getKey()), en.getValue());
        }
        return nf;
    }

    /** port of generate_all.py:148-167 _mirror_x — full-model x mirror (deep copy). */
    public static JsonObject mirrorX(JsonObject model) {
        JsonObject m = model.deepCopy();
        if (!m.has("elements")) return m;
        for (JsonElement je : m.getAsJsonArray("elements")) {
            JsonObject e = je.getAsJsonObject();
            JsonArray fr = e.getAsJsonArray("from"), to = e.getAsJsonArray("to");
            double x0 = gd(fr, 0), x1 = gd(to, 0);
            sd(fr, 0, round4(16 - x1));
            sd(to, 0, round4(16 - x0));
            if (e.has("rotation")) {
                JsonObject r = e.getAsJsonObject("rotation");
                if (r.has("origin")) {
                    JsonArray o = r.getAsJsonArray("origin");
                    sd(o, 0, round4(16 - gd(o, 0)));
                }
                String ax = asStr(r.get("axis"));
                if ("y".equals(ax) || "z".equals(ax)) {
                    r.addProperty("angle", -(r.has("angle") ? r.get("angle").getAsDouble() : 0.0));
                }
            }
            if (e.has("faces")) {
                JsonObject nf = remapFaces(e.getAsJsonObject("faces"),
                        Map.of("east", "west", "west", "east"));
                for (String k : new String[]{"north", "south", "up", "down"}) {
                    if (nf.has(k)) {
                        JsonObject fv = nf.getAsJsonObject(k);
                        if (fv.has("uv")) {
                            JsonArray uv = fv.getAsJsonArray("uv");
                            fv.add("uv", arr(gd(uv, 2), gd(uv, 1), gd(uv, 0), gd(uv, 3)));
                        }
                    }
                }
                e.add("faces", nf);
            }
        }
        return m;
    }

    /**
     * port of generate_all.py _rot_y (the "maeflowers TP roll holder 2" pass, :1667-1684) —
     * rotate a whole model ±90° about Y (deep copy). cw=true: (x,z) -&gt; (16-z, x), faces
     * n-&gt;e-&gt;s-&gt;w-&gt;n; cw=false: (x,z) -&gt; (z, 16-x), faces n-&gt;w-&gt;s-&gt;e-&gt;n.
     * Rotation origins follow the same coordinate mapping; an x-axis element rotation becomes z
     * (angle negated when ccw), a z-axis one becomes x (angle negated when cw); y rotations are
     * untouched. x/z coordinates round4'd like the Python, y values kept as-is; "display" stripped.
     */
    public static JsonObject rotY90(JsonObject model, boolean cw) {
        JsonObject m = model.deepCopy();
        Map<String, String> fm = cw
                ? Map.of("north", "east", "east", "south", "south", "west", "west", "north",
                         "up", "up", "down", "down")
                : Map.of("north", "west", "west", "south", "south", "east", "east", "north",
                         "up", "up", "down", "down");
        if (m.has("elements")) {
            for (JsonElement je : m.getAsJsonArray("elements")) {
                JsonObject e = je.getAsJsonObject();
                JsonArray fr = e.getAsJsonArray("from"), to = e.getAsJsonArray("to");
                double x0 = gd(fr, 0), y0 = gd(fr, 1), z0 = gd(fr, 2);
                double x1 = gd(to, 0), y1 = gd(to, 1), z1 = gd(to, 2);
                if (cw) {
                    e.add("from", arr(round4(16 - z1), y0, round4(x0)));
                    e.add("to", arr(round4(16 - z0), y1, round4(x1)));
                } else {
                    e.add("from", arr(round4(z0), y0, round4(16 - x1)));
                    e.add("to", arr(round4(z1), y1, round4(16 - x0)));
                }
                if (e.has("rotation")) {
                    JsonObject r = e.getAsJsonObject("rotation");
                    double ox = 8, oy = 8, oz = 8;
                    if (r.has("origin")) {
                        JsonArray o = r.getAsJsonArray("origin");
                        ox = gd(o, 0); oy = gd(o, 1); oz = gd(o, 2);
                    }
                    r.add("origin", cw ? arr(round4(16 - oz), oy, round4(ox))
                                       : arr(round4(oz), oy, round4(16 - ox)));
                    String ax = asStr(r.get("axis"));
                    double angle = r.has("angle") ? r.get("angle").getAsDouble() : 0.0;
                    if ("x".equals(ax)) {
                        r.addProperty("axis", "z");
                        r.addProperty("angle", cw ? angle : -angle);
                    } else if ("z".equals(ax)) {
                        r.addProperty("axis", "x");
                        r.addProperty("angle", cw ? -angle : angle);
                    }
                }
                if (e.has("faces")) e.add("faces", remapFaces(e.getAsJsonObject("faces"), fm));
            }
        }
        m.remove("display");
        return m;
    }

    // ---- synthetic sprite geometry ---------------------------------------------------------

    /** port of generate_all.py:477-479 FLAT_PANEL — 2D panel, front+back faces only. */
    public static JsonArray flatPanel(String tk) {
        JsonObject el = new JsonObject();
        el.add("from", arr(0, 0, 0));
        el.add("to", arr(16, 16, 0.25));
        JsonObject faces = new JsonObject();
        // Python order: uv then texture
        JsonObject south = new JsonObject();
        south.add("uv", arr(0, 0, 16, 16)); south.addProperty("texture", "#" + tk);
        JsonObject north = new JsonObject();
        north.add("uv", arr(16, 0, 0, 16)); north.addProperty("texture", "#" + tk);
        faces.add("south", south);
        faces.add("north", north);
        el.add("faces", faces);
        JsonArray out = new JsonArray();
        out.add(el);
        return out;
    }

    /** port of generate_all.py:1011-1015 — thin flat panel fallback when PNG decoding fails. */
    public static JsonArray fallbackPanel() {
        JsonObject el = new JsonObject();
        el.add("from", arr(0, 0, 0));
        el.add("to", arr(16, 16, 1));
        JsonObject faces = new JsonObject();
        faces.add("north", uvFace("#0", 16, 0, 0, 16));
        faces.add("south", uvFace("#0", 0, 0, 16, 16));
        faces.add("east", uvFace("#0", 0, 0, 1, 16));
        faces.add("west", uvFace("#0", 15, 0, 16, 16));
        faces.add("up", uvFace("#0", 0, 0, 16, 1));
        faces.add("down", uvFace("#0", 0, 15, 16, 16));
        el.add("faces", faces);
        JsonArray out = new JsonArray();
        out.add(el);
        return out;
    }

    /** Face value {"texture":tex,"uv":[...]}, texture first — matches the fallback panel dicts. */
    private static JsonObject uvFace(String tex, double u0, double v0, double u1, double v1) {
        JsonObject f = new JsonObject();
        f.addProperty("texture", tex);
        f.add("uv", arr(u0, v0, u1, v1));
        return f;
    }

    /**
     * port of generate_all.py:676-703 extrude_sprite — per-pixel extruded geometry flush at the
     * wall (z 0..depth), merged into per-row runs of opaque pixels; hard cap ~200 elements.
     */
    public static JsonArray extrudeSprite(BufferedImage im, double depth) {
        int w = im.getWidth(), h = im.getHeight();
        if (w < 1 || h < 1) return null;
        double sx = 16.0 / w, sy = 16.0 / h;
        JsonArray elems = new JsonArray();
        for (int row = 0; row < h; row++) {
            int x = 0;
            while (x < w) {
                if (alpha(im, x, row) <= 0) { x++; continue; }
                int x0 = x;
                while (x < w && alpha(im, x, row) > 0) x++;
                int x1 = x; // exclusive
                double u0 = x0 * sx, u1 = x1 * sx, v0 = row * sy, v1 = (row + 1) * sy;
                double fy0 = (h - 1 - row) * sy, fy1 = (h - row) * sy;
                JsonObject el = new JsonObject();
                el.add("from", arr(u0, fy0, 0.0));
                el.add("to", arr(u1, fy1, depth));
                JsonObject faces = new JsonObject();
                faces.add("south", face("#0", u0, v0, u1, v1));
                faces.add("north", face("#0", u1, v0, u0, v1));
                faces.add("up", face("#0", u0, v0, u1, v1));
                faces.add("down", face("#0", u0, v0, u1, v1));
                faces.add("west", face("#0", u0, v0, Math.min(16.0, u0 + sx), v1));
                faces.add("east", face("#0", Math.max(0.0, u1 - sx), v0, u1, v1));
                el.add("faces", faces);
                elems.add(el);
                if (elems.size() > 200) return elems;
            }
        }
        return elems.size() == 0 ? null : elems;
    }

    private static int alpha(BufferedImage im, int x, int y) {
        return (im.getRGB(x, y) >>> 24) & 0xFF;
    }

    // ---- PNG helpers -----------------------------------------------------------------------

    /** Decode PNG bytes; null on failure (mirrors the Python try/except around Image.open). */
    public static BufferedImage readPng(byte[] bytes) {
        if (bytes == null) return null;
        try {
            return ImageIO.read(new ByteArrayInputStream(bytes));
        } catch (Exception e) {
            return null;
        }
    }

    /** port of generate_all.py:573-580 _has_partial_alpha — any pixel with alpha strictly in 1..254. */
    public static boolean hasPartialAlpha(BufferedImage im) {
        if (im == null) return false;
        for (int y = 0; y < im.getHeight(); y++) {
            for (int x = 0; x < im.getWidth(); x++) {
                int a = alpha(im, x, y);
                if (a > 0 && a < 255) return true;
            }
        }
        return false;
    }

    public static byte[] encodePng(BufferedImage im) throws java.io.IOException {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        ImageIO.write(im, "png", bos);
        return bos.toByteArray();
    }

    private static final byte[] PNG_MAGIC = {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A};

    /**
     * Pack authors sometimes save a JPEG (or other format) under a .png name — Marcraft's
     * mirror glass is one. Minecraft's sprite loader only decodes real PNGs and drops the whole
     * sprite, so re-encode anything that isn't one. Returns the input unchanged when it already
     * is a PNG, or when it cannot be decoded at all (then it fails the same way it would have).
     */
    public static byte[] ensurePng(byte[] bytes, String what) {
        if (bytes == null || bytes.length >= PNG_MAGIC.length && startsWith(bytes, PNG_MAGIC)) return bytes;
        try {
            BufferedImage im = ImageIO.read(new ByteArrayInputStream(bytes));
            if (im == null) return bytes;
            byte[] png = encodePng(im);
            Log.info("re-encoded a non-PNG texture to PNG: " + what);
            return png;
        } catch (Exception | NoClassDefFoundError e) {
            return bytes;
        }
    }

    private static boolean startsWith(byte[] a, byte[] prefix) {
        for (int i = 0; i < prefix.length; i++) if (a[i] != prefix[i]) return false;
        return true;
    }

    /**
     * port of generate_all.py fix_faces: cullface tags are meaningless on the items these models
     * were made for and often wrong, so faces would vanish next to a full block; UVs past the
     * texture's edge would show its neighbour in the atlas and are moved back inside.
     */
    public static void fixFaces(JsonArray elements) {
        for (JsonElement je : elements) {
            if (!je.isJsonObject() || !je.getAsJsonObject().has("faces")) continue;
            for (Map.Entry<String, JsonElement> en : je.getAsJsonObject().getAsJsonObject("faces").entrySet()) {
                if (!en.getValue().isJsonObject()) continue;
                JsonObject f = en.getValue().getAsJsonObject();
                f.remove("cullface");
                if (!f.has("uv") || !f.get("uv").isJsonArray() || f.getAsJsonArray("uv").size() < 4) continue;
                JsonArray uv = f.getAsJsonArray("uv");
                for (int a = 0; a < 2; a++) {
                    double p = gd(uv, a), q = gd(uv, a + 2), lo = Math.min(p, q), hi = Math.max(p, q);
                    if (lo >= -0.001 && hi <= 16.001) continue;
                    double size = Math.min(16.0, hi - lo), at = lo - 16.0 * Math.floor(lo / 16.0);
                    if (at + size > 16.0) at = 16.0 - size;
                    double end = round4(at + size);
                    at = round4(at);
                    sd(uv, a, p <= q ? at : end);
                    sd(uv, a + 2, p <= q ? end : at);
                }
            }
        }
    }

    /** port of generate_all.py counter_slab: the countertop as a slab from {@code bottom} to the top. */
    public static JsonObject counterSlab(JsonObject model, int bottom) {
        JsonObject m = model.deepCopy();
        int h = 16 - bottom;
        for (JsonElement je : m.getAsJsonArray("elements")) {
            JsonObject e = je.getAsJsonObject();
            e.add("from", arr(-0.02, bottom, -0.02));
            e.add("to", arr(16.02, 16.12, 16.02));
            if (!e.has("faces")) continue;
            for (Map.Entry<String, JsonElement> en : e.getAsJsonObject("faces").entrySet()) {
                JsonObject f = en.getValue().getAsJsonObject();
                if (en.getKey().equals("up") || en.getKey().equals("down") || !f.has("uv")) continue;
                JsonArray uv = f.getAsJsonArray("uv");
                double p = gd(uv, 1), q = gd(uv, 3), lo = Math.max(0, Math.min(Math.min(p, q), 16 - h));
                sd(uv, 1, p <= q ? lo : lo + h);
                sd(uv, 3, p <= q ? lo + h : lo);
            }
        }
        return m;
    }
}
