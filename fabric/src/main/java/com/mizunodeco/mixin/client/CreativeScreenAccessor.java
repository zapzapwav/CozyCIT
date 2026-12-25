package com.mizunodeco.mixin.client;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.world.item.CreativeModeTab;

/** Which creative tab is open. Reflection by name would not survive the names being remapped. */
@Mixin(CreativeModeInventoryScreen.class)
public interface CreativeScreenAccessor {
    @Accessor("selectedTab")
    static CreativeModeTab mizunodeco$selectedTab() { throw new AssertionError(); }
}
