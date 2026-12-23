package com.mizunodeco.client;

import com.mojang.blaze3d.platform.NativeImage;

/**
 * Smaller texture levels for lattices (metal garden chairs and tables, doilies, table runners). The game
 * averages the holes with the bars around them, and the result counts as solid: with shader packs,
 * which use these levels for cutout blocks too, a lattice closed up a few blocks away. Here each
 * pixel is open or solid in the proportion of the area it stands for, spread by an ordered pattern.
 */
public final class LatticeMips {
    private static final int MIN_HOLES = 10, MAX_HOLE_SIZE = 16;
    private static final int CLEAR = 26;    // alpha the cutout layer discards (0.1)
    private static final int[] PATTERN = {0, 8, 2, 10, 12, 4, 14, 6, 3, 11, 1, 9, 15, 7, 13, 5};

    private LatticeMips() {}

    public static void keepHoles(NativeImage[] levels) {
        if (levels.length < 2 || !isLattice(levels[0])) return;
        NativeImage src = levels[0];
        for (int n = 1; n < levels.length; n++) {
            NativeImage dst = levels[n];
            int size = 1 << n;
            for (int y = 0; y < dst.getHeight(); y++) {
                for (int x = 0; x < dst.getWidth(); x++) {
                    int solid = 0, r = 0, g = 0, b = 0;
                    for (int sy = y * size; sy < (y + 1) * size; sy++) {
                        for (int sx = x * size; sx < (x + 1) * size; sx++) {
                            int c = src.getPixelRGBA(sx, sy);
                            if (c >>> 24 < CLEAR) continue;
                            solid++;
                            r += c & 255; g += c >> 8 & 255; b += c >> 16 & 255;
                        }
                    }
                    boolean open = solid * 16 <= (PATTERN[(y & 3) * 4 + (x & 3)] + 0.5) * size * size;
                    if (solid == 0) dst.setPixelRGBA(x, y, 0);
                    else dst.setPixelRGBA(x, y, (open ? 0 : 0xFF000000) | b / solid << 16 | g / solid << 8 | r / solid);
                }
            }
        }
    }

    /** Fully solid or fully clear pixels only, with many small holes closed in on all sides. */
    private static boolean isLattice(NativeImage img) {
        int w = img.getWidth(), h = img.getHeight();
        if (w * h > 128 * 128) return false;
        boolean[] seen = new boolean[w * h];
        for (int i = 0; i < seen.length; i++) {
            int a = img.getPixelRGBA(i % w, i / w) >>> 24;
            if (a >= CLEAR && a < 250) return false;
            seen[i] = a >= CLEAR;
        }
        int[] stack = new int[w * h];
        int holes = 0;
        for (int i = 0; i < seen.length; i++) {
            if (seen[i]) continue;
            int top = 0, n = 0;
            boolean edge = false;
            stack[top++] = i;
            seen[i] = true;
            while (top > 0) {
                int q = stack[--top], x = q % w, y = q / w;
                n++;
                if (x == 0 || y == 0 || x == w - 1 || y == h - 1) edge = true;
                if (x > 0 && !seen[q - 1]) { seen[q - 1] = true; stack[top++] = q - 1; }
                if (x < w - 1 && !seen[q + 1]) { seen[q + 1] = true; stack[top++] = q + 1; }
                if (y > 0 && !seen[q - w]) { seen[q - w] = true; stack[top++] = q - w; }
                if (y < h - 1 && !seen[q + w]) { seen[q + w] = true; stack[top++] = q + w; }
            }
            if (!edge && n <= MAX_HOLE_SIZE && ++holes >= MIN_HOLES) return true;
        }
        return false;
    }
}
