package com.mizunodeco;

import java.util.function.Supplier;

import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;

public final class ModEntities {
    public static EntityType<SeatEntity> SEAT_TYPE;
    /** Supplier so the shared logic classes can call {@code ModEntities.SEAT.get()} on both loaders. */
    public static final Supplier<EntityType<SeatEntity>> SEAT = () -> SEAT_TYPE;

    public static void init() {
        SEAT_TYPE = Registry.register(BuiltInRegistries.ENTITY_TYPE,
                ResourceLocation.fromNamespaceAndPath(MizunoDeco.MODID, "seat"),
                EntityType.Builder.<SeatEntity>of(SeatEntity::new, MobCategory.MISC)
                        .sized(0.01F, 0.01F).clientTrackingRange(10).build("seat"));
    }

    private ModEntities() {}
}
