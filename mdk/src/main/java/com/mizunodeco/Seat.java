package com.mizunodeco;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Where a cushion goes on a chair, bench or sofa.
 *
 * @param top   height of the seat in pixels
 * @param back  pixels from the middle of the cell to the backrest, {@link #NO_BACK} without one
 * @param front the way someone sitting there looks
 * @param fine  the seat's own extra turn, see {@link DecoBlock#FINE}
 */
public record Seat(float top, float back, Direction front, int fine) {
    public static final float NO_BACK = 99;

    /** The seat in this cell, or null when nobody can sit there. */
    public static Seat at(BlockGetter level, BlockPos pos) {
        BlockState s = level.getBlockState(pos);
        if (s.getBlock() instanceof WideFillerBlock) {
            WideFillerBlock.Master m = WideFillerBlock.master(level, pos, s);
            if (m == null || m.dy() != 0) return null;
            s = m.state();
        }
        if (s.getBlock() instanceof DecoBlock db && db.seat() != null)
            return new Seat(db.seat()[0], db.seat()[1], db.frontOf(s), s.getValue(DecoBlock.FINE));
        if (s.getBlock() instanceof SofaBlock sofa && sofa.seat() != null)
            return new Seat(sofa.seat()[0], sofa.seat()[1], s.getValue(SofaBlock.FACING).getOpposite(), s.getValue(DecoBlock.FINE));
        return null;
    }
}
