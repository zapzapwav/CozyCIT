package com.mizunodeco;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;

/**
 * The furniture workbench: one block where every piece of every installed pack is made from the
 * same material, so survival players need not know which vanilla item a pack happened to rename.
 * The stonecutter recipes stay as they were.
 */
public final class FurnitureWorkbench {
    /** Furniture parts one piece costs. */
    public static final int COST = 1;
    /** Most pieces one request may make. */
    public static final int MAX_BATCH = 64;

    /** One thing the workbench can make, and the index of the pack it belongs to. */
    public record Entry(Item item, int pack) {}

    private static final Block BLOCK_ = Registry.register(BuiltInRegistries.BLOCK, id("furniture_workbench"),
        new FurnitureWorkbenchBlock(BlockBehaviour.Properties.of().mapColor(MapColor.WOOD)
            .strength(2.0F).sound(SoundType.WOOD).ignitedByLava().noOcclusion()));
    private static final Item BLOCK_ITEM_ = Registry.register(BuiltInRegistries.ITEM, id("furniture_workbench"),
        new BlockItem(BLOCK_, new Item.Properties()));
    private static final Item PARTS_ = Registry.register(BuiltInRegistries.ITEM, id("furniture_parts"),
        new Item(new Item.Properties()));
    private static final MenuType<FurnitureWorkbenchMenu> MENU_ = Registry.register(BuiltInRegistries.MENU, id("furniture_workbench"),
        new MenuType<>(FurnitureWorkbenchMenu::new, FeatureFlags.VANILLA_SET));
    // suppliers, so the shared code reads the same on every loader
    public static final Supplier<Block> BLOCK = () -> BLOCK_;
    public static final Supplier<Item> BLOCK_ITEM = () -> BLOCK_ITEM_;
    public static final Supplier<Item> PARTS = () -> PARTS_;
    public static final Supplier<MenuType<FurnitureWorkbenchMenu>> MENU = () -> MENU_;

    private static ResourceLocation id(String path) { return ResourceLocation.fromNamespaceAndPath(MizunoDeco.MODID, path); }

    private static List<Entry> entries;

    /** Loads the class, which registers the block, its items and the menu. */
    static void init() {}

    /** Everything the workbench makes, in creative tab order. Same list on client and server. */
    public static List<Entry> entries() {
        if (entries != null) return entries;
        List<Entry> out = new ArrayList<>();
        for (int i = 0; i < ModBlocks.PACKS.length; i++) {
            for (var b : ModBlocks.PACKS[i]) {
                Item it = b.asItem();
                if (it != net.minecraft.world.item.Items.AIR) out.add(new Entry(it, i));
            }
        }
        for (var s : ModBlocks.EXTRA_ITEMS) out.add(new Entry(s, packOf(s)));
        return entries = out;
    }

    /** Extra items are not in a pack list; their id carries the pack key, except Mizuno's own. */
    private static int packOf(Item item) {
        String id = BuiltInRegistries.ITEM.getKey(item).getPath();
        for (int i = 0; i < MizunoDeco.CATEGORY_KEYS.length; i++) {
            if (id.startsWith(MizunoDeco.CATEGORY_KEYS[i] + "_")) return i;
        }
        return 0;
    }

    public static int countParts(Inventory inv) {
        int n = 0;
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack s = inv.getItem(i);
            if (s.is(PARTS.get())) n += s.getCount();
        }
        return n;
    }

    /** Server side of the Make buttons. The client only names an item; everything is checked here. */
    public static void craft(ServerPlayer player, ResourceLocation id, int wanted) {
        if (!(player.containerMenu instanceof FurnitureWorkbenchMenu menu) || !menu.stillValid(player)) return;
        if (player.isSpectator()) return;
        Item item = BuiltInRegistries.ITEM.getOptional(id).orElse(null);
        if (item == null || entries().stream().noneMatch(e -> e.item() == item)) return;
        int n = Math.max(1, Math.min(wanted, MAX_BATCH));
        if (!player.getAbilities().instabuild) {
            n = Math.min(n, countParts(player.getInventory()) / COST);
            if (n <= 0) return;
            player.getInventory().clearOrCountMatchingItems(s -> s.is(PARTS.get()), n * COST, player.inventoryMenu.getCraftSlots());
        }
        for (int left = n; left > 0; ) {
            ItemStack made = new ItemStack(item);
            made.setCount(Math.min(left, made.getMaxStackSize()));
            left -= made.getCount();
            // add() leaves in the stack what did not fit; creative swallows it, survival drops it
            if (!player.getInventory().add(made) || !made.isEmpty()) player.drop(made, false);
        }
        player.containerMenu.broadcastChanges();
        player.level().playSound(null, player.blockPosition(), SoundEvents.UI_STONECUTTER_TAKE_RESULT, SoundSource.BLOCKS, 0.7F, 1.1F);
    }

    private FurnitureWorkbench() {}
}
