package com.mizunodeco.runtime;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import javax.imageio.ImageIO;

/**
 * Turns each installed pack's own cover (pack.png) into a small texture for the pack tabs. The
 * picture is read from the player's copy of the pack, like everything else, and never shipped.
 */
public final class PackCovers {
    /** Side of the generated texture. */
    public static final int SIZE = 64;
    /** A cover whose brightness varies less than this (0-255) shows nothing at tab size as it is. */
    private static final double MIN_CONTRAST = 6;

    private static final Set<String> shared = new HashSet<>();

    private PackCovers() {}

    /** Path under assets/mizunodeco/ of the cover of this pack key. */
    public static String path(String key) { return "textures/gui/pack/" + key + ".png"; }

    public static boolean has(String key) { return CitFurniture.generatedFiles().containsKey(path(key)); }

    /** True when another installed pack has the very same cover, so it does not tell them apart. */
    public static boolean isShared(String key) { return shared.contains(key); }

    static void emit(CitScanner.Result scan, Map<String, byte[]> files) {
        Map<Integer, String> seen = new HashMap<>();
        for (Map.Entry<String, CitScanner.PackFiles> e : scan.byPack.entrySet()) {
            if (e.getValue().cover == null) continue;
            try {
                BufferedImage src = ImageIO.read(new ByteArrayInputStream(e.getValue().cover));
                if (src == null) continue;
                int[] px = shrink(src);
                if (contrast(px) < MIN_CONTRAST) {
                    // a very faint drawing (Bay CITs: near-white lines on white): bring it out
                    if (!stretch(src = argb(src))) continue;
                    px = shrink(src);
                }
                BufferedImage out = new BufferedImage(SIZE, SIZE, BufferedImage.TYPE_INT_ARGB);
                out.setRGB(0, 0, SIZE, SIZE, px, 0, SIZE);
                ByteArrayOutputStream png = new ByteArrayOutputStream();
                ImageIO.write(out, "png", png);
                files.put(path(e.getKey()), png.toByteArray());
                files.put(path(e.getKey()) + ".mcmeta",
                        "{\"texture\":{\"blur\":true,\"clamp\":true}}".getBytes(StandardCharsets.UTF_8));
                String twin = seen.putIfAbsent(Arrays.hashCode(px), e.getKey());
                if (twin != null) { shared.add(twin); shared.add(e.getKey()); }
            } catch (Exception ex) {
                Log.warn("cover of pack '" + e.getKey() + "' not readable: " + ex);
            }
        }
    }

    private static BufferedImage argb(BufferedImage src) {
        BufferedImage out = new BufferedImage(src.getWidth(), src.getHeight(), BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < src.getHeight(); y++) for (int x = 0; x < src.getWidth(); x++) out.setRGB(x, y, src.getRGB(x, y));
        return out;
    }

    /** Spreads the picture's darkest..lightest channel value over 0..255; false when it is one flat colour. */
    private static boolean stretch(BufferedImage im) {
        int lo = 255, hi = 0;
        for (int y = 0; y < im.getHeight(); y++) for (int x = 0; x < im.getWidth(); x++) {
            int c = im.getRGB(x, y);
            if (c >>> 24 < 128) continue;
            for (int sh = 0; sh <= 16; sh += 8) { int v = c >> sh & 255; lo = Math.min(lo, v); hi = Math.max(hi, v); }
        }
        if (hi - lo < 4) return false;
        for (int y = 0; y < im.getHeight(); y++) for (int x = 0; x < im.getWidth(); x++) {
            int c = im.getRGB(x, y), out = c & 0xFF000000;
            for (int sh = 0; sh <= 16; sh += 8) out |= Math.max(0, Math.min(255, ((c >> sh & 255) - lo) * 255 / (hi - lo))) << sh;
            im.setRGB(x, y, out);
        }
        return true;
    }

    /** Averages every source pixel into the SIZE x SIZE picture (alpha-weighted), any source size. */
    private static int[] shrink(BufferedImage src) {
        int w = src.getWidth(), h = src.getHeight();
        int[] out = new int[SIZE * SIZE];
        for (int y = 0; y < SIZE; y++) for (int x = 0; x < SIZE; x++) {
            int x0 = x * w / SIZE, x1 = Math.max(x0 + 1, (x + 1) * w / SIZE);
            int y0 = y * h / SIZE, y1 = Math.max(y0 + 1, (y + 1) * h / SIZE);
            long a = 0, r = 0, g = 0, b = 0;
            for (int sy = y0; sy < y1; sy++) for (int sx = x0; sx < x1; sx++) {
                int c = src.getRGB(sx, sy), ca = c >>> 24;
                a += ca; r += (c >> 16 & 255) * ca; g += (c >> 8 & 255) * ca; b += (c & 255) * ca;
            }
            if (a > 0) out[y * SIZE + x] = (int) (a / ((x1 - x0) * (y1 - y0))) << 24 | (int) (r / a) << 16 | (int) (g / a) << 8 | (int) (b / a);
        }
        return out;
    }

    /** Standard deviation of brightness, transparent pixels counting as black. */
    private static double contrast(int[] px) {
        double sum = 0, sq = 0;
        for (int c : px) {
            double l = (0.3 * (c >> 16 & 255) + 0.59 * (c >> 8 & 255) + 0.11 * (c & 255)) * (c >>> 24) / 255;
            sum += l; sq += l * l;
        }
        return Math.sqrt(Math.max(0, sq / px.length - sum / px.length * (sum / px.length)));
    }
}
