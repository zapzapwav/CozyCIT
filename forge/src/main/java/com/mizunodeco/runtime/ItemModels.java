package com.mizunodeco.runtime;

import java.nio.charset.StandardCharsets;
import java.util.Map;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

/**
 * Runtime port of generate_all.py's item-model emission (write_item_model :319-354 and the synth
 * item icon :1129-1132). Item models can embed scaled-down copies of the block geometry (oversized
 * models), so they are pack-derived and must be generated at runtime like the block models.
 *
 * One item model is emitted per registrable block (mf.byId) plus the two apply-on-sign items.
 */
public final class ItemModels {

    private static final Gson GSON = new Gson();

    private ItemModels() {}

    public static void emit(Manifest mf, ModelPipeline.Result r) {
        int n = 0;
        for (Manifest.ModelJob job : mf.modelJobs) {
            String out = job.out;
            // screens: no plain "out" model exists (only _seg0..N-1) and the item is the _seg0
            // parent emitted by the multi rule below (generate_all.py:848-849)
            if ("screen".equals(job.type)) continue;
            if ("couch".equals(job.type)) continue;   // a sofa family: item comes from its "s" part below
            boolean signItem = mf.signOverlayItems() != null && mf.signOverlayItems().has(out);
            if (!mf.byId.containsKey(out) && !signItem) continue;   // merged-away variants: no item
            JsonObject bm = r.models.get(out);
            if (bm == null) continue;
            Manifest.BlockDef def = mf.byId.get(out);
            JsonObject im;
            if ("rack".equals(job.type)                // towel rack: always plain parent (:907),
                    || (def != null && def.toggle > 0)) { // toggles too (:1107) — never write_item_model
                im = new JsonObject();
                im.addProperty("parent", "mizunodeco:block/" + out);
            } else {
                im = job.synth ? synthIcon(bm) : itemModel(out, bm);
            }
            r.files.put("models/item/" + out + ".json", GSON.toJson(im).getBytes(StandardCharsets.UTF_8));
            n++;
        }
        // Blocks with no main model job of their own: connecting sofas parent the family's "s"
        // part model (generate_all.py:1299), multi-seg screens parent their seg0 model (:848-849).
        // (sofaPart jobs themselves are filtered out above: their out ids are never in byId;
        // connecting tables get their standalone item model from ModelPipeline's table pass.)
        for (Manifest.BlockDef def : mf.blocks) {
            String parent;
            if ("sofa".equals(def.kind)) {
                parent = sofaSPartId(mf, def);
                if (parent == null || !r.models.containsKey(parent)) continue;  // pack not installed
            } else if ("multi".equals(def.kind)) {
                parent = def.id + "_seg0";
                if (!r.models.containsKey(parent)) continue;                    // pack not installed
            } else {
                continue;
            }
            String key = "models/item/" + def.id + ".json";
            if (r.files.containsKey(key)) continue;   // a main job already emitted one
            JsonObject im = new JsonObject();
            im.addProperty("parent", "mizunodeco:block/" + parent);
            r.files.put(key, GSON.toJson(im).getBytes(StandardCharsets.UTF_8));
            n++;
        }
        // invisible full-cube collision helper for multi-cell furniture (ours, trivial)
        r.files.put("models/block/wide_filler.json", "{\"textures\":{\"particle\":\"minecraft:block/oak_planks\"}}".getBytes(StandardCharsets.UTF_8));
        r.files.put("models/block/shelf_top.json", "{}".getBytes(StandardCharsets.UTF_8));
        r.files.put("models/block/blanket_layer.json", "{}".getBytes(StandardCharsets.UTF_8));
        // erstwhile picture frames are plain items (no block def) but still need item models
        if (mf.chartFrames() != null && mf.chartFrames().has("frames")) {
            for (com.google.gson.JsonElement fe : mf.chartFrames().getAsJsonArray("frames")) {
                String fid = fe.getAsString();
                JsonObject im = new JsonObject();
                im.addProperty("parent", "mizunodeco:block/" + fid);
                r.files.put("models/item/" + fid + ".json", GSON.toJson(im).getBytes(StandardCharsets.UTF_8));
            }
        }
        Log.info("item models generated: " + n);
    }

    /**
     * Resolves the family "s" part model id for a connecting-sofa block. Sofa block ids are
     * "&lt;packPrefix&gt;&lt;family&gt;_sofa" (e.g. hanana_black_wool_1_birch_sofa) while
     * sofaFamilies() is keyed by the bare family name mapping roles s/l/m/r/c to part model ids
     * (generate_all.py:1275-1299). Returns null when the family or its "s" role is unknown.
     */
    public static String sofaSPartId(Manifest mf, Manifest.BlockDef b) {
        JsonObject fams = mf.sofaFamilies();
        if (fams == null) return null;
        String fam = b.id;
        if (b.pack >= 0 && b.pack < mf.packs.size()) {
            String prefix = mf.packs.get(b.pack).prefix;
            if (!prefix.isEmpty() && fam.startsWith(prefix)) fam = fam.substring(prefix.length());
        }
        if (fam.endsWith("_sofa")) fam = fam.substring(0, fam.length() - "_sofa".length());
        JsonElement f = fams.get(fam);
        if (f == null || !f.isJsonObject() || !f.getAsJsonObject().has("s")) return null;
        return f.getAsJsonObject().get("s").getAsString();
    }

    /** port of :1129-1132 — extruded sprites keep the clean 2D icon in the inventory */
    private static JsonObject synthIcon(JsonObject bm) {
        String layer = "mizunodeco:block/missing";
        JsonObject tex = bm.getAsJsonObject("textures");
        if (tex != null && tex.has("0")) layer = tex.get("0").getAsString();
        JsonObject im = new JsonObject();
        im.addProperty("parent", "minecraft:item/generated");
        im.addProperty("render_type", "minecraft:cutout");
        JsonObject t = new JsonObject();
        t.addProperty("layer0", layer);
        im.add("textures", t);
        return im;
    }

    /** Convenience wrapper: write_item_model on a finished block model's parts. */
    private static JsonObject itemModel(String bid, JsonObject bm) {
        return writeItemModel(bid,
                bm.has("elements") && bm.get("elements").isJsonArray() ? bm.getAsJsonArray("elements") : null,
                bm.has("textures") && bm.get("textures").isJsonObject() ? bm.getAsJsonObject("textures") : null,
                bm.has("display") && bm.get("display").isJsonObject() ? bm.getAsJsonObject("display") : null);
    }

    /**
     * port of write_item_model :329-360, returning the JSON instead of writing it. Public: the
     * connecting-table pass in ModelPipeline builds its standalone inventory model through the
     * same logic (generate_all.py:1375). Inputs are never mutated (textures/display deep-copied,
     * like the Python's dict()/json round-trip).
     */
    public static JsonObject writeItemModel(String bid, JsonArray elements, JsonObject textures, JsonObject display) {
        if (elements != null && !elements.isEmpty()) {
            double[] bb = bounds(elements);
            double span = Math.max(bb[3] - bb[0], Math.max(bb[4] - bb[1], bb[5] - bb[2]));
            if (span > 17.0) {   // oversized: standalone scaled-down, re-centred geometry (:338)
                double s = 16.0 / span;
                double cx = (bb[0] + bb[3]) / 2.0, cy = (bb[1] + bb[4]) / 2.0, cz = (bb[2] + bb[5]) / 2.0;
                JsonArray els2 = elements.deepCopy();
                for (JsonElement je : els2) {
                    JsonObject el = je.getAsJsonObject();
                    tf(el.getAsJsonArray("from"), s, cx, cy, cz);
                    tf(el.getAsJsonArray("to"), s, cx, cy, cz);
                    JsonObject rot = el.has("rotation") && el.get("rotation").isJsonObject()
                            ? el.getAsJsonObject("rotation") : null;
                    if (rot != null && rot.has("origin")) tf(rot.getAsJsonArray("origin"), s, cx, cy, cz);
                    if (el.has("faces")) for (Map.Entry<String, JsonElement> fe : el.getAsJsonObject("faces").entrySet()) {
                        JsonObject f = fe.getValue().getAsJsonObject();   // the glass mark is for blocks only
                        if (f.has("tintindex") && f.get("tintindex").getAsInt() == ModelPipeline.GLASS_TINT) f.remove("tintindex");
                    }
                }
                JsonObject tex = textures != null ? textures.deepCopy() : new JsonObject();  // :348 dict(textures or {})
                if (!tex.has("particle")) {
                    String p = null;
                    for (String k : tex.keySet()) {
                        JsonElement v = tex.get(k);
                        if (v.isJsonPrimitive() && !v.getAsString().startsWith("#")) { p = v.getAsString(); break; }
                    }
                    tex.addProperty("particle", p != null ? p : "minecraft:block/oak_planks");
                }
                JsonObject gui = null;
                if (display != null && display.has("gui") && display.get("gui").isJsonObject()) {
                    gui = display.getAsJsonObject("gui").deepCopy();
                    JsonArray zero = new JsonArray();
                    zero.add(0); zero.add(0); zero.add(0);
                    gui.add("translation", zero);   // geometry already re-centred (:353)
                }
                if (gui == null) {
                    gui = JsonParserHelper.obj("{\"rotation\":[30,225,0],\"translation\":[0,0,0],\"scale\":[0.625,0.625,0.625]}");
                }
                JsonObject im = new JsonObject();
                im.addProperty("parent", "minecraft:block/block");
                im.addProperty("ambientocclusion", false);
                im.add("textures", tex);
                im.add("elements", els2);
                JsonObject d = new JsonObject();
                d.add("gui", gui);
                im.add("display", d);
                return im;
            }
        }
        JsonObject im = new JsonObject();
        im.addProperty("parent", "mizunodeco:block/" + bid);
        return im;
    }

    private static void tf(JsonArray p, double s, double cx, double cy, double cz) {
        if (p == null || p.size() < 3) return;
        double x = (p.get(0).getAsDouble() - cx) * s + 8.0;
        double y = (p.get(1).getAsDouble() - cy) * s + 8.0;
        double z = (p.get(2).getAsDouble() - cz) * s + 8.0;
        p.set(0, new com.google.gson.JsonPrimitive(x));
        p.set(1, new com.google.gson.JsonPrimitive(y));
        p.set(2, new com.google.gson.JsonPrimitive(z));
    }

    private static double[] bounds(JsonArray elements) {
        double[] b = {Double.MAX_VALUE, Double.MAX_VALUE, Double.MAX_VALUE,
                      -Double.MAX_VALUE, -Double.MAX_VALUE, -Double.MAX_VALUE};
        for (JsonElement je : elements) {
            JsonObject el = je.getAsJsonObject();
            JsonArray f = el.getAsJsonArray("from"), t = el.getAsJsonArray("to");
            if (f == null || t == null) continue;
            for (int i = 0; i < 3; i++) {
                double lo = Math.min(f.get(i).getAsDouble(), t.get(i).getAsDouble());
                double hi = Math.max(f.get(i).getAsDouble(), t.get(i).getAsDouble());
                b[i] = Math.min(b[i], lo);
                b[i + 3] = Math.max(b[i + 3], hi);
            }
        }
        return b;
    }

    /** tiny helper so the default-gui literal above stays readable */
    static final class JsonParserHelper {
        static JsonObject obj(String s) { return com.google.gson.JsonParser.parseString(s).getAsJsonObject(); }
    }
}
