package com.mizunodeco;

import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/** Holds only the player's own inventory: parts are taken from it and furniture is put into it. */
public class FurnitureWorkbenchMenu extends AbstractContainerMenu {
    public static final int INV_X = 8, INV_Y = 140;
    private final ContainerLevelAccess access;

    public FurnitureWorkbenchMenu(int id, Inventory inv) { this(id, inv, ContainerLevelAccess.NULL); }

    public FurnitureWorkbenchMenu(int id, Inventory inv, ContainerLevelAccess access) {
        super(FurnitureWorkbench.MENU.get(), id);
        this.access = access;
        for (int row = 0; row < 3; row++)
            for (int col = 0; col < 9; col++)
                addSlot(new Slot(inv, 9 + row * 9 + col, INV_X + col * 18, INV_Y + row * 18));
        for (int col = 0; col < 9; col++) addSlot(new Slot(inv, col, INV_X + col * 18, INV_Y + 58));
    }

    @Override public boolean stillValid(Player player) { return stillValid(access, player, FurnitureWorkbench.BLOCK.get()); }

    /** Shift-click moves between the main inventory and the hotbar. */
    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        Slot slot = slots.get(index);
        if (!slot.hasItem()) return ItemStack.EMPTY;
        ItemStack stack = slot.getItem(), before = stack.copy();
        if (index < 27 ? !moveItemStackTo(stack, 27, 36, false) : !moveItemStackTo(stack, 0, 27, false)) return ItemStack.EMPTY;
        if (stack.isEmpty()) slot.setByPlayer(ItemStack.EMPTY); else slot.setChanged();
        return before;
    }
}
