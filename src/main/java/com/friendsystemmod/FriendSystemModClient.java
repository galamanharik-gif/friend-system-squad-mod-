package com.friendsystemmod;

import com.friendsystemmod.config.ModConfig;
import com.friendsystemmod.friends.FriendNetworkHandler;
import com.friendsystemmod.gui.ToastManager;
import com.friendsystemmod.input.InputHandler;
import com.friendsystemmod.pings.PingManager;
import com.friendsystemmod.render.HudOverlayRenderer;
import com.friendsystemmod.render.WorldOverlayRenderer;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;

public class FriendSystemModClient implements ClientModInitializer {

    @Override
    public void onInitializeClient() {
        // Загружаем настройки мода
        ModConfig.load();

        // Регистрируем горячие клавиши и управление
        InputHandler.register();

        // Регистрируем отрисовку HUD (интерфейса на экране и уведомлений)
        HudRenderCallback.EVENT.register((drawContext, tickDelta) -> {
            HudOverlayRenderer.render(drawContext);
            ToastManager.render(drawContext);
        });

        // Регистрируем отрисовку 3D-меток в мире
        WorldRenderEvents.AFTER_TRANSLUCENT.register(context -> {
            WorldOverlayRenderer.render(context);
        });

        // Каждый тик игры обновляем очередь отправки сообщений, метки и уведомления
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            FriendNetworkHandler.getInstance().tick();
            PingManager.getInstance().tick();
            ToastManager.tick();
        });
    }
}
