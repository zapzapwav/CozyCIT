package com.mizunodeco.runtime;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Set;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.metadata.MetadataSectionSerializer;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraft.server.packs.resources.IoSupplier;
import net.minecraft.world.flag.FeatureFlagSet;

/**
 * An in-memory resource pack serving the blockstates/models/textures that the runtime
 * {@code ModelPipeline} derived from the player's own installed CIT pack. Nothing here is stored
 * on disk or shipped with the mod.
 *
 * File keys are paths under {@code assets/mizunodeco/}, e.g. {@code models/block/bed_0.json} or
 * {@code textures/block/bp/oak_planks.png} (plus {@code .png.mcmeta} companions) — exactly the
 * ResourceLocation path form the resource manager asks for.
 */
public final class GeneratedPack implements PackResources {

    public static final String ID = "mizunodeco_generated";
    private static final String NS = "mizunodeco";

    /** 1.20.1 client resource format; served for any code path that reads pack.mcmeta raw. */
    private static final int PACK_FORMAT = 15;
    private static final byte[] PACK_MCMETA =
            ("{\"pack\":{\"pack_format\":" + PACK_FORMAT + ",\"description\":\"Cozy CIT (generated)\"}}")
                    .getBytes(StandardCharsets.UTF_8);

    private final String id;
    private final Map<String, byte[]> files;

    public GeneratedPack(String id, Map<String, byte[]> files) {
        this.id = id;
        this.files = files;
    }

    /** Builds a Pack entry that the resource loader can enable (always on, top of the stack). */
    public static Pack asPack(Map<String, byte[]> files) {
        Pack.ResourcesSupplier supplier = packId -> new GeneratedPack(packId, files);
        Pack.Info info = new Pack.Info(
                Component.literal("Furniture generated from your installed CIT pack"),
                PACK_FORMAT, FeatureFlagSet.of());
        return Pack.create(ID, Component.literal("Cozy CIT (generated)"), true, supplier, info,
                PackType.CLIENT_RESOURCES, Pack.Position.TOP, true, PackSource.BUILT_IN);
    }

    @Override
    public IoSupplier<InputStream> getRootResource(String... path) {
        if (path.length == 1 && "pack.mcmeta".equals(path[0])) {
            return () -> new ByteArrayInputStream(PACK_MCMETA);
        }
        return null;
    }

    @Override
    public IoSupplier<InputStream> getResource(PackType type, ResourceLocation id) {
        if (type != PackType.CLIENT_RESOURCES || !NS.equals(id.getNamespace())) return null;
        byte[] data = files.get(id.getPath());
        return data == null ? null : () -> new ByteArrayInputStream(data);
    }

    @Override
    public void listResources(PackType type, String namespace, String prefix, ResourceOutput out) {
        if (type != PackType.CLIENT_RESOURCES || !NS.equals(namespace)) return;
        // vanilla prefix semantics: a directory path without trailing slash ("" = everything).
        // Atlas population lists prefix "textures", model discovery "models" — keys are stored in
        // exactly that ResourceLocation path form, so a plain directory-prefix match suffices.
        String dirPrefix = prefix.isEmpty() ? "" : prefix.endsWith("/") ? prefix : prefix + "/";
        for (Map.Entry<String, byte[]> e : files.entrySet()) {
            String key = e.getKey();
            if (!key.startsWith(dirPrefix)) continue;
            ResourceLocation rl = ResourceLocation.tryBuild(NS, key);
            if (rl == null) {
                Log.warn("generated file with invalid resource path skipped: " + key);
                continue;
            }
            byte[] data = e.getValue();
            out.accept(rl, () -> new ByteArrayInputStream(data));
        }
    }

    @Override
    public Set<String> getNamespaces(PackType type) {
        return type == PackType.CLIENT_RESOURCES ? Set.of(NS) : Set.of();
    }

    @Override
    public <T> T getMetadataSection(MetadataSectionSerializer<T> serializer) {
        return null;
    }

    @Override public String packId() { return id; }

    @Override public boolean isBuiltin() { return true; }

    @Override public void close() {}
}
