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

    public static EntityType<PanelEntity> PANEL_TYPE;
    public static final Supplier<EntityType<PanelEntity>> PANEL = () -> PANEL_TYPE;

    public static void init() {
        PANEL_TYPE = Registry.register(BuiltInRegistries.ENTITY_TYPE,
                ResourceLocation.fromNamespaceAndPath(MizunoDeco.MODID, "panel"),
                EntityType.Builder.<PanelEntity>of(PanelEntity::new, MobCategory.MISC)
                        .sized(0.5F, 0.5F).clientTrackingRange(10).updateInterval(Integer.MAX_VALUE).build("panel"));
        SEAT_TYPE = Registry.register(BuiltInRegistries.ENTITY_TYPE,
                ResourceLocation.fromNamespaceAndPath(MizunoDeco.MODID, "seat"),
                EntityType.Builder.<SeatEntity>of(SeatEntity::new, MobCategory.MISC)
                        .sized(0.01F, 0.01F).clientTrackingRange(10).build("seat"));
    }

    private ModEntities() {}
}
