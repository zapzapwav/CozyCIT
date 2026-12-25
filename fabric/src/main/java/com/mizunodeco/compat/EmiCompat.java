package com.mizunodeco.compat;

import java.util.List;

import com.mizunodeco.FurnitureWorkbench;
import com.mizunodeco.MizunoDeco;

import dev.emi.emi.api.EmiEntrypoint;
import dev.emi.emi.api.EmiPlugin;
import dev.emi.emi.api.EmiRegistry;
import dev.emi.emi.api.recipe.BasicEmiRecipe;
import dev.emi.emi.api.recipe.EmiRecipeCategory;
import dev.emi.emi.api.render.EmiTexture;
import dev.emi.emi.api.stack.EmiStack;
import dev.emi.emi.api.widget.WidgetHolder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/** Shows in EMI what the furniture workbench makes. Only EMI loads this class. */
@EmiEntrypoint
public class EmiCompat implements EmiPlugin {
    @Override
    public void register(EmiRegistry reg) {
        EmiStack bench = EmiStack.of(FurnitureWorkbench.BLOCK_ITEM.get());
        EmiRecipeCategory category = new EmiRecipeCategory(ResourceLocation.fromNamespaceAndPath(MizunoDeco.MODID, "furniture_workbench"), bench) {
            @Override
            public Component getName() { return FurnitureWorkbench.BLOCK.get().getName(); }
        };
        reg.addCategory(category);
        reg.addWorkstation(category, bench);
        for (FurnitureWorkbench.Entry e : FurnitureWorkbench.entries()) reg.addRecipe(new Piece(category, e));
    }

    private static class Piece extends BasicEmiRecipe {
        Piece(EmiRecipeCategory category, FurnitureWorkbench.Entry e) {
            // EMI wants ids of recipes that are not data files to start with a slash
            super(category, ResourceLocation.fromNamespaceAndPath(MizunoDeco.MODID, "/workbench/" + BuiltInRegistries.ITEM.getKey(e.item()).getPath()), 76, 18);
            inputs = List.of(EmiStack.of(FurnitureWorkbench.PARTS.get(), FurnitureWorkbench.COST));
            outputs = List.of(EmiStack.of(e.item()));
        }

        @Override
        public void addWidgets(WidgetHolder widgets) {
            widgets.addSlot(inputs.get(0), 0, 0);
            widgets.addTexture(EmiTexture.EMPTY_ARROW, 26, 1);
            widgets.addSlot(outputs.get(0), 58, 0).recipeContext(this);
        }
    }
}
