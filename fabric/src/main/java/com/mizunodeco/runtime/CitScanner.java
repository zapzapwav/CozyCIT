package com.mizunodeco.runtime;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Scans the game's {@code resourcepacks} folder (zips and folders) and reads everything the
 * runtime converter needs into memory. NOTHING from a pack is ever shipped with the mod — the
 * player installs the pack themselves and this only reads it at runtime, exactly like OptiFine
 * would.
 *
 * Two kinds of packs contribute:
 * <ul>
 *   <li>CIT furniture packs (have an {@code assets/minecraft/optifine/cit/} directory) — each is
 *       classified against the manifest's per-pack fingerprints (a set of characteristic
 *       .properties basenames) and lands in {@link Result#byPack} under its pack key
 *       ("mizuno", "hanana", ...). Unrecognized CIT packs are ignored with a warning;</li>
 *   <li>regular base packs (NO cit directory) — provide overriding
 *       {@code assets/minecraft/textures/} sheets in the merged {@link Result#mcTextures}. Port
 *       of the generator's basepack-first texture embed (generate_all.py:2013-2047): the base
 *       pack's file wins over a same-named file inside a CIT pack, which is only a last-resort
 *       fallback.</li>
 * </ul>
 */
public final class CitScanner {

    /** The files contributed by ONE classified CIT pack. */
    public static final class PackFiles {
        /** Path relative to {@code assets/minecraft/optifine/cit/} -> raw bytes. */
        public final Map<String, byte[]> citFiles = new LinkedHashMap<>();
        /** Properties basename without ".properties" -> raw file text. */
        public final Map<String, String> propsByName = new LinkedHashMap<>();
        /** Path relative to {@code assets/minecraft/textures/} -> raw bytes, THIS pack only. */
        public final Map<String, byte[]> texFiles = new LinkedHashMap<>();
        /** The pack's own cover (pack.png), or null. */
        public byte[] cover;
    }

    public static final class Result {
        /** Mizuno pack view: path relative to {@code assets/minecraft/optifine/cit/} -> bytes. */
        public final Map<String, byte[]> citFiles = new LinkedHashMap<>();
        /**
         * MERGED view across all packs: path relative to {@code assets/minecraft/textures/} ->
         * bytes; base (non-CIT) packs win, CIT packs are last-resort (embed pass input).
         */
        public final Map<String, byte[]> mcTextures = new LinkedHashMap<>();
        /** Mizuno pack view: properties basename without ".properties" -> raw file text. */
        public final Map<String, String> propsByName = new LinkedHashMap<>();
        /** pack key ("mizuno", "hanana", ...) -> that installed pack's files. */
        public final Map<String, PackFiles> byPack = new LinkedHashMap<>();
    }

    private static final String CIT_DIR = "assets/minecraft/optifine/cit/";
    private static final String TEX_DIR = "assets/minecraft/textures/";

    /** Minimum fingerprint hits for a CIT pack to be classified as a supported pack. */
    private static final int MIN_FINGERPRINT_SCORE = 3;

    private CitScanner() {}

    /** One scanned pack, with entry paths normalised so they start at {@code assets/}. */
    private static final class PackData {
        final String name;
        final Map<String, byte[]> cit = new LinkedHashMap<>();
        final Map<String, byte[]> tex = new LinkedHashMap<>();
        byte[] cover;
        PackData(String name) { this.name = name; }
        boolean hasCit() { return !cit.isEmpty(); }
    }

    /** Legacy single-pack entry point: every CIT pack is treated as the Mizuno pack. */
    public static Result scan(Path resourcepacksDir) {
        return scan(resourcepacksDir, null);
    }

    /**
     * Pack-aware scan: each CIT-containing pack is classified by counting how many of each
     * manifest {@link Manifest.PackDef#fingerprint} basenames exist among its .properties files;
     * the best score (>= {@value #MIN_FINGERPRINT_SCORE}) wins. Ties and unmatched packs are
     * skipped with a warning. Multiple installed packs of the same key: first (by sorted
     * filename) wins.
     */
    public static Result scan(Path resourcepacksDir, Manifest mf) {
        Result out = new Result();
        List<PackData> packs = new ArrayList<>();
        if (resourcepacksDir == null || !Files.isDirectory(resourcepacksDir)) {
            Log.warn("resourcepacks directory not found: " + resourcepacksDir);
            return out;
        }
        List<Path> candidates = new ArrayList<>();
        try (Stream<Path> list = Files.list(resourcepacksDir)) {
            candidates.addAll(list.toList());
        } catch (IOException e) {
            Log.warn("cannot list resourcepacks: " + e);
            return out;
        }
        // sorted filename order for determinism ("first pack found wins" is then stable)
        candidates.sort(Comparator.comparing(p -> p.getFileName().toString().toLowerCase(Locale.ROOT)));

        for (Path p : candidates) {
            try {
                PackData pd = null;
                if (Files.isDirectory(p)) pd = readFolder(p);
                else if (p.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".zip")) pd = readZip(p);
                if (pd != null && (pd.hasCit() || !pd.tex.isEmpty())) {
                    packs.add(pd);
                    Log.info("found pack " + pd.name + " (cit entries: " + pd.cit.size()
                            + ", minecraft textures: " + pd.tex.size() + ")");
                }
            } catch (Exception e) {
                Log.warn("failed reading pack " + p.getFileName() + ": " + e);
            }
        }

        // classify each CIT pack against the manifest fingerprints; first pack per key wins.
        // A CIT pack that fails classification is NOT dropped: the regular Mizuno base pack
        // carries a small incidental cit dir, and its textures are what the embed pass needs —
        // demote such packs to texture-only contributors (base-pack priority tier).
        List<PackData> textureOnly = new ArrayList<>();
        for (PackData pd : packs) {
            if (!pd.hasCit()) continue;
            String key = classify(pd, mf);
            if (key == null) {   // classify() already warned
                textureOnly.add(pd);
                continue;
            }
            if (out.byPack.containsKey(key)) {
                Log.warn("pack " + pd.name + " ignored: a '" + key + "' pack is already installed");
                textureOnly.add(pd);
                continue;
            }
            PackFiles pf = new PackFiles();
            pf.citFiles.putAll(pd.cit);
            pf.texFiles.putAll(pd.tex);
            pf.cover = pd.cover;
            for (Map.Entry<String, byte[]> e : pd.cit.entrySet()) {
                String path = e.getKey();
                if (!path.endsWith(".properties")) continue;
                String base = path.substring(path.lastIndexOf('/') + 1);
                base = base.substring(0, base.length() - ".properties".length());
                pf.propsByName.putIfAbsent(base, new String(e.getValue(), StandardCharsets.UTF_8));
            }
            out.byPack.put(key, pf);
            Log.info("pack " + pd.name + " classified as '" + key + "' (cit entries: "
                    + pf.citFiles.size() + ", " + pf.propsByName.size() + " properties)");
        }

        // mcTextures priority: NON-CIT packs (the regular base packs) and demoted texture-only
        // packs first, classified CIT packs last-resort — port of generate_all.py:2033-2036.
        for (PackData pd : packs) {
            if (pd.hasCit()) continue;
            for (Map.Entry<String, byte[]> e : pd.tex.entrySet()) out.mcTextures.putIfAbsent(e.getKey(), e.getValue());
        }
        for (PackData pd : textureOnly) {
            for (Map.Entry<String, byte[]> e : pd.tex.entrySet()) out.mcTextures.putIfAbsent(e.getKey(), e.getValue());
        }
        for (PackFiles pf : out.byPack.values()) {
            for (Map.Entry<String, byte[]> e : pf.texFiles.entrySet()) out.mcTextures.putIfAbsent(e.getKey(), e.getValue());
        }

        // legacy merged fields = the MIZUNO pack's view (bulk cit copy, embed fallback, callers)
        PackFiles mizuno = out.byPack.get("mizuno");
        if (mizuno != null) {
            out.citFiles.putAll(mizuno.citFiles);
            out.propsByName.putAll(mizuno.propsByName);
        }

        Log.info("scan complete: " + packs.size() + " pack(s), classified: " + out.byPack.keySet()
                + ", " + out.mcTextures.size() + " minecraft textures");
        return out;
    }

    /**
     * Classifies one CIT pack by fingerprint overlap: for each manifest pack, count how many of
     * its fingerprint .properties basenames exist in this pack; best score wins if >=
     * {@value #MIN_FINGERPRINT_SCORE} and unambiguous. Returns the pack key or null (warned).
     * Without a manifest (legacy call) every CIT pack is treated as "mizuno".
     */
    private static String classify(PackData pd, Manifest mf) {
        if (mf == null || mf.packs.isEmpty()) return "mizuno";
        Set<String> basenames = new HashSet<>();
        for (String path : pd.cit.keySet()) {
            if (!path.endsWith(".properties")) continue;
            String base = path.substring(path.lastIndexOf('/') + 1);
            basenames.add(base.substring(0, base.length() - ".properties".length()));
        }
        String best = null;
        int bestScore = 0;
        boolean tie = false;
        for (Manifest.PackDef p : mf.packs) {
            int score = 0;
            for (String f : p.fingerprint) if (basenames.contains(f)) score++;
            if (score > bestScore) {
                best = p.key;
                bestScore = score;
                tie = false;
            } else if (score == bestScore && score > 0) {
                tie = true;
            }
        }
        if (bestScore < MIN_FINGERPRINT_SCORE) {
            Log.warn("CIT pack " + pd.name + " matches no supported pack fingerprint (best score "
                    + bestScore + ") - demoted to texture-only base pack");
            return null;
        }
        if (tie) {
            Log.warn("CIT pack " + pd.name + " matches multiple pack fingerprints equally (score "
                    + bestScore + ") - demoted to texture-only base pack");
            return null;
        }
        return best;
    }

    // ---------------------------------------------------------------- pack readers

    private static PackData readZip(Path zip) throws IOException {
        PackData pd = new PackData(zip.getFileName().toString());
        try (ZipFile zf = new ZipFile(zip.toFile())) {
            for (ZipEntry e : zf.stream().toList()) {
                if (e.isDirectory()) continue;
                if (isCover(e.getName())) {
                    try (InputStream in = zf.getInputStream(e)) { pd.cover = readAll(in); }
                    continue;
                }
                String rel = normalize(e.getName());
                if (rel == null) continue;
                try (InputStream in = zf.getInputStream(e)) {
                    store(pd, rel, readAll(in));
                }
            }
        }
        return pd;
    }

    private static PackData readFolder(Path dir) throws IOException {
        PackData pd = new PackData(dir.getFileName().toString());
        // quick reject: no assets tree at all
        if (!Files.isDirectory(dir.resolve("assets")) && !Files.isDirectory(dir)) return pd;
        try (Stream<Path> walk = Files.walk(dir)) {
            for (Path p : walk.toList()) {
                if (Files.isDirectory(p)) continue;
                String name = dir.relativize(p).toString().replace('\\', '/');
                if (isCover(name)) { pd.cover = Files.readAllBytes(p); continue; }
                String rel = normalize(name);
                if (rel == null) continue;
                store(pd, rel, Files.readAllBytes(p));
            }
        }
        return pd;
    }

    /** pack.png at the top of the pack, or inside the one wrapper folder some downloads have. */
    private static boolean isCover(String name) {
        return name.equals("pack.png") || name.endsWith("/pack.png") && name.indexOf('/') == name.lastIndexOf('/');
    }

    /**
     * Normalises an entry path so it begins at "assets/minecraft/..." even when the zip has a
     * wrapper folder (common with downloaded packs); returns null for entries we don't need.
     */
    private static String normalize(String name) {
        int idx = name.indexOf("assets/minecraft/");
        if (idx < 0) return null;
        String rel = name.substring(idx);
        return (rel.startsWith(CIT_DIR) || rel.startsWith(TEX_DIR)) ? rel : null;
    }

    private static void store(PackData pd, String rel, byte[] data) {
        if (rel.startsWith(CIT_DIR)) pd.cit.putIfAbsent(rel.substring(CIT_DIR.length()), data);
        else if (rel.startsWith(TEX_DIR)) pd.tex.putIfAbsent(rel.substring(TEX_DIR.length()), data);
    }

    private static byte[] readAll(InputStream in) throws IOException {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
        return bos.toByteArray();
    }
}
