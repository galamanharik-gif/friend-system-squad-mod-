package com.friendsystemmod.friends;

import net.minecraft.client.MinecraftClient;

import java.util.LinkedList;
import java.util.Queue;

public class FriendNetworkHandler {

    private static final FriendNetworkHandler INSTANCE = new FriendNetworkHandler();
    private final Queue<String> commandQueue = new LinkedList<>();
    private long lastSentTime = 0L;

    // Задержка 1200 мс (1.2 сек), чтобы антиспам FunTime и других серверов не выдавал мут
    private static final long SEND_COOLDOWN_MS = 1200L;

    public static FriendNetworkHandler getInstance() {
        return INSTANCE;
    }

    /**
     * Отправляет скрытый пакет игроку через ЛС
     */
    public void sendPacket(String targetPlayer, String type, String payload) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.player == null || client.getNetworkHandler() == null) return;

        String myName = client.player.getName().getString();
        if (myName.equalsIgnoreCase(targetPlayer)) return;

        String safePayload = (payload == null || payload.isEmpty()) ? "none" : payload.replace("]", "").replace(":", ";");
        String packet = String.format("[FSM:%s:%s:%s]", type, myName, safePayload);

        // Ставим в очередь на отправку
        commandQueue.offer("msg " + targetPlayer + " " + packet);
    }

    /**
     * Вызывать каждый тик клиента (в ClientTickEvents.END_CLIENT_TICK)
     */
    public void tick() {
        if (commandQueue.isEmpty()) return;

        long now = System.currentTimeMillis();
        if (now - lastSentTime >= SEND_COOLDOWN_MS) {
            MinecraftClient client = MinecraftClient.getInstance();
            if (client.player != null && client.getNetworkHandler() != null) {
                String cmd = commandQueue.poll();
                if (cmd != null) {
                    client.getNetworkHandler().sendChatCommand(cmd);
                    lastSentTime = now;
                }
            }
        }
    }
}
