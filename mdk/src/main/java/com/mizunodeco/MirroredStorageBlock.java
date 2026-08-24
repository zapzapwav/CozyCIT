package com.mizunodeco;

import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Storage cupboard whose door handle side follows the click position, like a door hinge:
 * click the LEFT half of the wall face (from the player's view) for the authored model, the
 * RIGHT half for the x-mirrored model — so two cupboards side by side can form a double-door
 * pair. Blockstate: facing x mirrored -> base / _m model.
 */
public class MirroredStorageBlock extends StorageBlock {
    public static final BooleanProperty MIRRORED = BooleanProperty.create("mirrored");

    public MirroredStorageBlock(Properties props, VoxelShape northShape, boolean solid, int mode, boolean sit) {
        super(props, northShape, solid, mode, sit);
        registerDefaultState(this.stateDefinition.any()
                .setValue(FACING, Direction.NORTH).setValue(MIRRORED, false));
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        BlockState state = super.getStateForPlacement(ctx);
        if (state == null) return null;
        Direction facing = state.getValue(FACING);
        Vec3 hit = ctx.getClickLocation();
        double xf = hit.x - Math.floor(hit.x);
        double zf = hit.z - Math.floor(hit.z);
        // fraction across the face measured from the player's LEFT (0 = left edge)
        double fromLeft = switch (facing) {
            case NORTH -> xf;          // looking north: left = west  (-x)
            case SOUTH -> 1.0 - xf;    // looking south: left = east  (+x)
            case EAST  -> zf;          // looking east:  left = north (-z)
            case WEST  -> 1.0 - zf;    // looking west:  left = south (+z)
            default -> 0.5;
        };
        return state.setValue(MIRRORED, fromLeft > 0.5);
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(MIRRORED);
    }
}
