package com.mizunodeco;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.EnumMap;

/**
 * A hanana floorshelf: a {@link StorageBlock} whose compartments additionally DISPLAY other
 * blocks. Right-click a compartment with any block item to set it on that shelf board; sneak +
 * empty hand pops it back out; empty hand still opens the 27-slot inventory. Slot layout comes
 * from the manifest (shelfSlots): 1-wide shelves stack tiers vertically, 2-wide ones add
 * left/right slots per tier.
 *
 * The shelf model is up to two blocks tall and half a block wider than its cell, but its hitbox is
 * clamped to the cell — so a {@link ShelfTopBlock} filler occupies the cell above, giving the
 * upper tier collision and forwarding its clicks down here.
 */
public class ShelfBlock extends StorageBlock {

    /** Slot boxes in north-local model px ({x0,y0,z0,x1,y1,z1}); y may exceed 16, x may exceed the cell. */
    private final float[][] slots;
    private final EnumMap<Direction, VoxelShape> topShapes = new EnumMap<>(Direction.class);
    /** Outline (= ray-pick) shapes: model boxes PLUS the open slot interiors, so a click into an
     *  open compartment lands on this block instead of sailing through to whatever is behind
     *  (the compartment floors are paper-thin and get dropped from the model-box shape). */
    private final EnumMap<Direction, VoxelShape> outlineShapes = new EnumMap<>(Direction.class);
    private final EnumMap<Direction, VoxelShape> topOutlineShapes = new EnumMap<>(Direction.class);

    public ShelfBlock(Properties props, VoxelShape northShape, float[][] slots, float[][] topNorthBoxes,
                      boolean solid, int mode, boolean sit) {
        super(props, northShape, solid, mode, sit);
        this.slots = slots;
        VoxelShape topNorth = Shapes.empty();
        for (float[] b : topNorthBoxes) {
            topNorth = Shapes.or(topNorth, Shapes.box(b[0]/16.0, b[1]/16.0, b[2]/16.0, b[3]/16.0, b[4]/16.0, b[5]/16.0));
        }
        // slot interiors, split at the cell boundary into a base part and a top-filler part
        VoxelShape catchBase = Shapes.empty(), catchTop = Shapes.empty();
        for (float[] s : slots) {
            float x0 = Math.max(s[0], 0f), x1 = Math.min(s[3], 16f);
            float z0 = Math.max(s[2], 0f), z1 = Math.min(s[5], 16f);
            if (x1 - x0 < 0.05f || z1 - z0 < 0.05f) continue;
            float by0 = Math.max(s[1], 0f), by1 = Math.min(s[4], 16f);
            if (by1 - by0 > 0.05f) catchBase = Shapes.or(catchBase,
                    Shapes.box(x0/16.0, by0/16.0, z0/16.0, x1/16.0, by1/16.0, z1/16.0));
            float ty0 = Math.max(s[1], 16f), ty1 = Math.min(s[4], 32f);
            if (ty1 - ty0 > 0.05f) catchTop = Shapes.or(catchTop,
                    Shapes.box(x0/16.0, (ty0-16)/16.0, z0/16.0, x1/16.0, (ty1-16)/16.0, z1/16.0));
        }
        for (Direction d : Direction.Plane.HORIZONTAL) {
            topShapes.put(d, rotate(topNorth, d));
            outlineShapes.put(d, Shapes.or(rotate(northShape, d), rotate(catchBase, d)));
            topOutlineShapes.put(d, Shapes.or(rotate(topNorth, d), rotate(catchTop, d)));
        }
    }

    public float[][] slots() { return slots; }

    /** Collision shape of the {@link ShelfTopBlock} filler above (model boxes only). */
    public VoxelShape topShape(BlockState shelfState) {
        return topShapes.getOrDefault(shelfState.getValue(FACING), Shapes.empty());
    }

    /** Outline/ray-pick shape of the filler above (model boxes + open slot interiors). */
    public VoxelShape topOutline(BlockState shelfState) {
        return topOutlineShapes.getOrDefault(shelfState.getValue(FACING), Shapes.empty());
    }

    @Override
    protected VoxelShape getShape(BlockState state, net.minecraft.world.level.BlockGetter level, BlockPos pos,
                                  net.minecraft.world.phys.shapes.CollisionContext ctx) {
        return outlineShapes.getOrDefault(state.getValue(FACING), super.getShape(state, level, pos, ctx));
    }

    @Override
    protected VoxelShape getCollisionShape(BlockState state, net.minecraft.world.level.BlockGetter level, BlockPos pos,
                                           net.minecraft.world.phys.shapes.CollisionContext ctx) {
        return super.getShape(state, level, pos, ctx);   // physics keeps the model-accurate shape
    }

    /** Same box rotation DecoBlock applies to its north shape (kept private there). */
    private static VoxelShape rotate(VoxelShape shape, Direction dir) {
        VoxelShape[] out = { Shapes.empty() };
        shape.forAllBoxes((x0, y0, z0, x1, y1, z1) -> {
            VoxelShape b;
            switch (dir) {
                case EAST  -> b = Shapes.box(1 - z1, y0, x0, 1 - z0, y1, x1);
                case SOUTH -> b = Shapes.box(1 - x1, y0, 1 - z1, 1 - x0, y1, 1 - z0);
                case WEST  -> b = Shapes.box(z0, y0, 1 - x1, z1, y1, 1 - x0);
                default    -> b = Shapes.box(x0, y0, z0, x1, y1, z1);
            }
            out[0] = Shapes.or(out[0], b);
        });
        return out[0];
    }

    // ---- slot picking ------------------------------------------------------------------------

    /** World hit -> north-local model px relative to the shelf base at {@code basePos}. */
    private static float[] localPx(Vec3 hit, BlockPos basePos, BlockState state) {
        double wx = hit.x - basePos.getX();
        double wy = hit.y - basePos.getY();
        double wz = hit.z - basePos.getZ();
        // undo the fine rotation first (it is applied on top of the facing rotation, about the
        // cell center, clockwise from above like blockstate y-rotations)
        int fine = state.hasProperty(FINE) ? state.getValue(FINE) : 0;
        if (fine != 0) {
            double a = Math.toRadians(-22.5 * fine);
            double dx = wx - 0.5, dz = wz - 0.5;
            wx = 0.5 + dx * Math.cos(a) - dz * Math.sin(a);
            wz = 0.5 + dx * Math.sin(a) + dz * Math.cos(a);
        }
        double lx, lz;
        switch (state.getValue(FACING)) {       // inverse of rotate() above
            case EAST  -> { lx = wz;     lz = 1 - wx; }
            case SOUTH -> { lx = 1 - wx; lz = 1 - wz; }
            case WEST  -> { lx = 1 - wz; lz = wx;     }
            default    -> { lx = wx;     lz = wz;     }
        }
        return new float[]{ (float)(lx * 16), (float)(wy * 16), (float)(lz * 16) };
    }

    /** Index of the slot the player aimed at: containment in x/y first, else nearest center. */
    private int slotAt(Vec3 hit, BlockPos basePos, BlockState state) {
        float[] p = localPx(hit, basePos, state);
        int best = -1; double bestD = Double.MAX_VALUE;
        for (int i = 0; i < slots.length; i++) {
            float[] s = slots[i];
            boolean inside = p[0] >= s[0]-0.5f && p[0] <= s[3]+0.5f && p[1] >= s[1]-0.5f && p[1] <= s[4]+0.5f;
            double cx = (s[0]+s[3])/2.0, cy = (s[1]+s[4])/2.0;
            double d = (p[0]-cx)*(p[0]-cx) + (p[1]-cy)*(p[1]-cy);
            if (inside) d -= 1_000_000;          // containment always beats proximity
            if (d < bestD) { bestD = d; best = i; }
        }
        return best;
    }

    // ---- pre-1.1.0 world migration ------------------------------------------------------------

    /**
     * Shelves placed before 1.1.0 saved a plain StorageBlockEntity (these blocks were kind
     * "storage" then) and have no {@link ShelfTopBlock} filler above. Their old block entity
     * still loads — shelf blocks stay registered under the storage type too — so nothing is
     * lost; on the first interaction this upgrades it in place, carrying the 27 slots over and
     * backfilling the missing filler.
     */
    private void migrate(BlockState state, Level level, BlockPos pos) {
        if (level.isClientSide) return;
        BlockEntity old = level.getBlockEntity(pos);
        if (old instanceof StorageBlockEntity legacy && !(old instanceof ShelfBlockEntity)) {
            ShelfBlockEntity fresh = new ShelfBlockEntity(pos, state);
            for (int i = 0; i < legacy.getContainerSize() && i < fresh.getContainerSize(); i++) {
                fresh.setItem(i, legacy.getItem(i).copy());
            }
            legacy.clearContent();
            level.setBlockEntity(fresh);
            level.sendBlockUpdated(pos, state, state, 3);
        }
        BlockPos above = pos.above();
        if (!(level.getBlockState(above).getBlock() instanceof ShelfTopBlock)
                && level.getBlockState(above).canBeReplaced() && !topShape(state).isEmpty()) {
            level.setBlock(above, ModBlocks.SHELF_TOP.get().defaultBlockState(), 3);
        }
    }

    // ---- interaction (also called by ShelfTopBlock with the shelf's own state/pos) ------------

    /** Block item -> display it in the aimed compartment. Returns null when not handled. */
    public ItemInteractionResult tryPlaceGuest(ItemStack stack, BlockState state, Level level,
                                               BlockPos pos, Player player, BlockHitResult hit) {
        migrate(state, level, pos);
        if (!(stack.getItem() instanceof BlockItem bi)) return null;
        int slot = slotAt(hit.getLocation(), pos, state);
        if (slot < 0) return null;
        if (!level.isClientSide && level.getBlockEntity(pos) instanceof ShelfBlockEntity be) {
            BlockState old = be.getGuest(slot);
            if (!old.isAir()) Block.popResource(level, pos, new ItemStack(old.getBlock()));
            BlockState guest = bi.getBlock().defaultBlockState();
            if (guest.hasProperty(BlockStateProperties.HORIZONTAL_FACING)) {
                Direction front = state.getValue(FACING);   // shelf is FLIP mode: FACING == front
                Direction gf = bi.getBlock() instanceof DecoBlock db ? db.facingForFront(front) : front;
                guest = guest.setValue(BlockStateProperties.HORIZONTAL_FACING, gf);
            }
            be.setGuest(slot, guest);
            if (!player.isCreative()) stack.shrink(1);
            level.playSound(null, pos, SoundEvents.WOOD_PLACE, SoundSource.BLOCKS, 0.8F, 1.0F);
        }
        return ItemInteractionResult.sidedSuccess(level.isClientSide);
    }

    /** Sneak + empty hand -> pop the aimed guest back out. Returns null when there was none. */
    public InteractionResult tryPopGuest(BlockState state, Level level, BlockPos pos,
                                         Player player, BlockHitResult hit) {
        migrate(state, level, pos);
        if (!player.isShiftKeyDown()) return null;
        int slot = slotAt(hit.getLocation(), pos, state);
        if (slot < 0) return null;
        if (level.getBlockEntity(pos) instanceof ShelfBlockEntity be) {
            BlockState old = be.getGuest(slot);
            if (old.isAir()) return null;
            if (!level.isClientSide) {
                Block.popResource(level, pos, new ItemStack(old.getBlock()));
                be.setGuest(slot, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
                level.playSound(null, pos, SoundEvents.ITEM_PICKUP, SoundSource.BLOCKS, 0.6F, 1.1F);
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
        return null;
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                              Player player, InteractionHand hand, BlockHitResult hit) {
        ItemInteractionResult r = tryPlaceGuest(stack, state, level, pos, player, hit);
        if (r != null) return r;
        return super.useItemOn(stack, state, level, pos, player, hand, hit);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        InteractionResult r = tryPopGuest(state, level, pos, player, hit);
        if (r != null) return r;
        // sneak with nothing to pop: rotate (super would otherwise open the inventory)
        return super.useWithoutItem(state, level, pos, player, hit);
    }

    // ---- block entity / top filler lifecycle --------------------------------------------------

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new ShelfBlockEntity(pos, state);
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean moved) {
        super.onPlace(state, level, pos, oldState, moved);
        if (!level.isClientSide && !oldState.is(this)) {
            BlockPos above = pos.above();
            if (level.getBlockState(above).canBeReplaced()) {
                level.setBlock(above, ModBlocks.SHELF_TOP.get().defaultBlockState(), 3);
            }
        }
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean moved) {
        if (!state.is(newState.getBlock())) {
            if (level.getBlockEntity(pos) instanceof ShelfBlockEntity be) {
                for (int i = 0; i < ShelfBlockEntity.MAX_SLOTS; i++) {
                    BlockState g = be.getGuest(i);
                    if (!g.isAir()) Block.popResource(level, pos, new ItemStack(g.getBlock()));
                }
            }
            BlockPos above = pos.above();
            if (level.getBlockState(above).getBlock() instanceof ShelfTopBlock) {
                level.setBlock(above, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 35);
            }
        }
        super.onRemove(state, level, pos, newState, moved);
    }
}
