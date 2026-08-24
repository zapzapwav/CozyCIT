package com.mizunodeco;

import com.mojang.serialization.MapCodec;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Invisible filler placed in the extra cells of a {@link WideBlock}. Its collision/outline
 * follows the master model's shape for that cell (so the table hitbox matches the model);
 * it renders nothing, and breaking it breaks its master.
 */
public class WideFillerBlock extends Block {
    public static final MapCodec<WideFillerBlock> CODEC = simpleCodec(WideFillerBlock::new);

    public WideFillerBlock(Properties props) { super(props); }

    @Override protected MapCodec<? extends Block> codec() { return CODEC; }

    @Override protected RenderShape getRenderShape(BlockState state) { return RenderShape.INVISIBLE; }

    /** Locate the master WideBlock whose footprint covers this position; returns {masterPos, cellDx, cellDz} or null. */
    private static Object[] findMaster(BlockGetter level, BlockPos pos) {
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                if (dx == 0 && dz == 0) continue;
                BlockPos mp = pos.offset(dx, 0, dz);
                BlockState ms = level.getBlockState(mp);
                if (!(ms.getBlock() instanceof WideBlock wb)) continue;
                Direction f = ms.getValue(WideBlock.FACING);
                for (int[] c : wb.cells()) {
                    if (c[0] == 0 && c[1] == 0) continue;
                    int[] r = WideBlock.rot(c[0], c[1], f);
                    if (mp.offset(r[0], 0, r[1]).equals(pos)) {
                        return new Object[]{ mp, wb, f, c[0], c[1] };
                    }
                }
            }
        }
        return null;
    }

    private static VoxelShape shapeAt(BlockGetter level, BlockPos pos) {
        Object[] m = findMaster(level, pos);
        if (m == null) return Shapes.block();
        WideBlock wb = (WideBlock) m[1];
        Direction f = (Direction) m[2];
        return WideBlock.shapeOf(wb.regName(), (int) m[3], (int) m[4], f);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return shapeAt(level, pos);
    }

    @Override
    protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return shapeAt(level, pos);
    }

    private static void breakMaster(Level level, BlockPos pos) {
        Object[] m = findMaster(level, pos);
        if (m != null) level.destroyBlock((BlockPos) m[0], true);
    }

    @Override
    public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        if (!level.isClientSide) breakMaster(level, pos);
        return super.playerWillDestroy(level, pos, state, player);
    }
}
