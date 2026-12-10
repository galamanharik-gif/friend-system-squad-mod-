package com.friendsystemmod.input;

import com.friendsystemmod.config.ModConfig;
import com.friendsystemmod.friends.FriendManager;
import com.friendsystemmod.gui.FriendSystemScreen;
import com.friendsystemmod.gui.RadialMenuScreen;
import com.friendsystemmod.gui.ToastManager;
import com.friendsystemmod.pings.PingManager;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;

public class InputHandler {
    private final ModConfig config;
    private final FriendManager friendManager;
    private final PingManager pingManager;
    private final ToastManager toastManager;

    private static KeyBinding openMenuKey;
    private static KeyBinding pingKey;
    private static KeyBinding dangerPingKey;
    private static KeyBinding radialMenuKey;
    private boolean middleMouseWasDown = false;

    public InputHandler(ModConfig config, FriendManager friendManager, PingManager pingManager, ToastManager toastManager) {
        this.config = config;
        this.friendManager = friendManager;
        this.pingManager = pingManager;
        this.toastManager = toastManager;
    }

    public void registerKeybinds() {
        openMenuKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.friendsystemmod.menu",
                InputUtil.Type.KEYSYM,
                GLFW.GLFW_KEY_RIGHT_ALT,
                "category.friendsystemmod.main"
        ));

        pingKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.friendsystemmod.ping",
                InputUtil.Type.KEYSYM,
                GLFW.GLFW_KEY_G,
                "category.friendsystemmod.main"
        ));

        dangerPingKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.friendsystemmod.ping_danger",
                InputUtil.Type.KEYSYM,
                GLFW.GLFW_KEY_H,
                "category.friendsystemmod.main"
        ));

        radialMenuKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.friendsystemmod.radial",
                InputUtil.Type.KEYSYM,
                GLFW.GLFW_KEY_V,
                "category.friendsystemmod.main"
        ));
    }

    public static String getBindLabel(KeyBinding binding, String fallback) {
        if (binding == null) return fallback;
        Text boundKey = binding.getBoundKeyLocalizedText();
        String raw = boundKey != null ? boundKey.getString().trim() : "";
        if (raw.isEmpty()) return fallback;

        String lower = raw.toLowerCase();
        if (lower.contains("scroll") || lower.contains("wheel") || lower.contains("колёс") || lower.contains("колес")) {
            return "Колесо мыши";
        }
        if (lower.contains("middle") || lower.contains("средн")) {
            return "СКМ";
        }
        return raw;
    }

    public static String getPingKeyLabel() {
        return getBindLabel(pingKey, "G");
    }

    public static String getDangerPingKeyLabel() {
        return getBindLabel(dangerPingKey, "H");
    }

    public static String getRadialKeyLabel() {
        return getBindLabel(radialMenuKey, "V");
    }

    public void tick(MinecraftClient client) {
        while (openMenuKey.wasPressed()) {
            client.setScreen(new FriendSystemScreen(config, friendManager, pingManager, toastManager));
        }

        while (radialMenuKey.wasPressed()) {
            if (!(client.currentScreen instanceof RadialMenuScreen)) {
                client.setScreen(new RadialMenuScreen(config, friendManager, pingManager, toastManager));
            }
        }

        while (pingKey.wasPressed()) {
            pingManager.pingLookTarget(client, null);
        }

        while (dangerPingKey.wasPressed()) {
            pingManager.pingLookTarget(client, PingManager.PingType.DANGER);
        }

        if (client.currentScreen == null && client.getWindow() != null) {
            boolean middleDown = GLFW.glfwGetMouseButton(client.getWindow().getHandle(), GLFW.GLFW_MOUSE_BUTTON_MIDDLE) == GLFW.GLFW_PRESS;
            if (middleDown && !middleMouseWasDown) {
                handleMiddleClick(client);
            }
            middleMouseWasDown = middleDown;
        } else {
            middleMouseWasDown = false;
        }
    }

    private void handleMiddleClick(MinecraftClient client) {
        if (client.player == null) return;
        PlayerEntity lookedPlayer = pingManager.getLookedAtPlayer(client, 18.0);
        if (lookedPlayer != null && config.middleClickAddFriend) {
            String targetName = lookedPlayer.getName().getString();
            if (friendManager.isFriend(targetName)) {
                pingManager.addLocalPingAndBroadcast(
                        PingManager.PingType.REGROUP,
                        lookedPlayer.getX(),
                        lookedPlayer.getY() + lookedPlayer.getHeight() + 0.3,
                        lookedPlayer.getZ(),
                        targetName
                );
            } else {
                friendManager.sendFriendRequest(targetName);
                friendManager.playNotificationSound(client, true);
            }
        } else {
            pingManager.pingLookTarget(client, null);
        }
    }
}
