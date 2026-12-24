package com.mizunodeco.client;

import com.mizunodeco.DecoBlock;
import com.mizunodeco.runtime.ModelPipeline;

import net.fabricmc.fabric.api.renderer.v1.RendererAccess;
import net.fabricmc.fabric.api.renderer.v1.material.BlendMode;
import net.fabricmc.fabric.api.renderer.v1.material.MaterialFinder;
import net.fabricmc.fabric.api.renderer.v1.material.RenderMaterial;
import net.fabricmc.fabric.api.renderer.v1.mesh.QuadEmitter;
import net.fabricmc.fabric.api.renderer.v1.render.RenderContext;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.block.model.ItemOverrides;
import net.minecraft.client.renderer.block.model.ItemTransforms;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

/**
 * Rotates a block's baked quads by FINE * 22.5° around the cell's vertical axis (the vanilla-sign
 * 16-direction steps DecoBlock's sneak-rotate cycles through). fine == 0 delegates untouched, so
 * unrotated blocks render exactly as before. Rotated quads are returned as unculled general quads
 * (their faces no longer align with the grid) and cached per block state.
 *
 * Implements the plain vanilla BakedModel interface (not ForwardingBakedModel) on purpose: Indigo
 * then treats it as a vanilla model and builds chunk geometry from THIS getQuads, so the rotation
 * is never bypassed (blocks with glass faces emit these same quads themselves). The rotation matches blockstate y-rotation semantics: positive = clockwise
 * seen from above.
 */
public class FineRotatedModel implements BakedModel {

    private final BakedModel delegate;
    private final Map<BlockState, List<BakedQuad>> cache = new ConcurrentHashMap<>();

    /** The block has glass faces (marked by ModelPipeline.glassPass). */
    private final boolean glass;

    public FineRotatedModel(BakedModel delegate, boolean glass) { this.delegate = delegate; this.glass = glass; }

    private static final Direction[] SIDES = { null, Direction.DOWN, Direction.UP, Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST };

    // ---- blocks with glass: only the glass itself goes to the translucent layer, which shader
    // packs draw like water. Layers are per block on Fabric, so this needs the renderer API; all
    // other blocks, and games without a renderer for it, stay with the plain getQuads below.

    @Override
    public boolean isVanillaAdapter() { return !glass || RendererAccess.INSTANCE.getRenderer() == null; }

    @Override
    public void emitBlockQuads(BlockAndTintGetter level, BlockState state, BlockPos pos, Supplier<RandomSource> random, RenderContext context) {
        MaterialFinder finder = RendererAccess.INSTANCE.getRenderer().materialFinder();
        RenderMaterial solid = finder.clear().blendMode(BlendMode.CUTOUT).find();
        RenderMaterial clear = finder.clear().blendMode(BlendMode.TRANSLUCENT).find();
        QuadEmitter emitter = context.getEmitter();
        for (Direction side : SIDES)
            for (BakedQuad q : getQuads(state, side, random.get()))
                emitter.fromVanilla(q, q.getTintIndex() == ModelPipeline.GLASS_TINT ? clear : solid, side).emit();
    }

    private static int fineOf(BlockState state) {
        return state != null && state.hasProperty(DecoBlock.FINE) ? state.getValue(DecoBlock.FINE) : 0;
    }

    @Override
    public List<BakedQuad> getQuads(BlockState state, Direction side, RandomSource rand) {
        if (fineOf(state) == 0) return delegate.getQuads(state, side, rand);
        if (side != null) return List.of();
        return cache.computeIfAbsent(state, s -> {
            float angle = (float) Math.toRadians(22.5 * fineOf(s));
            List<BakedQuad> out = new ArrayList<>();
            for (Direction d : SIDES) {
                rand.setSeed(42L);
                for (BakedQuad q : delegate.getQuads(s, d, rand)) out.add(rotateQuad(q, angle));
            }
            return out;
        });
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

    @Override public boolean useAmbientOcclusion() { return delegate.useAmbientOcclusion(); }
    @Override public boolean isGui3d() { return delegate.isGui3d(); }
    @Override public boolean usesBlockLight() { return delegate.usesBlockLight(); }
    @Override public boolean isCustomRenderer() { return delegate.isCustomRenderer(); }
    @Override public TextureAtlasSprite getParticleIcon() { return delegate.getParticleIcon(); }
    @Override public ItemTransforms getTransforms() { return delegate.getTransforms(); }
    @Override public ItemOverrides getOverrides() { return delegate.getOverrides(); }
}
