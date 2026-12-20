package dev.barsik.client;

import dev.barsik.BarsikMod;
import dev.barsik.entity.BarsikEntity;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.render.entity.CatEntityRenderer;
import net.minecraft.client.util.InputUtil;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;

import java.util.Comparator;
import java.util.List;

public class BarsikClient implements ClientModInitializer {
    public static KeyBinding MENU_KEY;

    @Override
    public void onInitializeClient() {
        // Барсик выглядит как обычный кот (рыжий вариант задаётся на сервере)
        EntityRendererRegistry.register(BarsikMod.BARSIK, CatEntityRenderer::new);

        MENU_KEY = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.barsik.menu", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_R, "key.categories.barsik"));

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (MENU_KEY.wasPressed()) {
                if (client.player == null || client.world == null || client.currentScreen != null) continue;

                List<BarsikEntity> list = client.world.getEntitiesByClass(
                        BarsikEntity.class,
                        client.player.getBoundingBox().expand(48),
                        e -> client.player.getUuid().equals(e.getOwnerUuid()));

                if (list.isEmpty()) {
                    client.player.sendMessage(Text.literal("Барсик не найден рядом"), true);
                    continue;
                }
                list.sort(Comparator.comparingDouble(e -> e.squaredDistanceTo(client.player)));
                client.setScreen(new BarsikWheelScreen(list.get(0), BarsikMenus.MAIN, null));
            }
        });
    }
}
