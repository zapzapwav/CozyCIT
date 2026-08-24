package com.mizunodeco.runtime;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackLocationInfo;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.PackSelectionConfig;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.metadata.MetadataSectionSerializer;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraft.server.packs.resources.IoSupplier;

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

    /** 1.21.1 client resource format; served for any code path that reads pack.mcmeta raw. */
    private static final byte[] PACK_MCMETA =
            "{\"pack\":{\"pack_format\":34,\"description\":\"Mizuno Deco (generated)\"}}"
                    .getBytes(StandardCharsets.UTF_8);

    private final PackLocationInfo location;
    private final Map<String, byte[]> files;

    public GeneratedPack(PackLocationInfo location, Map<String, byte[]> files) {
        this.location = location;
        this.files = files;
    }

    /** Builds a Pack entry that the resource loader can enable (always on, top of the stack). */
    public static Pack asPack(Map<String, byte[]> files) {
        PackLocationInfo info = new PackLocationInfo(ID,
                Component.literal("Mizuno Deco (generated)"), PackSource.BUILT_IN, Optional.empty());
        Pack.ResourcesSupplier supplier = new Pack.ResourcesSupplier() {
            @Override public PackResources openPrimary(PackLocationInfo loc) { return new GeneratedPack(loc, files); }
            @Override public PackResources openFull(PackLocationInfo loc, Pack.Metadata meta) { return new GeneratedPack(loc, files); }
        };
        Pack.Metadata meta = new Pack.Metadata(Component.literal("Furniture generated from your installed CIT pack"),
                net.minecraft.server.packs.repository.PackCompatibility.COMPATIBLE,
                net.minecraft.world.flag.FeatureFlagSet.of(), java.util.List.of());
        return new Pack(info, supplier, meta, new PackSelectionConfig(true, Pack.Position.TOP, true));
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

    @Override public PackLocationInfo location() { return location; }

    @Override public void close() {}
}
