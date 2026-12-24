package com.mizunodeco.runtime;

import static com.mizunodeco.runtime.ModelOps.arr;
import static com.mizunodeco.runtime.ModelOps.asStr;
import static com.mizunodeco.runtime.ModelOps.gd;
import static com.mizunodeco.runtime.ModelOps.round3;
import static com.mizunodeco.runtime.ModelOps.round4;
import static com.mizunodeco.runtime.ModelOps.sanitizeTex;
import static com.mizunodeco.runtime.ModelOps.sd;

import java.awt.image.BufferedImage;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;

/**
 * The per-model conversion pipeline: replays generate_all.py's main-loop model path against the
 * player's installed CIT packs (mizuno + supported addon packs, routed per job via
 * {@link CitScanner.Result#byPack}), entirely in memory. Faithful port — every block cites the
 * generate_all.py lines it mirrors. All job types are converted: "main", "sofaPart",
 * "screen" (heritage 3-tall folding screens) and "rack" (maeflowers towel rack), plus the
 * connecting-table family post-pass (tableFamilies).
 */
public final class ModelPipeline {

    public static final class Result {
        /** key = path under assets/mizunodeco/, e.g. "models/block/bed_0.json". */
        public final Map<String, byte[]> files = new LinkedHashMap<>();
        /** model name ("bed_0","torch_6_wallm","oak_sign_overlay_frame",...) -> final model JSON. */
        public final Map<String, JsonObject> models = new LinkedHashMap<>();
    }

    private static final Gson GSON = new GsonBuilder().disableHtmlEscaping().create();
    private static final String MODID = "mizunodeco";

    /** port of generate_all.py:49-55 STD_DISPLAY (verbatim). */
    private static final JsonObject STD_DISPLAY = JsonParser.parseString("""
        {"gui":{"rotation":[30,225,0],"translation":[0,0,0],"scale":[0.625,0.625,0.625]},
         "ground":{"rotation":[0,0,0],"translation":[0,3,0],"scale":[0.25,0.25,0.25]},
         "fixed":{"rotation":[0,0,0],"translation":[0,0,0],"scale":[0.5,0.5,0.5]},
         "thirdperson_righthand":{"rotation":[75,45,0],"translation":[0,2.5,0],"scale":[0.375,0.375,0.375]},
         "firstperson_righthand":{"rotation":[0,45,0],"translation":[0,0,0],"scale":[0.4,0.4,0.4]}}
        """).getAsJsonObject();

    // ---- resolve state (per run) -----------------------------------------------------------

    /** Flattened model: parent chain collapsed (port of resolve()'s return dict, minus chain). */
    private static final class Flat {
        final JsonObject textures = new JsonObject();
        final JsonObject display = new JsonObject();
        JsonArray elements; // null when no element list anywhere in the chain
    }

    /** texture index for one "texdir" style pack (port of generate_all.py:503-508 load_pack). */
    private static final class TexIndex {
        final Set<String> relset = new HashSet<>();               // rel paths (no .png) present
        final Map<String, String> baseidx = new LinkedHashMap<>(); // basename -> rel path, first wins
    }

    private final Map<String, Map<String, JsonObject>> rawByPack = new LinkedHashMap<>(); // pack key -> basename -> parsed model
    private final Map<String, Map<String, Flat>> cacheByPack = new HashMap<>();
    private final Map<String, TexIndex> texIdx = new HashMap<>(); // texdir packs only
    private final Set<String> translucentNames = new HashSet<>();
    private final Set<String> copiedTex = new HashSet<>();        // generate_all.py:538 copied_tex
    private final Map<String, Integer> missingPacks = new LinkedHashMap<>(); // pack key -> skipped jobs
    /** connecting-table standalone item models (generate_all.py:1375/:1386) — embed pass covers
     *  models/item too (:2081 globs models/**), so keep them as JSON until serialization. */
    private final Map<String, JsonObject> tableItemModels = new LinkedHashMap<>();
    private final Map<String, Manifest.PackDef> packDefs = new LinkedHashMap<>();
    private final CitScanner.Result scan;
    private final Manifest mf;
    private final Result out = new Result();

    private ModelPipeline(Manifest mf, CitScanner.Result scan) {
        this.mf = mf;
        this.scan = scan;
        for (Manifest.PackDef p : mf.packs) packDefs.put(p.key, p);
    }

    /** cfg["special"] of a pack key (generator: only the mizuno pack is "special"). */
    private boolean isSpecial(String packKey) {
        Manifest.PackDef p = packDefs.get(packKey);
        return p != null ? p.special : "mizuno".equals(packKey);
    }

    private boolean isTexdirStyle(String packKey) {
        Manifest.PackDef p = packDefs.get(packKey);
        return p != null && "texdir".equals(p.style);
    }

    public static Result run(Manifest mf, CitScanner.Result scan) {
        ModelPipeline p = new ModelPipeline(mf, scan);
        p.buildRawIndex();
        p.computeTranslucent();
        int ok = 0, skipped = 0;
        for (Manifest.ModelJob job : mf.modelJobs) {
            try {
                if (p.convertJob(job)) ok++; else skipped++;
            } catch (Exception e) {
                Log.warn("model job " + job.out + " failed: " + e);
                skipped++;
            }
        }
        // one summary line per missing pack, not one warn per job
        for (Map.Entry<String, Integer> en : p.missingPacks.entrySet()) {
            Log.info("pack '" + en.getKey() + "' not installed - " + en.getValue()
                    + " model jobs skipped");
        }
        // post passes, in the generator's order (generate_all.py:1392..1531, then 2028..)
        p.bulkCitTextures();
        p.basinWaterTexture();
        p.signOverlay("oak_sign_0", "oak_sign_overlay_bracket", -4.35);
        p.signOverlay("oak_sign_1", "oak_sign_overlay_frame", -4.35);
        p.tabletopModels();
        p.fruitWallModels();
        p.lampMountModels();
        p.connectingTables();
        p.tpSideModels();
        p.blanketOnBedModels();
        p.glassPass();
        p.embedPass();
        p.serializeModels();
        Log.info("model pipeline: " + ok + " jobs converted, " + skipped + " skipped, "
                + p.out.models.size() + " models total");
        return p.out;
    }

    // ---- pack loading ----------------------------------------------------------------------

    /**
     * port of generate_all.py:494-511 load_pack — per pack: index cit models by basename (first
     * wins), and for "texdir" style packs also build the texture index (relset + baseidx).
     */
    private void buildRawIndex() {
        for (Map.Entry<String, CitScanner.PackFiles> pe : scan.byPack.entrySet()) {
            String packKey = pe.getKey();
            CitScanner.PackFiles pf = pe.getValue();
            Map<String, JsonObject> raw = new LinkedHashMap<>();
            for (Map.Entry<String, byte[]> en : pf.citFiles.entrySet()) {
                String path = en.getKey();
                if (!path.endsWith(".json")) continue;
                String base = path.substring(path.lastIndexOf('/') + 1, path.length() - 5);
                if (raw.containsKey(base)) continue; // first wins on dup basenames
                try {
                    JsonObject d = JsonParser.parseString(
                            new String(en.getValue(), StandardCharsets.UTF_8)).getAsJsonObject();
                    d.remove("texture_size"); // port of normalize_uv (generate_all.py:487-491)
                    if (d.has("elements")) ModelOps.fixFaces(d.getAsJsonArray("elements"));
                    raw.put(base, d);
                } catch (Exception e) {
                    Log.warn("JSON FAIL " + packKey + " " + base + ": " + e);
                }
            }
            rawByPack.put(packKey, raw);
            cacheByPack.put(packKey, new HashMap<>());
            if (isTexdirStyle(packKey)) { // port of generate_all.py:503-508 (relset / baseidx)
                TexIndex ti = new TexIndex();
                for (String path : pf.texFiles.keySet()) {
                    if (!path.endsWith(".png")) continue;
                    String rel = path.substring(0, path.length() - 4);
                    ti.relset.add(rel);
                    ti.baseidx.putIfAbsent(rel.substring(rel.lastIndexOf('/') + 1), rel);
                }
                // Some packs keep their custom pngs NEXT TO the models inside cit/ and refer to
                // them as "./name" (ferncraft does). Index those too, after the textures tree so
                // a real textures/ entry still wins, or every such reference falls through to a
                // vanilla path that does not exist and the block renders untextured.
                for (String path : pf.citFiles.keySet()) {
                    if (!path.endsWith(".png")) continue;
                    String rel = path.substring(0, path.length() - 4);
                    ti.relset.add(rel);
                    ti.baseidx.putIfAbsent(rel.substring(rel.lastIndexOf('/') + 1), rel);
                }
                texIdx.put(packKey, ti);
            }
        }
    }

    /**
     * port of generate_all.py:587-597 — semi-transparent textures feed render_type_for.
     * "mizuno" style: cit-root pngs, names kept UNsanitized like the Python (sanitized refs
     * simply miss). "texdir" style: every png under the pack's textures dir, recorded under its
     * final mangled name sanitize_tex(prefix + rel with "/" -> "__").
     */
    private void computeTranslucent() {
        for (Map.Entry<String, CitScanner.PackFiles> pe : scan.byPack.entrySet()) {
            String packKey = pe.getKey();
            CitScanner.PackFiles pf = pe.getValue();
            if (!isTexdirStyle(packKey)) { // :589-591 mizuno style — cit ROOT pngs only
                for (Map.Entry<String, byte[]> en : pf.citFiles.entrySet()) {
                    String path = en.getKey();
                    if (path.contains("/") || !path.endsWith(".png")) continue;
                    BufferedImage im = ModelOps.readPng(en.getValue());
                    if (ModelOps.hasPartialAlpha(im)) {
                        translucentNames.add(path.substring(0, path.length() - 4));
                    }
                }
            } else { // :592-597 texdir style — all pngs under the pack's textures dir
                String prefix = packDefs.get(packKey).prefix;
                for (Map.Entry<String, byte[]> en : pf.texFiles.entrySet()) {
                    String path = en.getKey();
                    if (!path.endsWith(".png")) continue;
                    BufferedImage im = ModelOps.readPng(en.getValue());
                    if (ModelOps.hasPartialAlpha(im)) {
                        String rel = path.substring(0, path.length() - 4);
                        translucentNames.add(sanitizeTex(prefix + rel.replace("/", "__")));
                    }
                }
                // pngs kept next to the models (ferncraft, freshcit), indexed the same way
                for (Map.Entry<String, byte[]> en : pf.citFiles.entrySet()) {
                    String path = en.getKey();
                    if (!path.endsWith(".png")) continue;
                    if (ModelOps.hasPartialAlpha(ModelOps.readPng(en.getValue()))) {
                        String rel = path.substring(0, path.length() - 4);
                        translucentNames.add(sanitizeTex(prefix + rel.replace("/", "__")));
                    }
                }
            }
        }
    }

    /** port of generate_all.py:513-535 resolve — parent-chain flattening inside ONE pack's cit folder. */
    private Flat resolve(String packKey, String name, Set<String> seen) {
        Map<String, JsonObject> raw = rawByPack.getOrDefault(packKey, Map.of());
        Map<String, Flat> cache = cacheByPack.computeIfAbsent(packKey, k -> new HashMap<>());
        Flat cached = cache.get(name);
        if (cached != null) return cached;
        if (seen.contains(name) || !raw.containsKey(name)) return new Flat();
        JsonObject m = raw.get(name);
        Flat base = new Flat();
        String p = asStr(m.get("parent"));
        if (p != null) {
            String pn = null;
            if (p.startsWith("./")) pn = p.substring(2);
            else if (p.startsWith("item/") || p.startsWith("block/") || p.startsWith("builtin/")
                    || p.contains(":")) pn = null;
            else pn = p; // bare local name
            if (pn != null) {
                // strip any ".json" + directory part; raw is keyed by basename
                pn = pn.replace(".json", "");
                pn = pn.substring(pn.lastIndexOf('/') + 1);
            }
            if (pn != null && raw.containsKey(pn) && !seen.contains(pn)) {
                Set<String> s2 = new HashSet<>(seen);
                s2.add(name);
                base = resolve(packKey, pn, s2);
            }
        }
        Flat r = new Flat();
        for (Map.Entry<String, JsonElement> en : base.textures.entrySet()) r.textures.add(en.getKey(), en.getValue());
        if (m.has("textures") && m.get("textures").isJsonObject()) {
            for (Map.Entry<String, JsonElement> en : m.getAsJsonObject("textures").entrySet()) {
                r.textures.add(en.getKey(), en.getValue()); // child overrides parent
            }
        }
        for (Map.Entry<String, JsonElement> en : base.display.entrySet()) r.display.add(en.getKey(), en.getValue());
        if (m.has("display") && m.get("display").isJsonObject()) {
            for (Map.Entry<String, JsonElement> en : m.getAsJsonObject("display").entrySet()) {
                r.display.add(en.getKey(), en.getValue());
            }
        }
        r.elements = (m.has("elements") && m.get("elements").isJsonArray())
                ? m.getAsJsonArray("elements") : base.elements; // first non-null elements wins
        if ("breeze".equals(packKey) && r.elements != null) r.elements = withoutTablePlate(r.elements, r.textures);
        cache.put(name, r);
        return r;
    }

    /** Drops the plate right under the metal table's lattice top; port of generate_all.py is_table_plate. */
    private static JsonArray withoutTablePlate(JsonArray elements, JsonObject textures) {
        JsonArray kept = new JsonArray();
        for (JsonElement je : elements) {
            JsonElement faces = je.getAsJsonObject().get("faces");
            boolean plate = false;
            if (faces != null && faces.isJsonObject()) {
                for (Map.Entry<String, JsonElement> f : faces.getAsJsonObject().entrySet()) {
                    String ref = asStr(f.getValue().getAsJsonObject().get("texture"));
                    String tex = ref == null ? null : asStr(textures.get(ref.startsWith("#") ? ref.substring(1) : ref));
                    if (tex != null && tex.contains("metal table bottom")) plate = true;
                }
            }
            if (!plate) kept.add(je);
        }
        return kept;
    }

    /** port of generate_all.py:548-554 rewrite_tex_mizuno. */
    private static JsonElement rewriteTex(JsonElement v) {
        String s = asStr(v);
        if (s == null) return v;                                          // non-string: pass through
        if (s.startsWith("#")) return v;
        if (s.startsWith("./")) return new JsonPrimitive(MODID + ":block/" + sanitizeTex(s.substring(2)));
        if (s.contains(":")) return v;
        if (s.contains("/")) return new JsonPrimitive("minecraft:" + s);
        return new JsonPrimitive(MODID + ":block/" + sanitizeTex(s));
    }

    /** Refs to a sister pack's textures that the pack does not ship itself -> the vanilla equivalent. */
    private static final Map<String, String> TEX_ALIAS = Map.of(
            "block/logs/oak", "block/oak_log", "block/logs/spruce", "block/spruce_log",
            "block/stone_bricks_stair", "block/stone_bricks");

    /**
     * port of generate_all.py:556-569 rewrite_tex_texdir — refs point into the SAME pack's
     * assets/minecraft/textures/<subpath>; hits are copied into textures/block/<mangled>.png
     * (mangled = sanitize_tex(prefix + rel with "/" -> "__")) and rewritten to
     * mizunodeco:block/<mangled>; misses become vanilla refs.
     */
    private JsonElement rewriteTexTexdir(Manifest.PackDef pk, JsonElement v) {
        String s = asStr(v);
        if (s == null) return v;
        if (s.startsWith("#")) return v;
        if (s.contains(":")) return v;
        TexIndex ti = texIdx.get(pk.key);
        String relpath = null;
        if (ti != null) {
            if (ti.relset.contains(s)) relpath = s;
            else relpath = ti.baseidx.get(s.substring(s.lastIndexOf('/') + 1));
        }
        if (relpath != null) {
            String mangled = sanitizeTex(pk.prefix + relpath.replace("/", "__"));
            copyCustom(pk.key, relpath, mangled);
            return new JsonPrimitive(MODID + ":block/" + mangled);
        }
        s = TEX_ALIAS.getOrDefault(s, s);
        // vanilla (:568-569 — note texdir bare names go to minecraft:block/, unlike mizuno)
        return new JsonPrimitive(s.contains("/") ? "minecraft:" + s : "minecraft:block/" + s);
    }

    /** Per-job texture rewrite dispatch (generator: rewrite = ..._mizuno or ..._texdir, :749). */
    private JsonElement rewriteTexFor(String packKey, JsonElement v) {
        return isTexdirStyle(packKey) ? rewriteTexTexdir(packDefs.get(packKey), v) : rewriteTex(v);
    }

    /**
     * port of generate_all.py:539-546 copy_custom — copy the referenced texture bytes (+ optional
     * .png.mcmeta) from the pack's textures dir into textures/block/<mangled>, once per mangled name.
     */
    private void copyCustom(String packKey, String relpath, String mangled) {
        if (!copiedTex.add(mangled)) return;
        CitScanner.PackFiles pf = scan.byPack.get(packKey);
        if (pf == null) return;
        byte[] src = pf.texFiles.get(relpath + ".png");
        if (src == null) src = pf.citFiles.get(relpath + ".png");  // cit-local custom textures
        if (src == null) return; // Python: os.path.exists guard (:541-542)
        out.files.put("textures/block/" + mangled + ".png", ModelOps.ensurePng(src, mangled));
        byte[] meta = pf.texFiles.get(relpath + ".png.mcmeta");
        if (meta == null) meta = pf.citFiles.get(relpath + ".png.mcmeta");
        if (meta != null) out.files.put("textures/block/" + mangled + ".png.mcmeta", meta);
    }

    /** port of generate_all.py:617-621 render_type_for. */
    private String renderTypeFor(JsonObject textures) {
        for (Map.Entry<String, JsonElement> en : textures.entrySet()) {
            String v = asStr(en.getValue());
            if (v != null && v.startsWith(MODID + ":block/")
                    && translucentNames.contains(v.substring(v.indexOf('/') + 1))) {
                return "minecraft:translucent";
            }
            // vanilla coloured glass (bay windows): see-through, but not one of the packs' own files
            if (v != null && v.endsWith("_stained_glass")) return "minecraft:translucent";
        }
        return "minecraft:cutout";
    }

    // ---- the per-job main-loop model path ---------------------------------------------------

    /** Per-job dispatch: pack availability, then the job-type specific conversion path. */
    private boolean convertJob(Manifest.ModelJob job) {
        CitScanner.PackFiles pf = scan.byPack.get(job.pack);
        if (pf == null) { // pack not installed -> skip silently, one summary line per pack later
            missingPacks.merge(job.pack, 1, Integer::sum);
            return false;
        }
        switch (job.type) {
            case "sofaPart":
                return convertSofaPart(job, pf);
            case "couch":
                return convertCouch(job, pf);
            case "screen":
                return convertScreen(job, pf);
            case "rack":
                return convertRack(job, pf);
            default:
                return convertMain(job, pf);
        }
    }

    /** Resolved + rewritten textures and prepared elements — the shared :778-803 block. */
    private static final class Prep {
        JsonObject textures;
        JsonArray elements;
        boolean synth;
    }

    /** port of generate_all.py:778-803 — texture rewrite + element prep (shared main/sofa path). */
    private Prep prepare(String packKey, Flat fl) {
        Prep pr = new Prep();
        JsonObject textures = new JsonObject();
        for (Map.Entry<String, JsonElement> en : fl.textures.entrySet()) {
            textures.add(en.getKey(), rewriteTexFor(packKey, en.getValue()));
        }
        JsonArray elements;
        if (fl.elements == null) {
            pr.synth = true;
            // :782-791 — pick the primary layer texture and synthesize a flat panel
            String prim = null;
            for (String key : new String[]{"layer0", "0", "1", "texture", "all", "particle"}) {
                if (fl.textures.has(key)) { prim = key; break; }
            }
            if (prim == null && fl.textures.size() > 0) prim = fl.textures.keySet().iterator().next();
            if (prim == null) {
                textures = new JsonObject();
                textures.addProperty("0", MODID + ":block/missing");
            } else {
                textures.add("0", textures.get(prim));
            }
            elements = ModelOps.flatPanel("0");
        } else {
            elements = fl.elements.deepCopy();
            // :793-803 — strip faces that reference an undefined "#tex" key, drop faceless elements
            Set<String> tk = new HashSet<>(fl.textures.keySet());
            JsonArray kept = new JsonArray();
            for (JsonElement je : elements) {
                JsonObject e = je.getAsJsonObject();
                JsonObject fcs = e.has("faces") && e.get("faces").isJsonObject()
                        ? e.getAsJsonObject("faces") : null;
                if (fcs != null) {
                    JsonObject nf = new JsonObject();
                    for (Map.Entry<String, JsonElement> fe : fcs.entrySet()) {
                        JsonObject fv = fe.getValue().getAsJsonObject();
                        String tex = asStr(fv.get("texture"));
                        if (tex != null && tex.startsWith("#") && !tk.contains(tex.substring(1))) continue;
                        nf.add(fe.getKey(), fe.getValue());
                    }
                    e.add("faces", nf);
                    if (nf.size() > 0) kept.add(e);
                }
            }
            elements = kept;
        }
        pr.textures = textures;
        pr.elements = elements;
        return pr;
    }

    /** Replays generate_all.py:751-1121 (the "main" model path) for one manifest job. */
    private boolean convertMain(Manifest.ModelJob job, CitScanner.PackFiles packFiles) {
        String propsText = packFiles.propsByName.get(job.prop);
        if (propsText == null) {
            Log.warn("properties " + job.prop + " missing from installed pack - skipping " + job.out);
            return false;
        }
        Map<String, String> d = ModelOps.parseProps(propsText);
        String model = d.get("model") != null ? d.get("model") : d.get("model.1");
        if (model == null) {
            Log.warn("no model= in " + job.prop + " - skipping " + job.out);
            return false;
        }
        // port of :764 — mn = basename(model) minus ".json" minus "./"
        String mn = model.substring(model.lastIndexOf('/') + 1).replace(".json", "").replace("./", "");
        Flat fl = resolve(job.pack, mn, new HashSet<>());
        if (fl.textures.size() == 0) { // empty/example template with no textures at all (:766)
            Log.warn("model " + mn + " unresolved/empty - skipping " + job.out);
            return false;
        }

        String bid = job.out;
        int mode = job.mode;
        // :775-776 — the baked behavior_new(:267-306) static offsets are the INITIAL ex values
        // (mizuno jobs carry 0s); the bounds-dependent rules below then add to / override them.
        double exDx = job.exDx, exDy = job.exDy, exDz = job.exDz;
        boolean xrot = job.xrot, bury = job.bury;

        // ---- textures + elements (:778-803)
        Prep pr = prepare(job.pack, fl);
        JsonObject textures = pr.textures;
        JsonArray elements = pr.elements;
        boolean synth = pr.synth;

        if (synth != job.synth) { // pack-version drift diagnostic (behaviour follows the pack, like the generator)
            Log.warn("synth mismatch for " + bid + ": manifest=" + job.synth + " pack=" + synth);
        }
        if (job.scale != null && !synth) ModelOps.scaleElements(elements, job.scale);
        if (job.tilt != 0 && !synth) ModelOps.tiltElements(elements, job.tilt);
        if (synth) { // :805-806 — flat sprites ignore all placement transforms
            mode = 0;
            exDx = exDy = exDz = 0;
            xrot = false;
            bury = false;
        }

        // ---- hanana wall danglers (:961-968) — only the ones authored LYING DOWN
        // (y-extent < z-extent) need standing upright; the rest are already upright.
        if ("hanana".equals(job.pack) && (bid.contains("lantern") || bid.contains("polaroid"))) {
            double[] bb = ModelOps.boundsOf(elements);
            if ((bb[4] - bb[1]) < (bb[5] - bb[2])) {
                ModelOps.rotateX90Up(elements);              // stand upright (mount/string on top)
                bb = ModelOps.boundsOf(elements);
                ModelOps.shiftElements(elements, 0, 0, -bb[2]); // flush back to wall
            }
        }

        // ---- placement transforms (:970-1007)
        if (xrot) { // :970-971 (mizuno: always false; hanana cabinet/drawer/painting)
            ModelOps.rotateX90(elements);
            if (mode == 2) { // hanging vines: in the middle of the cell
                double[] b0 = ModelOps.boundsOf(elements);
                ModelOps.shiftElements(elements, ModelOps.round4(8 - (b0[0] + b0[3]) / 2), 0,
                        ModelOps.round4(8 - (b0[2] + b0[5]) / 2));
            }
        }
        if (job.xrotup && !synth) {             // stand it the OTHER way up (erstwhile d5-d7), back flushed to the wall
            ModelOps.rotateX90Up(elements);
            double[] bb2 = ModelOps.boundsOf(elements);
            if (Math.abs(16 - bb2[5]) > 0.001) ModelOps.shiftElements(elements, 0, 0, 16 - bb2[5]);
        }
        // :973-979 — maeflowers mode==4 wall fixtures. "shower" only sets yoff=270 (blockstate
        // rotation, registry side, no geometry change); rack/roll holders flip so the bracket
        // ends up against the wall.
        if ("maeflowers".equals(job.pack) && mode == 4
                && (bid.contains("rack") || bid.contains("roll"))) {
            ModelOps.rotateY180(elements);
        }
        double[] bx = ModelOps.boundsOf(elements);
        if (mode == 2) { // :981-983 — snap to the ceiling
            double dy = 16.0 - bx[4];
            if (Math.abs(dy) > 0.01) {
                ModelOps.shiftElements(elements, 0, dy, 0);
                bx = ModelOps.boundsOf(elements);
            }
        } else if (mode == 3) { // :984-985 — beds: one block lower (dy=-16), 7 toward the head (dz=-7)
            ModelOps.shiftElements(elements, 0, -16.0, -7.0);
            bx = ModelOps.boundsOf(elements);
        } else {
            boolean mae = "maeflowers".equals(job.pack);
            if (job.leavesBack) { // :987-988 — push leaves one block back (-z, clamped to -16)
                exDz = Math.max(-16.0, -16.0 - bx[2]);
            }
            if (job.frame) { // :989-990 — re-anchor item frame into its own cell
                exDx = -16.0;
            }
            if (mae && bid.contains("curtain") && !bid.contains("rod")) {
                // :991-995 — curtain rod at the top of the placed cell (~y14), cloth flush to wall
                exDy = 14.0 - bx[4];
                exDz = -bx[2];
            }
            if (mae && bid.contains("curtain") && bid.contains("rod")) { // :996-997 — rod flush to wall
                exDz = -bx[2];
            }
            if (mae && mode == 4 && !bid.contains("shower")) { // :998-999 — flush fixture back to wall
                exDz = -bx[2];
                if (bid.contains("tp_roll_holder_1")) {
                    // standing pole holder: the wall-side hook arm reaches z0, leaving the pole
                    // ~10px off the wall — push further so the POLE back touches (the arm hides
                    // inside the solid wall block)
                    exDz -= 10.0;
                }
            }
            // :1000-1003 — mizuno-only (cfg["special"]): model fully behind the cell -> re-center
            if (isSpecial(job.pack) && !job.frame && bx[5] <= 0.0) {
                exDz += 8.0 - (bx[2] + bx[5]) / 2.0;
            }
            if (bury && bx[1] < 0) { // :1004-1005 — lift buried pieces fully onto the floor
                exDy = -bx[1];       // (the vanilla [-16,32] limit is removed by our mixin)
            }
            if (Math.abs(exDx) > 0.01 || Math.abs(exDy) > 0.01 || Math.abs(exDz) > 0.01) {
                ModelOps.shiftElements(elements, exDx, exDy, exDz);
                bx = ModelOps.boundsOf(elements);
            }
        }

        // ---- multi-cell pieces: onto the block grid (generate_all.py align_footprint)
        if (job.shift != null && !synth) {
            ModelOps.shiftElements(elements, job.shift[0], job.shift[1], job.shift[2]);
        }

        // ---- ensure a particle texture (:1000-1005)
        if (!textures.has("particle")) {
            String part = null;
            for (Map.Entry<String, JsonElement> en : textures.entrySet()) {
                String v = asStr(en.getValue());
                if (v != null && !v.startsWith("#")) { part = v; break; }
            }
            textures.addProperty("particle", part != null ? part : "minecraft:block/oak_planks");
        }

        // ---- bm assembly (:1007-1043)
        JsonObject bm = new JsonObject();
        if (synth) {
            // :1007-1021 — flat sprite -> real per-pixel extruded panel
            String layer = asStr(textures.get("0"));
            if (layer == null) layer = MODID + ":block/missing";
            BufferedImage im = loadLayerPng(job.pack, layer);
            JsonArray sels = im != null ? ModelOps.extrudeSprite(im, 1.0) : null;
            if (sels == null) sels = ModelOps.fallbackPanel(); // :1011-1015
            if (bid.endsWith("_top")) { // :1016-1019 — ceiling-hang sprites: center in the cell
                for (JsonElement je : sels) {
                    JsonObject e = je.getAsJsonObject();
                    JsonArray fr = e.getAsJsonArray("from"), to = e.getAsJsonArray("to");
                    sd(fr, 2, gd(fr, 2) + 7.0);
                    sd(to, 2, gd(to, 2) + 7.0);
                }
            }
            bm.addProperty("render_type", "minecraft:cutout");
            bm.addProperty("ambientocclusion", false);
            JsonObject st = new JsonObject();
            st.addProperty("0", layer);
            st.addProperty("particle", layer);
            bm.add("textures", st);
            bm.add("elements", sels);
        } else {
            bm.addProperty("render_type", renderTypeFor(textures)); // :1023
            bm.addProperty("ambientocclusion", false);
            if (textures.size() > 0) bm.add("textures", textures);
            bm.add("elements", elements);
            JsonObject display = fl.display.size() > 0 ? fl.display.deepCopy() : STD_DISPLAY.deepCopy();
            bm.add("display", display);
            // :1027-1032 — show the flat face in the inventory. rotateX90 sends the model's old
            // top face south (towards the icon camera), rotateX90Up sends it north -> yaw 180.
            if (xrot || job.xrotup) {
                int yaw = job.xrotup ? 180 : 0;
                JsonObject disp = bm.getAsJsonObject("display").deepCopy();
                disp.add("gui", JsonParser.parseString(
                        "{\"rotation\":[0," + yaw + ",0],\"translation\":[0,0,0],\"scale\":[0.9,0.9,0.9]}"));
                disp.add("ground", JsonParser.parseString(
                        "{\"rotation\":[0," + yaw + ",0],\"translation\":[0,3,0],\"scale\":[0.25,0.25,0.25]}"));
                disp.add("fixed", JsonParser.parseString(
                        "{\"rotation\":[0," + yaw + ",0],\"translation\":[0,0,0],\"scale\":[1,1,1]}"));
                bm.add("display", disp);
            }
            // :1033-1036 — clamp oversized gui translations (off-center icons)
            JsonObject g = bm.getAsJsonObject("display").has("gui")
                    && bm.getAsJsonObject("display").get("gui").isJsonObject()
                    ? bm.getAsJsonObject("display").getAsJsonObject("gui") : null;
            if (g != null && g.has("translation") && g.get("translation").isJsonArray()) {
                boolean big = false;
                for (JsonElement t : g.getAsJsonArray("translation")) {
                    if (Math.abs(t.getAsDouble()) > 8) { big = true; break; }
                }
                if (big) {
                    JsonObject disp = bm.getAsJsonObject("display").deepCopy();
                    JsonObject gg = disp.getAsJsonObject("gui").deepCopy();
                    gg.add("translation", arr(0, 0, 0));
                    disp.add("gui", gg);
                    bm.add("display", disp);
                }
            }
            // :1037-1043 — ultra-flat wall images: force a face-on gui view
            if (!xrot && !job.xrotup && elements.size() > 0) {
                double[] fb = ModelOps.boundsOf(elements);
                if ((fb[5] - fb[2]) < 1.0 && (fb[3] - fb[0]) > 4.0 && (fb[4] - fb[1]) > 4.0) {
                    // the painted side is the one with the larger UV area; yaw 180 when that is
                    // the north face, or the icon shows the model's back (erstwhile paper leaves)
                    int yaw = pictureFacesNorth(elements) ? 180 : 0;
                    JsonObject disp = bm.getAsJsonObject("display").deepCopy();
                    disp.add("gui", JsonParser.parseString(
                            "{\"rotation\":[0," + yaw + ",0],\"translation\":[0,0,0],\"scale\":[0.9,0.9,0.9]}"));
                    bm.add("display", disp);
                }
            }
        }

        JsonArray bmEls = bm.has("elements") ? bm.getAsJsonArray("elements") : null;
        boolean hasEls = bmEls != null && bmEls.size() > 0; // Python truthiness of the list

        // ---- overlay transform (:1044-1060)
        if (mf.overlayIds().has(bid) && hasEls) {
            JsonElement ov = mf.overlayIds().get(bid);
            if ("remap".equals(asStr(ov))) {
                // squeeze the wrap shell into exactly the neighbour's cell [-16.08, 0.08]
                double zmin = Double.POSITIVE_INFINITY, zmax = Double.NEGATIVE_INFINITY;
                for (JsonElement je : bmEls) {
                    JsonObject e = je.getAsJsonObject();
                    zmin = Math.min(zmin, Math.min(gd(e.getAsJsonArray("from"), 2), gd(e.getAsJsonArray("to"), 2)));
                    zmax = Math.max(zmax, Math.max(gd(e.getAsJsonArray("from"), 2), gd(e.getAsJsonArray("to"), 2)));
                }
                double s = zmax > zmin ? 16.16 / (zmax - zmin) : 1.0;
                for (JsonElement je : bmEls) {
                    JsonObject e = je.getAsJsonObject();
                    for (String kk : new String[]{"from", "to"}) {
                        JsonArray p = e.getAsJsonArray(kk);
                        sd(p, 2, round4(-16.08 + (gd(p, 2) - zmin) * s));
                    }
                    JsonArray o = rotOrigin(e);
                    if (o != null) sd(o, 2, round4(-16.08 + (gd(o, 2) - zmin) * s));
                }
            } else {
                double shift = ov.getAsDouble();
                for (JsonElement je : bmEls) {
                    JsonObject e = je.getAsJsonObject();
                    for (String kk : new String[]{"from", "to"}) {
                        JsonArray p = e.getAsJsonArray(kk);
                        sd(p, 2, round4(gd(p, 2) + shift));
                    }
                    JsonArray o = rotOrigin(e);
                    if (o != null) sd(o, 2, round4(gd(o, 2) + shift));
                }
            }
        }

        // ---- bed overlay fix (:1061-1080)
        if (mf.bedIds.contains(bid) && hasEls) {
            // boundary coords ±0.08 outward so the overlay never z-fights the vanilla bed
            for (JsonElement je : bmEls) {
                JsonObject e = je.getAsJsonObject();
                JsonArray fr = e.getAsJsonArray("from"), to = e.getAsJsonArray("to");
                for (int i : new int[]{0, 2}) {
                    double lo = gd(fr, i), hi = gd(to, i);
                    for (double b0 : new double[]{-16.0, 0.0, 16.0, 32.0}) {
                        if (Math.abs(lo - b0) <= 0.02) sd(fr, i, round4(b0 - 0.08));
                        if (Math.abs(hi - b0) <= 0.02) sd(to, i, round4(b0 + 0.08));
                    }
                }
            }
            // whole frame 2px toward the head (incl. rotation origins)
            for (JsonElement je : bmEls) {
                JsonObject e = je.getAsJsonObject();
                for (String kk : new String[]{"from", "to"}) {
                    JsonArray p = e.getAsJsonArray(kk);
                    sd(p, 2, round4(gd(p, 2) - 2.0));
                }
                JsonArray o = rotOrigin(e);
                if (o != null) sd(o, 2, round4(gd(o, 2) - 2.0));
            }
            // foot pieces end ~1px past the mattress face (z=16)
            for (JsonElement je : bmEls) {
                JsonObject e = je.getAsJsonObject();
                double toZ = gd(e.getAsJsonArray("to"), 2);
                if (!e.has("rotation") && 14.0 <= toZ && toZ < 17.05) {
                    sd(e.getAsJsonArray("to"), 2, 17.05);
                }
            }
        }

        // ---- counter-sunk sink fix (:1081-1099), generalized to the manifest deepSinks table
        JsonObject deepSinks = mf.raw.has("deepSinks") ? mf.raw.getAsJsonObject("deepSinks") : null;
        if (deepSinks != null && deepSinks.has(bid) && hasEls) {
            double dsy = deepSinks.get(bid).getAsDouble();
            for (JsonElement je : bmEls) { // shift so the basin embeds into the block below
                JsonObject e = je.getAsJsonObject();
                for (String kk : new String[]{"from", "to"}) {
                    JsonArray p = e.getAsJsonArray(kk);
                    sd(p, 1, round4(gd(p, 1) + dsy));
                }
                JsonObject r = e.has("rotation") ? e.getAsJsonObject("rotation") : null;
                if (r != null && r.has("origin")) {
                    JsonArray o = r.getAsJsonArray("origin");
                    sd(o, 1, round4(gd(o, 1) + dsy));
                }
            }
            for (JsonElement je : bmEls) { // oversize outer boundaries; raise the drain slab
                JsonObject e = je.getAsJsonObject();
                JsonArray fr = e.getAsJsonArray("from"), to = e.getAsJsonArray("to");
                for (int i : new int[]{0, 2}) {
                    if (gd(fr, i) == 0) sd(fr, i, -0.08);
                    if (gd(to, i) == 16) sd(to, i, 16.08);
                }
                if (gd(to, 1) <= 0 && e.has("faces")) {
                    boolean floorSlab = true;
                    for (String fk : e.getAsJsonObject("faces").keySet()) {
                        if (!fk.equals("up") && !fk.equals("down")) { floorSlab = false; break; }
                    }
                    if (floorSlab) sd(to, 1, 0.06);
                }
            }
        }

        out.models.put(bid, bm); // :1100

        // ---- countertops: as the top pixel of a full block, and as thick as a trapdoor
        if (hasEls && mf.toppings() != null && mf.toppings().has(bid)
                && "counter".equals(mf.toppings().get(bid).getAsString())) {
            out.models.put(bid + "_thin", ModelOps.counterSlab(bm, 15));
            out.models.put(bid + "_thick", ModelOps.counterSlab(bm, 13));
        }

        // ---- mirror models (:1108-1109)
        if (mf.mirrorIds.contains(bid) && hasEls) {
            out.models.put(bid + "_m", ModelOps.mirrorX(bm));
        }

        // ---- water basin combined models (:1149-1166)
        if (mf.waterIds.contains(bid)) {
            JsonArray cav = mf.waterCavity().getAsJsonArray(bid);
            if (cav == null) {
                Log.warn("water cavity missing for " + bid);
            } else {
                double wx0 = gd(cav, 0), wz0 = gd(cav, 1), wx1 = gd(cav, 2), wz1 = gd(cav, 3);
                double wfy = gd(cav, 4), wry = gd(cav, 5);
                JsonArray baseEls = bmEls != null ? bmEls : new JsonArray();
                JsonObject baseTex = bm.has("textures") ? bm.getAsJsonObject("textures") : new JsonObject();
                for (int wl = 1; wl <= 3; wl++) {
                    double wtop = wfy + wl * (wry - wfy) / 3.0;
                    JsonObject ctex = baseTex.deepCopy();
                    ctex.addProperty("wtr", MODID + ":block/water_still");
                    JsonObject waterEl = new JsonObject();
                    waterEl.add("from", arr(wx0, wfy, wz0));
                    waterEl.add("to", arr(wx1, wtop, wz1));
                    JsonObject wf = new JsonObject();
                    for (String f : new String[]{"north", "south", "east", "west", "up", "down"}) {
                        wf.add(f, ModelOps.face("#wtr", 0, 0, 16, 16));
                    }
                    waterEl.add("faces", wf);
                    JsonArray els = baseEls.deepCopy();
                    els.add(waterEl);
                    JsonObject wm = new JsonObject();
                    wm.addProperty("render_type", "minecraft:translucent");
                    wm.addProperty("ambientocclusion", false);
                    wm.add("textures", ctex);
                    wm.add("elements", els);
                    out.models.put(bid + "_full_" + wl, wm);
                }
            }
        }
        return true;
    }

    /**
     * port of generate_all.py _picture_faces_north — flat wall images paint one side and leave
     * the other a blank sliver, so the painted side is the one with the bigger total UV area.
     * Ties keep the historical "south is the front".
     */
    private static boolean pictureFacesNorth(JsonArray elements) {
        double n = 0, s = 0;
        for (JsonElement je : elements) {
            if (!je.isJsonObject()) continue;
            JsonObject faces = je.getAsJsonObject().getAsJsonObject("faces");
            if (faces == null) continue;
            n += uvArea(faces.get("north"));
            s += uvArea(faces.get("south"));
        }
        return n > s + 1e-6;
    }

    private static double uvArea(JsonElement face) {
        if (face == null || !face.isJsonObject()) return 0;
        JsonElement uv = face.getAsJsonObject().get("uv");
        if (uv == null || !uv.isJsonArray() || uv.getAsJsonArray().size() < 4) return 0;
        JsonArray a = uv.getAsJsonArray();
        return Math.abs((a.get(2).getAsDouble() - a.get(0).getAsDouble())
                      * (a.get(3).getAsDouble() - a.get(1).getAsDouble()));
    }

    /**
     * port of generate_all.py:813-831 — hanana connecting-sofa part models: plain conversion
     * (rewritten textures + particle ensure + elements untouched + display + render_type), no
     * placement transforms and no item model (the sofa item is handled by the registry side).
     */
    private boolean convertSofaPart(Manifest.ModelJob job, CitScanner.PackFiles packFiles) {
        String propsText = packFiles.propsByName.get(job.prop);
        if (propsText == null) {
            Log.warn("properties " + job.prop + " missing from installed pack - skipping " + job.out);
            return false;
        }
        Map<String, String> d = ModelOps.parseProps(propsText);
        String model = d.get("model") != null ? d.get("model") : d.get("model.1");
        if (model == null) {
            Log.warn("no model= in " + job.prop + " - skipping " + job.out);
            return false;
        }
        String mn = model.substring(model.lastIndexOf('/') + 1).replace(".json", "").replace("./", "");
        Flat fl = resolve(job.pack, mn, new HashSet<>());
        if (fl.textures.size() == 0) {
            Log.warn("model " + mn + " unresolved/empty - skipping " + job.out);
            return false;
        }
        Prep pr = prepare(job.pack, fl); // shared :778-803 texture rewrite + element prep
        JsonObject stex = pr.textures;
        if (!stex.has("particle")) { // :822-823 — particle ensure
            String part = null;
            for (Map.Entry<String, JsonElement> en : stex.entrySet()) {
                String v = asStr(en.getValue());
                if (v != null && !v.startsWith("#")) { part = v; break; }
            }
            stex.addProperty("particle", part != null ? part : "minecraft:block/oak_planks");
        }
        // :824-827 — emit the part model only (key order: render_type, ao, textures, elements, display)
        JsonObject m = new JsonObject();
        m.addProperty("render_type", renderTypeFor(stex));
        m.addProperty("ambientocclusion", false);
        m.add("textures", stex);
        m.add("elements", pr.elements);
        m.add("display", fl.display.size() > 0 ? fl.display.deepCopy() : STD_DISPLAY.deepCopy());
        out.models.put(job.out, m);
        return true;
    }

    /**
     * port of generate_all.py couch_parts — freshcit couches come as left/middle/right only, each
     * [seat, back, arm?]. Emits the five connecting-sofa parts; the stand-alone one and the corner
     * are put together from those pieces.
     */
    private boolean convertCouch(Manifest.ModelJob job, CitScanner.PackFiles packFiles) {
        List<JsonArray> parts = new ArrayList<>();
        JsonObject tex = null, display = null;
        for (String prop : job.props) {
            String text = packFiles.propsByName.get(prop);
            String model = text != null ? ModelOps.parseProps(text).get("model") : null;
            Flat fl = model == null ? new Flat() : resolve(job.pack,
                    model.substring(model.lastIndexOf('/') + 1).replace(".json", ""), new HashSet<>());
            int need = prop.endsWith("_middle") ? 2 : 3;
            if (fl.textures.size() == 0 || fl.elements == null || fl.elements.size() < need) {
                Log.warn("couch part " + prop + " missing or changed - skipping " + job.out);
                return false;
            }
            Prep pr = prepare(job.pack, fl);
            parts.add(pr.elements);
            if (tex == null) { tex = pr.textures; display = fl.display; }
        }
        if (!tex.has("particle")) {
            String part = null;
            for (Map.Entry<String, JsonElement> en : tex.entrySet()) {
                String v = asStr(en.getValue());
                if (v != null && !v.startsWith("#")) { part = v; break; }
            }
            tex.addProperty("particle", part != null ? part : "minecraft:block/oak_planks");
        }
        JsonArray left = parts.get(0), middle = parts.get(1), right = parts.get(2);
        // stand-alone: both arms, the back narrowed to what the two end pieces have in common
        JsonArray single = new JsonArray();
        JsonObject back = left.get(1).getAsJsonObject().deepCopy();
        sd(back.getAsJsonArray("from"), 0, gd(right.get(1).getAsJsonObject().getAsJsonArray("from"), 0));
        single.add(left.get(0).deepCopy());
        single.add(back);
        single.add(left.get(2).deepCopy());
        single.add(right.get(2).deepCopy());
        // corner: the middle piece plus its own back turned a quarter to run down the west side
        JsonObject seat = middle.get(0).getAsJsonObject().deepCopy();
        JsonObject rear = middle.get(1).getAsJsonObject().deepCopy();
        JsonArray f = rear.getAsJsonArray("from"), t = rear.getAsJsonArray("to");
        JsonObject side = rear.deepCopy();
        side.remove("rotation");
        side.add("from", ModelOps.arr(16 - gd(t, 2), gd(f, 1), gd(f, 0)));
        side.add("to", ModelOps.arr(16 - gd(f, 2), gd(t, 1), gd(t, 0)));
        Map<String, String> turn = Map.of("south", "west", "west", "north", "north", "east", "east", "south");
        JsonObject faces = new JsonObject();
        for (Map.Entry<String, JsonElement> en : side.getAsJsonObject("faces").entrySet()) {
            JsonObject fc = en.getValue().getAsJsonObject();
            int add = en.getKey().equals("up") ? 90 : en.getKey().equals("down") ? 270 : 0;
            if (add != 0) {
                fc.addProperty("rotation", ((fc.has("rotation") ? fc.get("rotation").getAsInt() : 0) + add) % 360);
            }
            faces.add(turn.getOrDefault(en.getKey(), en.getKey()), fc);
        }
        side.add("faces", faces);
        ModelOps.cropElement(side, 2, 0, gd(f, 2));
        // the two arms' overhangs cross in the inner corner: a patch of plain cushion lies over them
        JsonObject patch = seat.deepCopy();
        double front = gd(seat.getAsJsonArray("from"), 2);
        ModelOps.cropElement(patch, 0, 6, 6 - front);
        ModelOps.cropElement(patch, 2, 3, 3 - front);
        patch.add("from", ModelOps.arr(16, gd(seat.getAsJsonArray("to"), 1) - 1, front));
        patch.add("to", ModelOps.arr(16 - front, gd(seat.getAsJsonArray("to"), 1) + 0.05, 0));
        JsonObject top = new JsonObject();
        if (patch.getAsJsonObject("faces").has("up")) top.add("up", patch.getAsJsonObject("faces").get("up"));
        patch.add("faces", top);
        ModelOps.cropElement(seat, 2, 0, gd(seat.getAsJsonArray("to"), 2));
        for (JsonObject e : List.of(seat, rear)) {
            ModelOps.cropElement(e, 0, gd(e.getAsJsonArray("from"), 0), 16);
            sd(e.getAsJsonArray("from"), 0, gd(side.getAsJsonArray("from"), 0));
        }
        JsonArray corner = new JsonArray();
        for (JsonObject e : List.of(seat, rear, side, patch)) corner.add(e);
        // straight joints: seat and back end at the cell border instead of inside the neighbour
        for (int i = 0; i < 2; i++) {
            JsonObject l = left.get(i).getAsJsonObject(), m = middle.get(i).getAsJsonObject(),
                       r = right.get(i).getAsJsonObject();
            ModelOps.cropElement(l, 0, 0, gd(l.getAsJsonArray("to"), 0));
            ModelOps.cropElement(m, 0, 0, 16);
            ModelOps.cropElement(r, 0, gd(r.getAsJsonArray("from"), 0), 16);
        }

        Map<String, JsonArray> roles = new LinkedHashMap<>();
        roles.put("s", single); roles.put("l", left); roles.put("m", middle);
        roles.put("r", right); roles.put("c", corner);
        for (Map.Entry<String, JsonArray> r : roles.entrySet()) {
            JsonObject m = new JsonObject();
            m.addProperty("render_type", renderTypeFor(tex));
            m.addProperty("ambientocclusion", false);
            m.add("textures", tex.deepCopy());
            m.add("elements", r.getValue());
            m.add("display", display.size() > 0 ? display.deepCopy() : STD_DISPLAY.deepCopy());
            out.models.put(job.out + "_" + r.getKey(), m);
        }
        return true;
    }

    /**
     * port of generate_all.py:833-877 — heritage tall folding screens as 3-block-tall
     * multi-blocks: convert like a main job up to the shared prep, ensure particle, re-anchor
     * the bottom to y=0, split into N vertical 16px segments and emit "&lt;out&gt;_seg0..N-1".
     * Item model / blockstate / loot / recipe are NOT emitted here: the item is the multi rule
     * in ItemModels (parent = _seg0, :848-849), the rest is static in the jar.
     */
    private boolean convertScreen(Manifest.ModelJob job, CitScanner.PackFiles packFiles) {
        String propsText = packFiles.propsByName.get(job.prop);
        if (propsText == null) {
            Log.warn("properties " + job.prop + " missing from installed pack - skipping " + job.out);
            return false;
        }
        Map<String, String> d = ModelOps.parseProps(propsText);
        String model = d.get("model") != null ? d.get("model") : d.get("model.1");
        if (model == null) {
            Log.warn("no model= in " + job.prop + " - skipping " + job.out);
            return false;
        }
        String mn = model.substring(model.lastIndexOf('/') + 1).replace(".json", "").replace("./", "");
        Flat fl = resolve(job.pack, mn, new HashSet<>());
        if (fl.textures.size() == 0) {
            Log.warn("model " + mn + " unresolved/empty - skipping " + job.out);
            return false;
        }
        Prep pr = prepare(job.pack, fl);              // shared :778-803 prep
        JsonObject textures = pr.textures;
        JsonArray elements = pr.elements;
        if (!textures.has("particle")) {              // :835-837 particle ensure (before the shift)
            String part = null;
            for (Map.Entry<String, JsonElement> en : textures.entrySet()) {
                String v = asStr(en.getValue());
                if (v != null && !v.startsWith("#")) { part = v; break; }
            }
            textures.addProperty("particle", part != null ? part : "minecraft:block/oak_planks");
        }
        double[] b0 = ModelOps.boundsOf(elements);    // :838-839 re-anchor bottom to y=0
        ModelOps.shiftElements(elements, 0, -b0[1], 0);
        int n = job.segs > 0 ? job.segs : 3;          // :840 N=3 (manifest carries segs)
        JsonArray[] segs = ModelOps.splitSegments(elements, n);   // :841
        JsonObject disp = fl.display.size() > 0 ? fl.display.deepCopy() : STD_DISPLAY.deepCopy(); // :842
        String rt = renderTypeFor(textures);          // :843
        for (int k = 0; k < n; k++) {                 // :844-847 (textures/display shared like the Python)
            JsonObject mm = new JsonObject();
            mm.addProperty("render_type", rt);
            mm.addProperty("ambientocclusion", false);
            mm.add("textures", textures);
            mm.add("elements", segs[k]);
            mm.add("display", disp);
            out.models.put(job.out + "_seg" + k, mm);
        }
        return true;
    }

    /**
     * port of generate_all.py:879-931 — maeflowers towel rack: emit the wall-flipped rack model
     * "&lt;out&gt;" plus one "&lt;out&gt;_t&lt;i&gt;" combined model per towel in
     * Manifest.towels().props order (rack elements + the towel model's elements with its texture
     * keys prefixed "tw_", the COMBINED list wall-transformed, :902-905). Blockstate / loot /
     * recipe are static in the jar; the plain-parent item model is emitted by ItemModels (:907).
     */
    private boolean convertRack(Manifest.ModelJob job, CitScanner.PackFiles packFiles) {
        String propsText = packFiles.propsByName.get(job.prop);
        if (propsText == null) {
            Log.warn("properties " + job.prop + " missing from installed pack - skipping " + job.out);
            return false;
        }
        Map<String, String> d = ModelOps.parseProps(propsText);
        String model = d.get("model") != null ? d.get("model") : d.get("model.1");
        if (model == null) {
            Log.warn("no model= in " + job.prop + " - skipping " + job.out);
            return false;
        }
        String mn = model.substring(model.lastIndexOf('/') + 1).replace(".json", "").replace("./", "");
        Flat fl = resolve(job.pack, mn, new HashSet<>());
        if (fl.textures.size() == 0) {
            Log.warn("model " + mn + " unresolved/empty - skipping " + job.out);
            return false;
        }
        Prep pr = prepare(job.pack, fl);              // shared :778-803 prep
        JsonObject rackTex = pr.textures;             // :884 rack_tex=dict(textures)
        JsonArray elements = pr.elements;             // stays UNtransformed (wallTransform copies)
        if (!rackTex.has("particle")) {               // :885-886
            String part = null;
            for (Map.Entry<String, JsonElement> en : rackTex.entrySet()) {
                String v = asStr(en.getValue());
                if (v != null && !v.startsWith("#")) { part = v; break; }
            }
            rackTex.addProperty("particle", part != null ? part : "minecraft:block/oak_planks");
        }
        JsonObject disp = fl.display.size() > 0 ? fl.display.deepCopy() : STD_DISPLAY.deepCopy(); // :887
        JsonObject rm = new JsonObject();             // :888-890 — the rack alone
        rm.addProperty("render_type", renderTypeFor(rackTex));
        rm.addProperty("ambientocclusion", false);
        rm.add("textures", rackTex);
        rm.add("elements", wallTransform(elements));
        rm.add("display", disp);
        out.models.put(job.out, rm);

        // ---- towel variants (:891-906), in the manifest's recorded MAE_TOWEL_PATHS order
        JsonObject towels = mf.towels();
        JsonArray props = towels != null && towels.has("props") && towels.get("props").isJsonArray()
                ? towels.getAsJsonArray("props") : new JsonArray();
        for (int ti = 0; ti < props.size(); ti++) {
            String tprop = props.get(ti).getAsString();
            JsonArray tEls = new JsonArray();
            JsonObject tTex = new JsonObject();
            String tpropsText = packFiles.propsByName.get(tprop);
            if (tpropsText == null) {
                // pack-version drift: still emit _t<i> (the static blockstate references it),
                // just without the towel geometry
                Log.warn("towel properties " + tprop + " missing from installed pack - "
                        + job.out + "_t" + ti + " emitted without towel");
            } else {
                Map<String, String> td = ModelOps.parseProps(tpropsText);
                String tmRaw = td.get("model") != null ? td.get("model") : "";  // :893 (no model.1 fallback)
                String tmodel = tmRaw.substring(tmRaw.lastIndexOf('/') + 1)
                        .replace(".json", "").replace("./", "");
                Flat tfl = resolve(job.pack, tmodel, new HashSet<>());
                tEls = tfl.elements != null ? tfl.elements.deepCopy() : new JsonArray(); // :895
                for (Map.Entry<String, JsonElement> en : tfl.textures.entrySet()) {      // :896-897
                    tTex.add("tw_" + en.getKey(), rewriteTexFor(job.pack, en.getValue()));
                }
                for (JsonElement te : tEls) {         // :898-901 face refs "#x" -> "#tw_x"
                    JsonObject e = te.getAsJsonObject();
                    if (!e.has("faces") || !e.get("faces").isJsonObject()) continue;
                    for (Map.Entry<String, JsonElement> fe : e.getAsJsonObject("faces").entrySet()) {
                        if (!fe.getValue().isJsonObject()) continue;
                        JsonObject fv = fe.getValue().getAsJsonObject();
                        String tx = asStr(fv.get("texture"));
                        if (tx != null && tx.startsWith("#")) fv.addProperty("texture", "#tw_" + tx.substring(1));
                    }
                }
            }
            JsonArray comb = elements.deepCopy();     // :902 rack elements copy + towel elements
            for (JsonElement te : tEls) comb.add(te);
            JsonObject ctex = rackTex.deepCopy();     // :903 dict(rack_tex); ctex.update(t_tex)
            for (Map.Entry<String, JsonElement> en : tTex.entrySet()) ctex.add(en.getKey(), en.getValue());
            JsonObject tm = new JsonObject();         // :904-906
            tm.addProperty("render_type", renderTypeFor(ctex));
            tm.addProperty("ambientocclusion", false);
            tm.add("textures", ctex);
            tm.add("elements", wallTransform(comb));  // Python wall-transforms the COMBINED list
            tm.add("display", disp);
            out.models.put(job.out + "_t" + ti, tm);
        }
        return true;
    }

    /** port of generate_all.py:881-883 _wall — deep copy, rotate_y_180, flush back to z=0. */
    private static JsonArray wallTransform(JsonArray els) {
        JsonArray e2 = els.deepCopy();
        ModelOps.rotateY180(e2);
        double[] bb = ModelOps.boundsOf(e2);
        ModelOps.shiftElements(e2, 0, 0, -bb[2]);
        return e2;
    }

    private static JsonArray rotOrigin(JsonObject element) {
        JsonObject r = element.has("rotation") && element.get("rotation").isJsonObject()
                ? element.getAsJsonObject("rotation") : null;
        return (r != null && r.has("origin")) ? r.getAsJsonArray("origin") : null;
    }

    /**
     * port of generate_all.py:671-681 _load_layer_png — the sprite behind a synthesized model.
     * The Python checks ASSET/textures/block/<name>.png first (populated for texdir packs by
     * copy_custom during the rewrite), then the pack's own cit folder (mizuno sprites).
     */
    private BufferedImage loadLayerPng(String packKey, String ref) {
        String name;
        if (ref.startsWith(MODID + ":block/")) name = ref.substring(ref.indexOf('/') + 1);
        else if (ref.contains(":")) return null;
        else name = ref;
        byte[] bytes = out.files.get("textures/block/" + name + ".png");
        if (bytes == null) {
            CitScanner.PackFiles pf = scan.byPack.get(packKey);
            if (pf != null) bytes = pf.citFiles.get(name + ".png");
        }
        return ModelOps.readPng(bytes);
    }

    // ---- post passes ------------------------------------------------------------------------

    /**
     * port of generate_all.py:1404-1409 — every MIZUNO cit-root png (+ .png.mcmeta) into
     * textures/block/. Mizuno-only by design (the Python globs mizuno_cit=PACKS[0]["cit"]);
     * texdir packs get their textures via the per-reference copy_custom copies instead.
     * scan.citFiles is the mizuno pack's view.
     */
    private void bulkCitTextures() {
        for (Map.Entry<String, byte[]> en : scan.citFiles.entrySet()) {
            String path = en.getKey();
            if (path.contains("/")) continue; // Python globs the cit ROOT only (non-recursive)
            if (path.endsWith(".png")) {
                String name = sanitizeTex(path.substring(0, path.length() - 4));
                out.files.put("textures/block/" + name + ".png", ModelOps.ensurePng(en.getValue(), name));
            } else if (path.endsWith(".png.mcmeta")) {
                String name = sanitizeTex(path.substring(0, path.length() - 11));
                out.files.put("textures/block/" + name + ".png.mcmeta", en.getValue());
            }
        }
    }

    /** port of generate_all.py:1399-1409 — mizuno water colour forced to alpha=110 (basin water). */
    private void basinWaterTexture() {
        try {
            byte[] src = out.files.get("textures/block/water_still.png");
            BufferedImage im = ModelOps.readPng(src);
            if (im == null) return; // no water_still.png in the pack -> skip like the Python
            BufferedImage o = new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
            for (int y = 0; y < 16; y++) {
                for (int x = 0; x < 16; x++) {
                    int argb = (x < im.getWidth() && y < im.getHeight()) ? im.getRGB(x, y) : 0;
                    o.setRGB(x, y, (110 << 24) | (argb & 0x00FFFFFF));
                }
            }
            out.files.put("textures/block/basin_water.png", ModelOps.encodePng(o));
        } catch (Exception e) {
            Log.warn("basin_water gen skipped: " + e);
        }
    }

    /**
     * port of generate_all.py:1444-1465 _sign_overlay — rotate the frame panel 90° about Y into
     * the sign board's plane ((x,y,z) -> (z, y, 16-x); faces n->w,s->e,w->s,e->n), centre on the
     * board (x+7), drop 4.35 so the opening lands on the board; strip "display".
     */
    private void signOverlay(String srcBid, String outName, double dy) {
        JsonObject src = out.models.get(srcBid);
        if (src == null) {
            Log.warn("sign overlay source model " + srcBid + " missing - skipping " + outName);
            return;
        }
        JsonObject m = src.deepCopy();
        Map<String, String> facemap = Map.of("north", "west", "south", "east",
                "west", "south", "east", "north", "up", "up", "down", "down");
        if (m.has("elements")) {
            for (JsonElement je : m.getAsJsonArray("elements")) {
                JsonObject e = je.getAsJsonObject();
                JsonArray fr = e.getAsJsonArray("from"), to = e.getAsJsonArray("to");
                double x0 = gd(fr, 0), y0 = gd(fr, 1), z0 = gd(fr, 2);
                double x1 = gd(to, 0), y1 = gd(to, 1), z1 = gd(to, 2);
                double nx0 = z0, nz0 = 16 - x1;
                double nx1 = z1, nz1 = 16 - x0;
                e.add("from", arr(round4(nx0 + 7), round4(y0 + dy), round4(nz0)));
                e.add("to", arr(round4(nx1 + 7), round4(y1 + dy), round4(nz1)));
                if (e.has("rotation")) {
                    JsonObject r = e.getAsJsonObject("rotation");
                    double ox = 8, oy = 8, oz = 8;
                    if (r.has("origin")) {
                        JsonArray o = r.getAsJsonArray("origin");
                        ox = gd(o, 0); oy = gd(o, 1); oz = gd(o, 2);
                    }
                    r.add("origin", arr(round4(oz + 7), round4(oy + dy), round4(16 - ox)));
                    String ax = asStr(r.get("axis"));
                    if ("x".equals(ax)) {
                        r.addProperty("axis", "z");
                        r.addProperty("angle", -(r.has("angle") ? r.get("angle").getAsDouble() : 0.0));
                    } else if ("z".equals(ax)) {
                        r.addProperty("axis", "x");
                    }
                }
                if (e.has("faces")) e.add("faces", ModelOps.remapFaces(e.getAsJsonObject("faces"), facemap));
            }
        }
        m.remove("display");
        out.models.put(outName, m);
    }

    /** port of generate_all.py:1468-1476 — 3px trapdoor tabletop slab per wood (embed pass rewrites refs). */
    private void tabletopModels() {
        for (String w : mf.tabletopWoods) {
            JsonObject tt = new JsonObject();
            tt.addProperty("render_type", "minecraft:cutout");
            tt.addProperty("ambientocclusion", false);
            JsonObject tex = new JsonObject();
            tex.addProperty("0", "minecraft:block/" + w + "_trapdoor");
            tex.addProperty("particle", "minecraft:block/" + w + "_trapdoor");
            tt.add("textures", tex);
            JsonObject el = new JsonObject();
            el.add("from", arr(0, 13, 0));
            el.add("to", arr(16, 16, 16));
            JsonObject faces = new JsonObject();
            for (String f : new String[]{"north", "south", "east", "west"}) {
                JsonObject fv = new JsonObject();
                fv.add("uv", arr(0, 0, 16, 3));
                fv.addProperty("texture", "#0");
                faces.add(f, fv);
            }
            for (String f : new String[]{"up", "down"}) {
                JsonObject fv = new JsonObject();
                fv.add("uv", arr(0, 0, 16, 16));
                fv.addProperty("texture", "#0");
                faces.add(f, fv);
            }
            el.add("faces", faces);
            JsonArray els = new JsonArray();
            els.add(el);
            tt.add("elements", els);
            out.models.put("tableleg_top_" + w, tt);
        }
    }

    /**
     * Fruit vines (manifest fruitWallSynth) have no pack-authored wall model: synthesize the
     * face=wall form by standing the flat floor model upright (rotateX90Up puts the old floor
     * face flush at z=16, the wall plane), then flushing any residual gap.
     */
    private void fruitWallModels() {
        JsonArray ids = mf.fruitWallSynth();
        if (ids == null) return;
        for (JsonElement idEl : ids) {
            String id = idEl.getAsString();
            JsonObject base = out.models.get(id);
            if (base == null || !base.has("elements")) continue;
            JsonObject wall = base.deepCopy();
            JsonArray els = wall.getAsJsonArray("elements");
            // BACKWARD 90° (top tips toward the wall), then flushed to z=0 — the wall plane of
            // pot wall models (apple_0_wall spans z0..7), stem at the wall, cluster facing out
            ModelOps.rotateX90(els);
            double minZ = Double.POSITIVE_INFINITY;
            for (JsonElement je : els) minZ = Math.min(minZ, je.getAsJsonObject().getAsJsonArray("from").get(2).getAsDouble());
            double dz = -minZ;
            if (Math.abs(dz) > 0.001) {
                for (JsonElement je : els) {
                    JsonObject e = je.getAsJsonObject();
                    for (String kk : new String[]{"from", "to"}) {
                        JsonArray a = e.getAsJsonArray(kk);
                        double z = a.get(2).getAsDouble() + dz;
                        JsonArray na = new JsonArray();
                        na.add(a.get(0)); na.add(a.get(1)); na.add(Math.round(z * 10000.0) / 10000.0);
                        e.add(kk, na);
                    }
                    if (e.has("rotation") && e.getAsJsonObject("rotation").has("origin")) {
                        JsonArray o = e.getAsJsonObject("rotation").getAsJsonArray("origin");
                        JsonArray no = new JsonArray();
                        no.add(o.get(0)); no.add(o.get(1));
                        no.add(Math.round((o.get(2).getAsDouble() + dz) * 10000.0) / 10000.0);
                        e.getAsJsonObject("rotation").add("origin", no);
                    }
                }
            }
            out.models.put(id + "_wall", wall);
        }
    }

    /**
     * port of generate_all.py:1488-1531 — lamp wall-mount models: optional -90° Y body rotation
     * with recenter translation, then a gap-filling box painted with the lamp's own stand texture.
     * Output "<base>_wallm".
     */
    private void lampMountModels() {
        JsonObject fixes = mf.lampMountFix();
        if (fixes == null) return;
        for (String base : fixes.keySet()) {
            JsonObject fx = fixes.getAsJsonObject(base);
            JsonObject wall = out.models.get(base + "_wall");
            if (wall == null || !wall.has("elements") || wall.getAsJsonArray("elements").size() == 0) {
                Log.warn("lamp wall model " + base + "_wall missing - skipping mount fix");
                continue;
            }
            JsonObject wm = wall.deepCopy();
            JsonArray els = wm.getAsJsonArray("elements");
            double rot = fx.get("rot").getAsDouble();
            if (rot != 0) {
                // pre-rotation x/z extents (:1497-1498)
                double preXmin = Double.POSITIVE_INFINITY, preXmax = Double.NEGATIVE_INFINITY;
                double preZmin = Double.POSITIVE_INFINITY;
                for (JsonElement je : els) {
                    JsonObject e = je.getAsJsonObject();
                    for (String kk : new String[]{"from", "to"}) {
                        JsonArray p = e.getAsJsonArray(kk);
                        preXmin = Math.min(preXmin, gd(p, 0));
                        preXmax = Math.max(preXmax, gd(p, 0));
                        preZmin = Math.min(preZmin, gd(p, 2));
                    }
                }
                // -90° about Y: (x,y,z) -> (16-z, y, x); faces e->s, s->w, w->n, n->e (:1499-1509)
                Map<String, String> fm = Map.of("east", "south", "south", "west",
                        "west", "north", "north", "east", "up", "up", "down", "down");
                for (JsonElement je : els) {
                    JsonObject e = je.getAsJsonObject();
                    JsonArray fr = e.getAsJsonArray("from"), to = e.getAsJsonArray("to");
                    double x0 = gd(fr, 0), y0 = gd(fr, 1), z0 = gd(fr, 2);
                    double x1 = gd(to, 0), y1 = gd(to, 1), z1 = gd(to, 2);
                    e.add("from", arr(round4(16 - z1), y0, round4(x0)));
                    e.add("to", arr(round4(16 - z0), y1, round4(x1)));
                    if (e.has("rotation")) {
                        JsonObject r = e.getAsJsonObject("rotation");
                        double ox = 8, oy = 8, oz = 8;
                        if (r.has("origin")) {
                            JsonArray o = r.getAsJsonArray("origin");
                            ox = gd(o, 0); oy = gd(o, 1); oz = gd(o, 2);
                        }
                        r.add("origin", arr(round4(16 - oz), oy, round4(ox)));
                        String ax = asStr(r.get("axis"));
                        if ("x".equals(ax)) {
                            r.addProperty("axis", "z");
                        } else if ("z".equals(ax)) {
                            r.addProperty("axis", "x");
                            r.addProperty("angle", -(r.has("angle") ? r.get("angle").getAsDouble() : 0.0));
                        }
                    }
                    if (e.has("faces")) e.add("faces", ModelOps.remapFaces(e.getAsJsonObject("faces"), fm));
                }
                // recenter: x back to the original x centre, z back to the original wall gap (:1510-1521)
                double postXmin = Double.POSITIVE_INFINITY, postXmax = Double.NEGATIVE_INFINITY;
                double postZmin = Double.POSITIVE_INFINITY;
                for (JsonElement je : els) {
                    JsonObject e = je.getAsJsonObject();
                    for (String kk : new String[]{"from", "to"}) {
                        JsonArray p = e.getAsJsonArray(kk);
                        postXmin = Math.min(postXmin, gd(p, 0));
                        postXmax = Math.max(postXmax, gd(p, 0));
                        postZmin = Math.min(postZmin, gd(p, 2));
                    }
                }
                double dx = (preXmin + preXmax) / 2 - (postXmin + postXmax) / 2;
                double dz = preZmin - postZmin;
                for (JsonElement je : els) {
                    JsonObject e = je.getAsJsonObject();
                    for (String kk : new String[]{"from", "to"}) {
                        JsonArray p = e.getAsJsonArray(kk);
                        sd(p, 0, round4(gd(p, 0) + dx));
                        sd(p, 2, round4(gd(p, 2) + dz));
                    }
                    JsonArray o = rotOrigin(e);
                    if (o != null) {
                        sd(o, 0, round4(gd(o, 0) + dx));
                        sd(o, 2, round4(gd(o, 2) + dz));
                    }
                }
            }
            // optional "pull": drag the whole body flush against the wall plane (z -> 0) so the
            // fix box meets the body with no visible seam (hanging lanterns float ~1-2px off)
            if (fx.has("pull") && fx.get("pull").getAsBoolean()) {
                double minZ = Double.POSITIVE_INFINITY;
                for (JsonElement je : els) {
                    JsonObject e = je.getAsJsonObject();
                    minZ = Math.min(minZ, gd(e.getAsJsonArray("from"), 2));
                }
                if (minZ != 0 && minZ != Double.POSITIVE_INFINITY) {
                    for (JsonElement je : els) {
                        JsonObject e = je.getAsJsonObject();
                        for (String kk : new String[]{"from", "to"}) {
                            JsonArray p = e.getAsJsonArray(kk);
                            sd(p, 2, round4(gd(p, 2) - minZ));
                        }
                        JsonArray o = rotOrigin(e);
                        if (o != null) sd(o, 2, round4(gd(o, 2) - minZ));
                    }
                }
            }
            // gap-filling box painted with the lowest element's north-face texture patch (:1522-1529)
            JsonObject low = null;
            double lowY = Double.POSITIVE_INFINITY;
            for (JsonElement je : els) { // Python min() keeps the FIRST minimal element
                JsonObject e = je.getAsJsonObject();
                double y = gd(e.getAsJsonArray("from"), 1);
                if (y < lowY) { lowY = y; low = e; }
            }
            try {
                JsonObject lowFaces = low.getAsJsonObject("faces");
                JsonObject lf = lowFaces.has("north") ? lowFaces.getAsJsonObject("north")
                        : lowFaces.entrySet().iterator().next().getValue().getAsJsonObject();
                JsonArray uv = lf.has("uv") ? lf.getAsJsonArray("uv").deepCopy() : arr(0, 0, 4, 4);
                JsonElement tex = lf.get("texture");
                double x0 = gd(fx.getAsJsonArray("box"), 0), y0 = gd(fx.getAsJsonArray("box"), 1);
                double x1 = gd(fx.getAsJsonArray("box"), 2), y1 = gd(fx.getAsJsonArray("box"), 3);
                double zd = gd(fx.getAsJsonArray("box"), 4);
                JsonObject box = new JsonObject();
                box.add("from", arr(x0, y0, 0.0));
                box.add("to", arr(x1, y1, round3(zd)));
                JsonObject bf = new JsonObject();
                for (String f : new String[]{"north", "south", "east", "west", "up", "down"}) {
                    JsonObject sf = new JsonObject(); // dict(_sf): uv then texture
                    sf.add("uv", uv.deepCopy());
                    sf.add("texture", tex);
                    bf.add(f, sf);
                }
                box.add("faces", bf);
                els.add(box);
                out.models.put(base + "_wallm", wm);
            } catch (Exception e) {
                Log.warn("lamp mount box for " + base + " failed: " + e);
            }
        }
    }

    // ---- connecting tables ------------------------------------------------------------------

    /** port of generate_all.py:1318-1322 _uvspan — map a world span into [0,16] uv, tiling. */
    private static double[] uvspan(double a, double b) {
        double k = Math.floor(a / 16.0);
        return new double[]{a - 16 * k, b - 16 * k};
    }

    /** port of generate_all.py:1323-1332 box_faces (face order up,down,north,south,east,west). */
    private static JsonObject boxFaces(double[] frm, double[] to, String t) {
        double[] ux = uvspan(frm[0], to[0]);
        double[] uz = uvspan(frm[2], to[2]);
        double[] uy = uvspan(frm[1], to[1]);
        double[] vy = {16 - uy[1], 16 - uy[0]};   // texture v runs downward from the top
        JsonObject f = new JsonObject();          // ModelOps.face = {"texture":t,"uv":[...]} like the Python
        f.add("up", ModelOps.face(t, ux[0], uz[0], ux[1], uz[1]));
        f.add("down", ModelOps.face(t, ux[0], uz[0], ux[1], uz[1]));
        f.add("north", ModelOps.face(t, ux[0], vy[0], ux[1], vy[1]));
        f.add("south", ModelOps.face(t, ux[0], vy[0], ux[1], vy[1]));
        f.add("east", ModelOps.face(t, uz[0], vy[0], uz[1], vy[1]));
        f.add("west", ModelOps.face(t, uz[0], vy[0], uz[1], vy[1]));
        return f;
    }

    /** port of generate_all.py:1333-1336 mk (cullface appended after texture/uv). */
    private static JsonObject mk(double[] frm, double[] to, String t, String cull) {
        JsonObject e = new JsonObject();
        e.add("from", arr(frm));
        e.add("to", arr(to));
        JsonObject faces = boxFaces(frm, to, t);
        if (cull != null) faces.getAsJsonObject(cull).addProperty("cullface", cull);
        e.add("faces", faces);
        return e;
    }

    /**
     * The tableFamilies tex refs were mangled+copied while the generator rewrote the source
     * largetable model (rewrite_tex_texdir :556-569 + copy_custom :539-546); the runtime records
     * NO model job for those sources, so re-derive the texture copy here: find the pack-relative
     * png whose mangled name matches the ref and run the same copy_custom. minecraft:/# refs
     * fall through to the embed pass like every other model texture.
     */
    private void ensureMangledTexture(Manifest.PackDef pk, String ref) {
        if (ref == null || !ref.startsWith(MODID + ":block/")) return;
        String mangled = ref.substring((MODID + ":block/").length());
        if (copiedTex.contains(mangled)) return;
        TexIndex ti = texIdx.get(pk.key);
        if (ti == null) return;
        for (String rel : ti.relset) {
            if (sanitizeTex(pk.prefix + rel.replace("/", "__")).equals(mangled)) {
                copyCustom(pk.key, rel, mangled);
                return;
            }
        }
        Log.warn("table family texture " + ref + " not found in installed '" + pk.key + "' pack");
    }

    /**
     * port of generate_all.py:1337-1402 — one connecting 1-cell table per wood family:
     * "&lt;tbid&gt;_top" always; style "overhang" adds "_edge"/"_corner" and the standalone
     * scaled inventory model (write_item_model :1375 — the -6..22 span exceeds 17); style
     * "flush" adds "_leg" and the explicit item-model literal (:1386-1388). Blockstates /
     * loot / recipes are static in the jar and NOT emitted. Families whose pack (matched by
     * id prefix) is not installed are skipped with one summary line.
     */
    private void connectingTables() {
        JsonObject fams = mf.tableFamilies();
        if (fams == null) return;
        Map<String, Integer> missing = new LinkedHashMap<>();
        int made = 0;
        for (String fam : fams.keySet()) {
            JsonObject info = fams.getAsJsonObject(fam);
            String prefix = info.has("prefix") ? asStr(info.get("prefix")) : "";
            if (prefix == null) prefix = "";
            Manifest.PackDef pk = null;               // family prefix -> pack (exact prefix match)
            for (Manifest.PackDef p : mf.packs) {
                if (prefix.equals(p.prefix)) { pk = p; break; }
            }
            if (pk == null || !scan.byPack.containsKey(pk.key)) {
                missing.merge(pk != null ? pk.key : "prefix '" + prefix + "'", 1, Integer::sum);
                continue;
            }
            String style = info.has("style") ? asStr(info.get("style")) : "flush";
            String tex0 = asStr(info.get("tex"));
            String legtex = info.has("legtex") ? asStr(info.get("legtex")) : tex0;
            String particle = asStr(info.get("particle"));
            String tbid = prefix + fam + "_table";    // :1340
            JsonObject tex = new JsonObject();        // :1341 key order 0, 1, particle
            tex.addProperty("0", tex0);
            tex.addProperty("1", legtex);
            tex.addProperty("particle", particle);
            ensureMangledTexture(pk, tex0);
            ensureMangledTexture(pk, legtex);
            ensureMangledTexture(pk, particle);
            // :1343-1345 — full 16x16 top slab y13..16, always drawn (connected tops tile)
            JsonObject topEl = mk(new double[]{0, 13, 0}, new double[]{16, 16, 16}, "#0", "up");
            JsonObject tm = new JsonObject();         // key order: ambientocclusion, textures, elements
            tm.addProperty("ambientocclusion", false);
            tm.add("textures", tex);
            JsonArray tEls = new JsonArray();
            tEls.add(topEl);
            tm.add("elements", tEls);
            out.models.put(tbid + "_top", tm);
            if ("overhang".equals(style)) {
                double ov = 6.0;                      // :1349 OV — tabletop overhang past the cell edge
                // :1351-1353 north edge overhang strip
                JsonObject edgeEl = mk(new double[]{0, 13, -ov}, new double[]{16, 16, 0}, "#0", null);
                JsonObject em = new JsonObject();
                em.addProperty("ambientocclusion", false);
                em.add("textures", tex);
                JsonArray eEls = new JsonArray();
                eEls.add(edgeEl);
                em.add("elements", eEls);
                out.models.put(tbid + "_edge", em);
                // :1357-1359 NW outer corner: overhang square + leg 4px out from the cell corner
                JsonArray cornerEls = new JsonArray();
                cornerEls.add(mk(new double[]{-ov, 13, -ov}, new double[]{0, 16, 0}, "#0", null));
                cornerEls.add(mk(new double[]{-3, 0, -3}, new double[]{-1, 14, -1}, "#1", null));
                JsonObject cm = new JsonObject();
                cm.addProperty("ambientocclusion", false);
                cm.add("textures", tex);
                cm.add("elements", cornerEls);
                out.models.put(tbid + "_corner", cm);
                // :1369-1375 inventory icon: the whole standalone table (top_el/edge_el SHARED
                // like the Python list; write_item_model deep-copies before scaling)
                JsonArray invEls = new JsonArray();
                invEls.add(topEl);
                invEls.add(edgeEl);
                invEls.add(mk(new double[]{0, 13, 16}, new double[]{16, 16, 16 + ov}, "#0", null));
                invEls.add(mk(new double[]{-ov, 13, 0}, new double[]{0, 16, 16}, "#0", null));
                invEls.add(mk(new double[]{16, 13, 0}, new double[]{16 + ov, 16, 16}, "#0", null));
                double[][] corners = {{-ov, -ov}, {16, -ov}, {-ov, 16}, {16, 16}};   // :1371-1372
                for (double[] c : corners) {
                    invEls.add(mk(new double[]{c[0], 13, c[1]}, new double[]{c[0] + ov, 16, c[1] + ov}, "#0", null));
                }
                double[][] legs = {{-3, -3}, {17, -3}, {-3, 17}, {17, 17}};          // :1373-1374
                for (double[] l : legs) {
                    invEls.add(mk(new double[]{l[0], 0, l[1]}, new double[]{l[0] + 2, 14, l[1] + 2}, "#1", null));
                }
                tableItemModels.put(tbid, ItemModels.writeItemModel(tbid, invEls, tex, null));
            } else {                                  // flush (heritage) :1377-1388
                JsonObject legEl = mk(new double[]{1, 0, 1}, new double[]{4, 13, 4}, "#1", null);
                JsonObject lm = new JsonObject();
                lm.addProperty("ambientocclusion", false);
                lm.add("textures", tex);
                JsonArray lEls = new JsonArray();
                lEls.add(legEl);
                lm.add("elements", lEls);
                out.models.put(tbid + "_leg", lm);
                JsonArray invEls = new JsonArray();   // :1384-1385 (top_el shared, legs fresh)
                invEls.add(topEl);
                invEls.add(mk(new double[]{1, 0, 1}, new double[]{4, 13, 4}, "#1", null));
                invEls.add(mk(new double[]{12, 0, 1}, new double[]{15, 13, 4}, "#1", null));
                invEls.add(mk(new double[]{1, 0, 12}, new double[]{4, 13, 15}, "#1", null));
                invEls.add(mk(new double[]{12, 0, 12}, new double[]{15, 13, 15}, "#1", null));
                JsonObject im = new JsonObject();     // :1386-1388 explicit literal (tex shared)
                im.addProperty("parent", "minecraft:block/block");
                im.addProperty("ambientocclusion", false);
                im.add("textures", tex);
                im.add("elements", invEls);
                JsonObject disp = new JsonObject();
                disp.add("gui", JsonParser.parseString(
                        "{\"rotation\":[30,225,0],\"translation\":[0,0,0],\"scale\":[0.625,0.625,0.625]}"));
                im.add("display", disp);
                tableItemModels.put(tbid, im);
            }
            made++;
        }
        for (Map.Entry<String, Integer> en : missing.entrySet()) {
            Log.info("pack '" + en.getKey() + "' not installed - " + en.getValue()
                    + " connecting table families skipped");
        }
        if (made > 0) Log.info("connecting tables: " + made + " families generated");
    }

    // ---- TP roll holder side variants -------------------------------------------------------

    /**
     * port of generate_all.py:1657-1701 ("maeflowers TP roll holder 2") — the pack's l/r variants
     * are geometry-identical to the centre one (only CIT display transforms differed), so derive
     * real corner variants from the CONVERTED base model: "&lt;id&gt;_left" is the base rotated
     * -90° (ccw) about Y, "&lt;id&gt;_right" +90° (cw) — the wall plate (z 0..2) lands flush on
     * the side-cell boundary (x 0..2 / 14..16) with no extra translation. The facing×side
     * blockstate referencing them is static in the jar; SideHolderBlock picks side=left/right
     * when a block with collision sits in the neighbouring cell.
     */
    private void tpSideModels() {
        JsonArray ids = mf.tpSideIds();
        if (ids == null) return;
        for (JsonElement je : ids) {
            String id = je.getAsString();
            JsonObject base = out.models.get(id);
            if (base == null) { // pack not installed / conversion failed — variants skipped too
                Log.warn("tp side holder base model " + id + " missing - side variants skipped");
                continue;
            }
            // the authored model hangs the roll 11px off the mounted wall on a long top arm —
            // push the whole assembly back so the ROLL presses against the wall (arm hides
            // inside it). side=right = the arm x-mirrored toward the other side wall; side=left
            // reuses the base model (blockstate maps left -> base).
            ModelOps.shiftElements(base.getAsJsonArray("elements"), 0, 0, -11.0);
            out.models.put(id + "_right", ModelOps.mirrorX(base));
        }
    }

    /**
     * Blanket overlays: the same model as the floor rug, dropped onto the mattress of the bed in
     * the cell below. The blanket layer is anchored where a deco bed frame goes (one cell above
     * the bed), so the rug's own floor plane sits a mattress-height too high until it is shifted.
     */
    private void blanketOnBedModels() {
        JsonObject bl = mf.blankets();
        if (bl == null || !bl.has("ids")) return;
        String suffix = bl.has("suffix") ? bl.get("suffix").getAsString() : "_onbed";
        double dy = bl.has("dy") ? bl.get("dy").getAsDouble() : -7.0;
        int n = 0;
        for (JsonElement je : bl.getAsJsonArray("ids")) {
            String id = je.getAsString();
            JsonObject base = out.models.get(id);
            if (base == null) continue; // marcraft not installed
            JsonObject onBed = base.deepCopy();
            if (onBed.has("elements") && onBed.get("elements").isJsonArray()) {
                ModelOps.shiftElements(onBed.getAsJsonArray("elements"), 0, dy, 0);
            }
            out.models.put(id + suffix, onBed);
            n++;
        }
        if (n > 0) Log.info("blanket bed overlays: " + n);
    }

    // ---- glass pass -------------------------------------------------------------------------

    /** tintindex of a glass face; no colour is registered for it, so it stays untinted. */
    public static final int GLASS_TINT = 77;
    private static final Pattern GLASS_VANILLA =
            Pattern.compile("(glass|water_still|water_flow|slime_block|honey_block\\w*|/ice)$");
    private final Map<String, BufferedImage> glassPngs = new HashMap<>();
    private final Map<String, Boolean> glassFaces = new HashMap<>();

    /**
     * port of generate_all.py "which faces are really glass". renderTypeFor marks a model
     * translucent as soon as one of its textures has a see-through pixel anywhere; shader packs
     * draw that layer as water/glass, so whole mirrors, lamps and chairs turned into ghosts.
     * Decide per face by the part of the texture it shows: glass faces get GLASS_TINT
     * (FineRotatedModel draws only those translucent), a model without any becomes cutout.
     */
    private void glassPass() {
        Pattern opaque = mf.raw.has("opaqueModels")
                ? Pattern.compile(mf.raw.get("opaqueModels").getAsString()) : null;
        int glass = 0, solid = 0;
        for (Map.Entry<String, JsonObject> en : out.models.entrySet()) {
            JsonObject m = en.getValue();
            if (!"minecraft:translucent".equals(asStr(m.get("render_type")))) continue;
            boolean any = false;
            if (m.has("elements") && (opaque == null || !opaque.matcher(en.getKey()).find())) {
                JsonObject tex = m.has("textures") ? m.getAsJsonObject("textures") : new JsonObject();
                JsonArray els = m.getAsJsonArray("elements").deepCopy(); // parts may share elements
                for (JsonElement je : els) {
                    JsonObject faces = je.getAsJsonObject().getAsJsonObject("faces");
                    if (faces == null) continue;
                    for (String side : faces.keySet()) {
                        JsonObject f = faces.getAsJsonObject(side);
                        if (isGlassFace(f, tex)) { f.addProperty("tintindex", GLASS_TINT); any = true; }
                    }
                }
                if (any) m.add("elements", els);
            }
            if (any) glass++;
            else { m.addProperty("render_type", "minecraft:cutout"); solid++; }
        }
        glassPngs.clear();
        glassFaces.clear();
        Log.info("glass models: " + glass + " | see-through texture but solid model: " + solid);
    }

    private boolean isGlassFace(JsonObject face, JsonObject textures) {
        String ref = asStr(face.get("texture"));
        for (int i = 0; i < 8 && ref != null && ref.startsWith("#"); i++) ref = asStr(textures.get(ref.substring(1)));
        if (ref == null || ref.startsWith("#")) return false;
        if (ref.startsWith("minecraft:") || ref.indexOf(':') < 0) return GLASS_VANILLA.matcher(ref).find();
        double[] uv = {0, 0, 16, 16};
        if (face.has("uv")) for (int i = 0; i < 4; i++) uv[i] = face.getAsJsonArray("uv").get(i).getAsDouble();
        final String r = ref;
        return glassFaces.computeIfAbsent(ref + java.util.Arrays.toString(uv), k -> {
            BufferedImage im = glassPngs.computeIfAbsent(r, q ->
                    ModelOps.readPng(out.files.get("textures/" + q.substring(q.indexOf(':') + 1) + ".png")));
            if (im == null) return false;
            int w = im.getWidth(), h = Math.min(w, im.getHeight());  // animated strips: the first frame
            int[] x = span(uv[0], uv[2], w), y = span(uv[1], uv[3], h);
            int part = 0, full = 0;
            for (int py = y[0]; py < y[1]; py++) for (int px = x[0]; px < x[1]; px++) {
                int a = im.getRGB(px, py) >>> 24;
                if (a > 229) full++; else if (a > 25) part++;
            }
            return part > 0 && part * 5 >= part + full;              // a fifth of what is visible
        });
    }

    /** Pixel range [from, to) that a uv span (0..16) covers in a texture n pixels long. */
    private static int[] span(double a, double b, int n) {
        double lo = Math.min(a * n / 16.0, b * n / 16.0), hi = Math.max(a * n / 16.0, b * n / 16.0);
        int p = Math.max(0, Math.min(n - 1, (int) Math.floor(lo + 0.01)));
        return new int[]{p, Math.max(p + 1, Math.min(n, (int) Math.ceil(hi - 0.01)))};
    }

    // ---- embed pass -------------------------------------------------------------------------

    /**
     * port of generate_all.py:2028-2060 — resolve every remaining minecraft: texture ref against
     * the installed BASE pack (scan.mcTextures) first, cit-root basename as last resort; hits are
     * copied into textures/block/bp/ and the ref rewritten to mizunodeco:block/bp/<sub>; misses
     * stay vanilla (that IS what the original pack setup displayed).
     */
    private void embedPass() {
        Map<String, String> embedded = new HashMap<>();
        int nfix = 0;
        // the Python globs models/**/*.json (:2081) — models/item included, so the connecting
        // table standalone item models get their minecraft: refs embedded too
        ArrayList<JsonObject> targets = new ArrayList<>(out.models.values());
        targets.addAll(tableItemModels.values());
        for (JsonObject model : targets) {
            JsonObject tex = model.has("textures") && model.get("textures").isJsonObject()
                    ? model.getAsJsonObject("textures") : null;
            if (tex == null || tex.size() == 0) continue;
            boolean changed = false;
            for (String k : new ArrayList<>(tex.keySet())) {
                String v = asStr(tex.get(k));
                if (v == null || v.startsWith("#")) continue;
                String nv = embedTex(v, embedded);
                if (!nv.equals(v)) {
                    tex.addProperty(k, nv);
                    changed = true;
                }
            }
            if (changed) nfix++;
        }
        long hits = embedded.values().stream().filter(v -> v.startsWith(MODID)).count();
        Log.info("basepack textures embedded: " + hits + " | models rewritten: " + nfix
                + " | unresolved vanilla refs kept: " + (embedded.size() - hits));
    }

    /** port of generate_all.py:2028-2047 _embed_tex. */
    private String embedTex(String ref, Map<String, String> embedded) {
        int c = ref.indexOf(':');
        String ns, path;
        if (c < 0 || c == ref.length() - 1) { // no ":" or empty path -> vanilla-dir style
            ns = "minecraft";
            path = ref;
        } else {
            ns = ref.substring(0, c);
            path = ref.substring(c + 1);
        }
        if (!ns.equals("minecraft")) return ref;
        String cachedRef = embedded.get(path);
        if (cachedRef != null) return cachedRef;
        byte[] src = scan.mcTextures.get(path + ".png"); // BASE pack first
        byte[] meta;
        if (src != null) {
            meta = scan.mcTextures.get(path + ".png.mcmeta");
        } else { // last-resort fallback: cit-root basename
            String bn = path.substring(path.lastIndexOf('/') + 1);
            src = scan.citFiles.get(bn + ".png");
            meta = scan.citFiles.get(bn + ".png.mcmeta");
        }
        if (src == null) {
            embedded.put(path, ref);
            return ref;
        }
        // MUST live under textures/block/ (block atlas); block/ prefix collapses, others flatten
        String sub = path.startsWith("block/") ? path.substring(6) : path.replace("/", "_");
        out.files.put("textures/block/bp/" + sub + ".png", ModelOps.ensurePng(src, "bp/" + sub));
        if (meta != null) out.files.put("textures/block/bp/" + sub + ".png.mcmeta", meta);
        String nv = MODID + ":block/bp/" + sub;
        embedded.put(path, nv);
        return nv;
    }

    // ---- serialization ----------------------------------------------------------------------

    /** Compact-serialize every model into files (Python json.dump(..., separators=(",",":"))). */
    private void serializeModels() {
        for (Map.Entry<String, JsonObject> en : out.models.entrySet()) {
            out.files.put("models/block/" + en.getKey() + ".json",
                    GSON.toJson(en.getValue()).getBytes(StandardCharsets.UTF_8));
        }
        // connecting-table standalone item models (generate_all.py:1375/:1386) — kind "table" is
        // skipped by ItemModels.emit, this is their only writer
        for (Map.Entry<String, JsonObject> en : tableItemModels.entrySet()) {
            out.files.put("models/item/" + en.getKey() + ".json",
                    GSON.toJson(en.getValue()).getBytes(StandardCharsets.UTF_8));
        }
    }
}
