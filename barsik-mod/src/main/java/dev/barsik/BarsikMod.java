package dev.barsik;

import dev.barsik.entity.BarsikEntity;
import dev.barsik.net.BarsikActionC2S;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.SpawnGroup;
import net.minecraft.item.Item;
import net.minecraft.item.ItemGroups;
import net.minecraft.item.SpawnEggItem;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.Identifier;

public class BarsikMod implements ModInitializer {
    public static final String MOD_ID = "barsik";

    public static final EntityType<BarsikEntity> BARSIK = Registry.register(
            Registries.ENTITY_TYPE,
            Identifier.of(MOD_ID, "barsik"),
            EntityType.Builder.<BarsikEntity>create(BarsikEntity::new, SpawnGroup.CREATURE)
                    .dimensions(0.6f, 0.7f)
                    .maxTrackingRange(8)
                    .build("barsik")
    );

    public static final Item BARSIK_SPAWN_EGG = Registry.register(
            Registries.ITEM,
            Identifier.of(MOD_ID, "barsik_spawn_egg"),
            new SpawnEggItem(BARSIK, 0xE8A04C, 0xFFFFFF, new Item.Settings())
    );

    @Override
    public void onInitialize() {
        FabricDefaultAttributeRegistry.register(BARSIK, BarsikEntity.createBarsikAttributes());

        ItemGroupEvents.modifyEntriesEvent(ItemGroups.SPAWN_EGGS).register(entries -> entries.add(BARSIK_SPAWN_EGG));

        PayloadTypeRegistry.playC2S().register(BarsikActionC2S.ID, BarsikActionC2S.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(BarsikActionC2S.ID, (payload, context) -> {
            ServerPlayerEntity player = context.player();
            Entity e = player.getServerWorld().getEntityById(payload.entityId());
            if (e instanceof BarsikEntity barsik
                    && player.getUuid().equals(barsik.getOwnerUuid())
                    && barsik.squaredDistanceTo(player) < 64.0 * 64.0) {
                barsik.handleAction(player, payload.action());
            }
        });
    }
}
