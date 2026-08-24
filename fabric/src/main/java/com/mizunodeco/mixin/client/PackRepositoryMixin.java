package com.mizunodeco.mixin.client;

import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.mizunodeco.runtime.CitFurniture;
import com.mizunodeco.runtime.GeneratedPack;

import net.minecraft.client.resources.ClientPackSource;
import net.minecraft.server.packs.repository.PackRepository;
import net.minecraft.server.packs.repository.RepositorySource;

/**
 * Fabric replacement for NeoForge's AddPackFindersEvent: appends a RepositorySource serving the
 * in-memory {@link GeneratedPack} (client resources converted at runtime from the player's own
 * installed CIT pack) to the CLIENT resource-pack repository.
 *
 * Only repositories that contain a {@link ClientPackSource} are touched, so datapack / server
 * pack repositories are left alone.
 */
@Mixin(PackRepository.class)
public class PackRepositoryMixin {

    @Mutable
    @Shadow
    @Final
    private Set<RepositorySource> sources;

    @Inject(method = "<init>([Lnet/minecraft/server/packs/repository/RepositorySource;)V",
            at = @At("RETURN"))
    private void mizunodeco$addGeneratedPack(RepositorySource[] repositorySources, CallbackInfo ci) {
        boolean client = false;
        for (RepositorySource s : this.sources) {
            if (s instanceof ClientPackSource) {
                client = true;
                break;
            }
        }
        if (!client) return;
        Set<RepositorySource> extended = new LinkedHashSet<>(this.sources);
        extended.add(consumer -> {
            Map<String, byte[]> files = CitFurniture.generatedFiles();
            if (!files.isEmpty()) consumer.accept(GeneratedPack.asPack(files));
        });
        this.sources = extended;
    }
}
