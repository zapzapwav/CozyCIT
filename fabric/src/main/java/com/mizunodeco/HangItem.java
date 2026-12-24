package com.mizunodeco;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;

/**
 * Item of a piece that hangs on long ropes (swings). Its block sits {@code drop} cells below the
 * cell under the ceiling, where the seat is; clicking the ceiling, or the floor or a wall below
 * one, finds that place.
 */
public class HangItem extends BlockItem {
    private static final int SEARCH = 8;
    private final int drop;

    public HangItem(Block block, Properties props, int drop) {
        super(block, props);
        this.drop = drop;
    }

    @Override
    public BlockPlaceContext updatePlacementContext(BlockPlaceContext ctx) {
        Level level = ctx.getLevel();
        BlockPos top = ctx.getClickedPos();
        if (!level.getBlockState(top).canBeReplaced(ctx)) return ctx;
        int up = 0;
        while (!isCeiling(level, top.above())) {
            top = top.above();
            if (++up > SEARCH || !level.getBlockState(top).canBeReplaced()) return refuse(ctx, "no_ceiling");
        }
        for (int i = 1; i <= drop; i++)
            if (!level.getBlockState(top.below(i)).canBeReplaced()) return refuse(ctx, "no_room");
        return BlockPlaceContext.at(ctx, top.below(drop), Direction.DOWN);
    }

    private static boolean isCeiling(Level level, BlockPos pos) {
        return !level.getBlockState(pos).getCollisionShape(level, pos).isEmpty();
    }

    private static BlockPlaceContext refuse(BlockPlaceContext ctx, String why) {
        Player p = ctx.getPlayer();
        if (p != null && ctx.getLevel().isClientSide)
            p.displayClientMessage(Component.translatable("mizunodeco.hang." + why), true);
        return null;
    }
}
