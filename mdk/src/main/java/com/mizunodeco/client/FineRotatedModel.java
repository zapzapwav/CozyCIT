package com.mizunodeco.client;

import com.mizunodeco.DecoBlock;

import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.model.BakedModelWrapper;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.minecraft.client.resources.model.BakedModel;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Rotates a block's baked quads by FINE * 22.5° around the cell's vertical axis (the vanilla-sign
 * 16-direction steps DecoBlock's sneak-rotate cycles through). fine == 0 delegates untouched, so
 * unrotated blocks render exactly as before. Rotated quads are returned as unculled general quads
 * (their faces no longer align with the grid) and cached per block state.
 *
 * The rotation matches blockstate y-rotation semantics: positive = clockwise seen from above.
 */
public class FineRotatedModel extends BakedModelWrapper<BakedModel> {

    private final Map<BlockState, List<BakedQuad>> cache = new ConcurrentHashMap<>();

    public FineRotatedModel(BakedModel original) { super(original); }

    private static int fineOf(BlockState state) {
        return state != null && state.hasProperty(DecoBlock.FINE) ? state.getValue(DecoBlock.FINE) : 0;
    }

    @Override
    public List<BakedQuad> getQuads(BlockState state, Direction side, RandomSource rand) {
        if (fineOf(state) == 0) return super.getQuads(state, side, rand);
        if (side != null) return List.of();
        return cache.computeIfAbsent(state, s -> rotateAll(s, rand, null, null));
    }

    @Override
    public List<BakedQuad> getQuads(BlockState state, Direction side, RandomSource rand, ModelData data, RenderType renderType) {
        if (fineOf(state) == 0) return super.getQuads(state, side, rand, data, renderType);
        if (side != null) return List.of();
        return cache.computeIfAbsent(state, s -> rotateAll(s, rand, data, renderType));
    }

    private List<BakedQuad> rotateAll(BlockState state, RandomSource rand, ModelData data, RenderType renderType) {
        float angle = (float) Math.toRadians(22.5 * fineOf(state));
        List<BakedQuad> out = new ArrayList<>();
        Direction[] sides = { null, Direction.DOWN, Direction.UP, Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST };
        for (Direction d : sides) {
            rand.setSeed(42L);
            List<BakedQuad> in = data != null
                    ? super.getQuads(state, d, rand, data, renderType)
                    : super.getQuads(state, d, rand);
            for (BakedQuad q : in) out.add(rotateQuad(q, angle));
        }
        return out;
    }

    /** Positive angle = clockwise from above, matching blockstate y-rotations. */
    static BakedQuad rotateQuad(BakedQuad q, float angle) {
        float cos = (float) Math.cos(angle), sin = (float) Math.sin(angle);
        int[] v = q.getVertices().clone();
        float nxSum = 0, nySum = 0, nzSum = 0;
        for (int i = 0; i < 4; i++) {
            int o = i * 8;
            float x = Float.intBitsToFloat(v[o]) - 0.5f;
            float z = Float.intBitsToFloat(v[o + 2]) - 0.5f;
            v[o]     = Float.floatToRawIntBits(0.5f + x * cos - z * sin);
            v[o + 2] = Float.floatToRawIntBits(0.5f + x * sin + z * cos);
            int packed = v[o + 7];
            float nx = ((byte) (packed & 0xFF)) / 127.0f;
            float ny = ((byte) ((packed >> 8) & 0xFF)) / 127.0f;
            float nz = ((byte) ((packed >> 16) & 0xFF)) / 127.0f;
            float rx = nx * cos - nz * sin;
            float rz = nx * sin + nz * cos;
            v[o + 7] = (packed & 0xFF000000)
                    | (((byte) (rx * 127)) & 0xFF)
                    | ((((byte) (ny * 127)) & 0xFF) << 8)
                    | ((((byte) (rz * 127)) & 0xFF) << 16);
            nxSum += rx; nySum += ny; nzSum += rz;
        }
        Direction nearest = Direction.getNearest(nxSum, nySum, nzSum);
        return new BakedQuad(v, q.getTintIndex(), nearest, q.getSprite(), q.isShade());
    }
}
