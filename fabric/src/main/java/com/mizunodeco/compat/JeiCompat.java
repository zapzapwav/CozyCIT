package com.mizunodeco.compat;

import com.mizunodeco.FurnitureWorkbench;
import com.mizunodeco.MizunoDeco;

import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.constants.VanillaTypes;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.drawable.IDrawable;
import mezz.jei.api.gui.ingredient.IRecipeSlotsView;
import mezz.jei.api.helpers.IGuiHelper;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.RecipeIngredientRole;
import mezz.jei.api.recipe.RecipeType;
import mezz.jei.api.recipe.category.IRecipeCategory;
import mezz.jei.api.registration.IRecipeCatalystRegistration;
import mezz.jei.api.registration.IRecipeCategoryRegistration;
import mezz.jei.api.registration.IRecipeRegistration;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

/**
 * Shows in JEI what the furniture workbench makes, next to the stonecutter recipe. Only JEI loads
 * this class. Built against an early JEI API of this game version, so older JEI releases work too.
 */
@JeiPlugin
public class JeiCompat implements IModPlugin {
    private static final RecipeType<FurnitureWorkbench.Entry> TYPE =
            RecipeType.create(MizunoDeco.MODID, "furniture_workbench", FurnitureWorkbench.Entry.class);

    @Override
    public ResourceLocation getPluginUid() { return ResourceLocation.fromNamespaceAndPath(MizunoDeco.MODID, "jei"); }

    @Override
    public void registerCategories(IRecipeCategoryRegistration reg) {
        reg.addRecipeCategories(new Category(reg.getJeiHelpers().getGuiHelper()));
    }

    @Override
    public void registerRecipes(IRecipeRegistration reg) { reg.addRecipes(TYPE, FurnitureWorkbench.entries()); }

    @Override
    public void registerRecipeCatalysts(IRecipeCatalystRegistration reg) {
        reg.addRecipeCatalyst(VanillaTypes.ITEM_STACK, new ItemStack(FurnitureWorkbench.BLOCK_ITEM.get()), TYPE);
    }

    private static class Category implements IRecipeCategory<FurnitureWorkbench.Entry> {
        private static final int WIDTH = 82, HEIGHT = 26, ARROW = 0xFF8B8B8B;
        private final IDrawable background, icon, slot;

        Category(IGuiHelper gui) {
            background = gui.createBlankDrawable(WIDTH, HEIGHT);
            icon = gui.createDrawableIngredient(VanillaTypes.ITEM_STACK, new ItemStack(FurnitureWorkbench.BLOCK_ITEM.get()));
            slot = gui.getSlotDrawable();
        }

        @Override
        public RecipeType<FurnitureWorkbench.Entry> getRecipeType() { return TYPE; }

        @Override
        public Component getTitle() { return FurnitureWorkbench.BLOCK.get().getName(); }

        @Override
        @SuppressWarnings("removal")
        public IDrawable getBackground() { return background; }

        @Override
        public int getWidth() { return WIDTH; }

        @Override
        public int getHeight() { return HEIGHT; }

        @Override
        public IDrawable getIcon() { return icon; }

        @Override
        public ResourceLocation getRegistryName(FurnitureWorkbench.Entry e) {
            return ResourceLocation.fromNamespaceAndPath(MizunoDeco.MODID, "workbench/" + BuiltInRegistries.ITEM.getKey(e.item()).getPath());
        }

        @Override
        public void setRecipe(IRecipeLayoutBuilder layout, FurnitureWorkbench.Entry e, IFocusGroup focuses) {
            layout.addSlot(RecipeIngredientRole.INPUT, 1, 5).setBackground(slot, -1, -1)
                    .addItemStack(new ItemStack(FurnitureWorkbench.PARTS.get(), FurnitureWorkbench.COST));
            layout.addSlot(RecipeIngredientRole.OUTPUT, 65, 5).setBackground(slot, -1, -1).addItemStack(new ItemStack(e.item()));
        }

        @Override
        public void draw(FurnitureWorkbench.Entry e, IRecipeSlotsView slots, GuiGraphics g, double mx, double my) {
            // an arrow in JEI's own grey; its ready-made one is missing from older releases
            int x = 29, y = 5;
            g.fill(x, y + 6, x + 15, y + 9, ARROW);
            for (int i = 0; i < 8; i++) g.fill(x + 15 + i, y + i, x + 16 + i, y + 15 - i, ARROW);
        }
    }
}
