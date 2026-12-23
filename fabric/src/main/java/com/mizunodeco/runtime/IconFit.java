package com.mizunodeco.runtime;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;

/**
 * Fits every 3D inventory icon to its slot; port of generate_all.py fit_icon. Pack authors tune
 * their gui scale for the un-shrunk model, and {@link ItemModels} shrinks oversized models as
 * well, so many icons came out tiny; a missing gui view showed flat models edge-on. The author's
 * angle is kept: only scale and position change, and only where the icon is off.
 */
final class IconFit {
    private static final double MIN = 11, MAX = 16, SMALL_TO = 13.5, BIG_TO = 15.5;
    private static final double[] ZERO = {0, 0, 0};

    private IconFit() {}

    static void apply(Manifest mf, ModelPipeline.Result r) {
        int n = 0;
        for (String key : new ArrayList<>(r.files.keySet())) {
            if (!key.startsWith("models/item/") || !key.endsWith(".json")) continue;
            JsonObject im = JsonParser.parseString(new String(r.files.get(key), StandardCharsets.UTF_8)).getAsJsonObject();
            String parent = im.has("parent") ? im.get("parent").getAsString() : "";
            JsonObject bm = parent.startsWith("mizunodeco:block/")
                    ? r.models.get(parent.substring("mizunodeco:block/".length())) : null;
            JsonObject src = im.has("elements") ? im : bm;
            if (src == null || !src.has("elements") || src.getAsJsonArray("elements").isEmpty()) continue;
            JsonObject gui = gui(im);
            if (gui == null) gui = gui(bm);
            Manifest.BlockDef def = mf.byId.get(key.substring("models/item/".length(), key.length() - ".json".length()));
            JsonObject g = fit(src.getAsJsonArray("elements"), gui, def != null ? def.mode : 1);
            if (g == null) continue;
            JsonObject display = im.has("display") ? im.getAsJsonObject("display") : new JsonObject();
            display.add("gui", g);
            im.add("display", display);
            r.files.put(key, im.toString().getBytes(StandardCharsets.UTF_8));
            n++;
        }
        Log.info("inventory icons fitted: " + n);
    }

    private static JsonObject gui(JsonObject model) {
        if (model == null || !model.has("display") || !model.get("display").isJsonObject()) return null;
        JsonElement g = model.getAsJsonObject("display").get("gui");
        return g != null && g.isJsonObject() ? g.getAsJsonObject() : null;
    }

    /** The corrected gui transform, or null when the pack's own is fine. */
    private static JsonObject fit(JsonArray elements, JsonObject given, int mode) {
        JsonObject g = given != null ? given.deepCopy() : new JsonObject();
        if (given == null) {
            g.add("rotation", arr(30, mode == 1 ? 225 : 45, 0));
            g.add("scale", arr(0.625, 0.625, 0.625));
        }
        double[] r = vec(g, "rotation", 0), s = vec(g, "scale", 1), t = vec(g, "translation", 0);
        double[] b = box(elements, r, s);
        boolean turned = false;
        // a slanted panel seen edge-on: show its face instead
        if (b[1] - b[0] < 0.35 * (b[3] - b[2]) && r[0] == 30 && (r[1] == 225 || r[1] == 45) && r[2] == 0) {
            double[] r2 = {30, r[1] - 45, 0}, b2 = box(elements, r2, s);
            if (b2[1] - b2[0] > 1.8 * (b[1] - b[0])) {
                g.add("rotation", arr(r2));
                b = b2;
                turned = true;
            }
        }
        double w = b[1] - b[0], h = b[3] - b[2], side = Math.max(w, h);
        if (side <= 0.001) return null;
        double k = side < MIN ? SMALL_TO / side : side > MAX ? BIG_TO / side : 1.0;
        k = Math.min(k, 4.0 / Math.max(s[0], Math.max(s[1], s[2])));   // the game caps display scale at 4
        double cx = (b[0] + b[1]) / 2 * k, cy = (b[2] + b[3]) / 2 * k;
        boolean spill = Math.abs(cx + t[0]) + w * k / 2 > 8.5 || Math.abs(cy + t[1]) + h * k / 2 > 8.5;
        if (given != null && !turned && k == 1.0 && !spill) return null;
        g.add("scale", arr(s[0] * k, s[1] * k, s[2] * k));
        g.add("translation", arr(-cx, -cy, t[2]));
        return g;
    }

    /** {x0, x1, y0, y1} of the model as the slot shows it. */
    private static double[] box(JsonArray elements, double[] r, double[] s) {
        double x0 = Double.MAX_VALUE, y0 = Double.MAX_VALUE, x1 = -Double.MAX_VALUE, y1 = -Double.MAX_VALUE;
        for (JsonElement je : elements) {
            JsonObject e = je.getAsJsonObject();
            double[] from = vec(e, "from", 0), to = vec(e, "to", 0);
            JsonObject q = e.has("rotation") && e.get("rotation").isJsonObject() ? e.getAsJsonObject("rotation") : null;
            double angle = q != null && q.has("angle") ? q.get("angle").getAsDouble() : 0;
            for (int i = 0; i < 8; i++) {
                double[] p = new double[3];
                for (int k = 0; k < 3; k++) p[k] = (i >> k & 1) == 1 ? to[k] : from[k];
                if (angle != 0) p = turn(p, angle, q.get("axis").getAsString().charAt(0), vec(q, "origin", 8));
                for (int k = 0; k < 3; k++) p[k] = (p[k] - 8) * s[k];
                p = turn(turn(turn(p, r[2], 'z', ZERO), r[1], 'y', ZERO), r[0], 'x', ZERO);
                x0 = Math.min(x0, p[0]); x1 = Math.max(x1, p[0]);
                y0 = Math.min(y0, p[1]); y1 = Math.max(y1, p[1]);
            }
        }
        return new double[]{x0, x1, y0, y1};
    }

    private static double[] turn(double[] p, double deg, char axis, double[] o) {
        double a = Math.toRadians(deg), c = Math.cos(a), s = Math.sin(a);
        double x = p[0] - o[0], y = p[1] - o[1], z = p[2] - o[2];
        return switch (axis) {
            case 'x' -> new double[]{x + o[0], y * c - z * s + o[1], y * s + z * c + o[2]};
            case 'y' -> new double[]{x * c + z * s + o[0], y + o[1], -x * s + z * c + o[2]};
            default  -> new double[]{x * c - y * s + o[0], x * s + y * c + o[1], z + o[2]};
        };
    }

    private static double[] vec(JsonObject o, String key, double dflt) {
        double[] v = {dflt, dflt, dflt};
        if (o.has(key) && o.get(key).isJsonArray()) {
            for (int i = 0; i < 3; i++) v[i] = o.getAsJsonArray(key).get(i).getAsDouble();
        }
        return v;
    }

    private static JsonArray arr(double... d) {
        JsonArray a = new JsonArray();
        for (double x : d) a.add(Math.round(x * 1000) / 1000.0);
        return a;
    }
}
