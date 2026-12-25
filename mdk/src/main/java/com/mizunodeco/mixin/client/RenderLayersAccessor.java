package com.mizunodeco.mixin.client;

import java.util.Map;

import net.minecraft.client.renderer.ItemBlockRenderTypes;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.level.block.Block;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** The game's list of which block is drawn in which layer; the loader's own way in fills another one. */
@Mixin(ItemBlockRenderTypes.class)
public interface RenderLayersAccessor {
    @Accessor("TYPE_BY_BLOCK")
    static Map<Block, RenderType> mizunodeco$layers() { throw new AssertionError(); }
}
