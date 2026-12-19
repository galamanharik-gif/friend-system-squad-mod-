package com.friendsystemmod;

import com.friendsystemmod.config.ModConfig;
import com.friendsystemmod.friends.FriendManager;
import com.friendsystemmod.gui.ToastManager;
import com.friendsystemmod.input.InputHandler;
import com.friendsystemmod.pings.PingManager;
import com.friendsystemmod.render.HudOverlayRenderer;
import com.friendsystemmod.render.WorldOverlayRenderer;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class FriendSystemModClient implements ClientModInitializer {
    public static final String MOD_ID = "friendsystemmod";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    private static ModConfig config;
    private static FriendManager friendManager;
    private static PingManager pingManager;
    private static ToastManager toastManager;
    private static InputHandler inputHandler;
    private static HudOverlayRenderer hudOverlayRenderer;
    private static WorldOverlayRenderer worldOverlayRenderer;

    @Override
    public void onInitializeClient() {
        LOGGER.info("Initializing FriendSystemMod v3.2 Compact Tactical Nexus (Fabric 1.21.4)...");

        config = ModConfig.load();
        toastManager = new ToastManager(config);
        friendManager = new FriendManager(config, toastManager);
        pingManager = new PingManager(config, friendManager, toastManager);
        hudOverlayRenderer = new HudOverlayRenderer(config, friendManager, pingManager, toastManager);
        worldOverlayRenderer = new WorldOverlayRenderer(config, friendManager);
        inputHandler = new InputHandler(config, friendManager, pingManager, toastManager);

        inputHandler.registerKeybinds();

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (client.player == null) return;
            inputHandler.tick(client);
            friendManager.tick(client);
            pingManager.tick();
            toastManager.tick();
        });

        HudRenderCallback.EVENT.register((drawContext, tickCounter) -> {
            hudOverlayRenderer.render(drawContext, tickCounter.getTickDelta(true));
        });

        WorldRenderEvents.LAST.register(context -> {
            worldOverlayRenderer.render(context);
        });
    }

    public static ModConfig getConfig() {
        return config;
    }

    public static FriendManager getFriendManager() {
        return friendManager;
    }

    public static PingManager getPingManager() {
        return pingManager;
    }

    public static ToastManager getToastManager() {
        return toastManager;
    }
}
