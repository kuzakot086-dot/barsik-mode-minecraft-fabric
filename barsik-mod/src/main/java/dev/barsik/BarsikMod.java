package dev.barsik;

import dev.barsik.entity.BarsikEntity;
import dev.barsik.entity.BarsikRegistry;
import dev.barsik.net.BarsikActionC2S;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.entity.event.v1.ServerEntityCombatEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.SpawnGroup;
import net.minecraft.item.Item;
import net.minecraft.item.ItemGroups;
import net.minecraft.item.ItemStack;
import net.minecraft.item.SpawnEggItem;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.server.command.CommandManager;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import java.util.List;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Identifier;

public class BarsikMod implements ModInitializer {
    public static final String MOD_ID = "barsik";

    public static final EntityType<BarsikEntity> BARSIK = Registry.register(
            Registries.ENTITY_TYPE,
            Identifier.of(MOD_ID, "barsik"),
            EntityType.Builder.<BarsikEntity>create(BarsikEntity::new, SpawnGroup.CREATURE)
                    .dimensions(0.6f, 1.8f)
                    .eyeHeight(1.62f)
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

        // Лимит: один Барсик на игрока. Яйцо призыва не работает, если Барсик у игрока уже есть.
        UseBlockCallback.EVENT.register((player, world, hand, hitResult) -> {
            ItemStack stack = player.getStackInHand(hand);
            if (!world.isClient && stack.isOf(BARSIK_SPAWN_EGG) && player instanceof ServerPlayerEntity sp
                    && sp.getServer() != null
                    && BarsikRegistry.get(sp.getServer()).has(sp.getUuid())) {
                sp.sendMessage(Text.literal("У тебя уже есть Барсик! Можно иметь только одного."), true);
                return ActionResult.FAIL;
            }
            return ActionResult.PASS;
        });

        // Барсик «запоминает», что игрок делает рядом: ломает блоки и убивает мобов (за это он получает опыт и очки навыков)
        PlayerBlockBreakEvents.AFTER.register((world, player, pos, state, blockEntity) -> {
            if (world instanceof ServerWorld sw && player instanceof ServerPlayerEntity sp) {
                BarsikEntity barsik = findOwnBarsik(sw, sp, 12.0);
                if (barsik != null) barsik.learnFromBlock();
            }
        });
        ServerEntityCombatEvents.AFTER_KILLED_OTHER_ENTITY.register((world, entity, killedEntity) -> {
            if (entity instanceof ServerPlayerEntity sp && !(killedEntity instanceof BarsikEntity)) {
                BarsikEntity barsik = findOwnBarsik(world, sp, 12.0);
                if (barsik != null) barsik.learnFromKill();
            }
        });

        // /barsik reset (для операторов): сбросить запись о своём Барсике, если он потерялся
        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) ->
                dispatcher.register(CommandManager.literal("barsik")
                        .requires(source -> source.hasPermissionLevel(2))
                        .then(CommandManager.literal("reset").executes(ctx -> {
                            ServerPlayerEntity p = ctx.getSource().getPlayerOrThrow();
                            BarsikRegistry.get(ctx.getSource().getServer()).unregisterOwner(p.getUuid());
                            ctx.getSource().sendFeedback(
                                    () -> Text.literal("Запись о твоём Барсике сброшена. Можно призвать нового."), false);
                            return 1;
                        }))));
    }

    private static BarsikEntity findOwnBarsik(ServerWorld world, ServerPlayerEntity player, double range) {
        List<BarsikEntity> list = world.getEntitiesByClass(
                BarsikEntity.class,
                player.getBoundingBox().expand(range),
                e -> player.getUuid().equals(e.getOwnerUuid()));
        return list.isEmpty() ? null : list.get(0);
    }
}
