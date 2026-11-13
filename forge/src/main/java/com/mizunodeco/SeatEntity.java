package com.mizunodeco;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;

/** Invisible marker the player rides when sitting on a chair/sofa/bench. */
public class SeatEntity extends Entity {
    public SeatEntity(EntityType<?> type, Level level) {
        super(type, level);
        this.noPhysics = true;
        this.setNoGravity(true);
    }

    @Override
    public void tick() {
        if (!this.level().isClientSide && this.getPassengers().isEmpty()) {
            this.discard();
        }
    }

    /** 1.20.1 positions passengers through an offset rather than an attachment point. */
    @Override
    public double getPassengersRidingOffset() { return 0.0; }

    @Override
    public boolean isPickable() { return false; }

    @Override public void defineSynchedData() {}
    @Override public void readAdditionalSaveData(CompoundTag tag) {}
    @Override public void addAdditionalSaveData(CompoundTag tag) {}
}
