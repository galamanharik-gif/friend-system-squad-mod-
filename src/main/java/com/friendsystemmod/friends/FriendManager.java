package com.friendsystemmod.friends;

import com.friendsystemmod.config.ModConfig;
import com.friendsystemmod.gui.ToastManager;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.PlayerListEntry;
import net.minecraft.sound.SoundEvents;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

public class FriendManager {
    public static final String PREFIX_REQ = "FSM_REQ";
    public static final String PREFIX_ACC = "FSM_ACC";
    public static final String PREFIX_PING = "FSM_PING:";
    public static final String PREFIX_HP = "FSM_HP:";

    public record FriendTelemetry(String name, float hp, float maxHp, double x, double y, double z, long lastSeenMs) {}

    private final ModConfig config;
    private final ToastManager toastManager;
    private final Set<String> incomingRequests = Collections.newSetFromMap(new ConcurrentHashMap<>());
    private final Set<String> outgoingRequests = Collections.newSetFromMap(new ConcurrentHashMap<>());
    private final Map<String, FriendTelemetry> telemetryMap = new ConcurrentHashMap<>();
    private int tickCounter = 0;

    public FriendManager(ModConfig config, ToastManager toastManager) {
        this.config = config;
        this.toastManager = toastManager;
    }

    public List<String> getFriends() {
        return config.friends;
    }

    public Set<String> getIncomingRequests() {
        return incomingRequests;
    }

    public Set<String> getOutgoingRequests() {
        return outgoingRequests;
    }

    public Map<String, FriendTelemetry> getTelemetryMap() {
        return telemetryMap;
    }

    public boolean isFriend(String playerName) {
        if (playerName == null) return false;
        for (String f : config.friends) {
            if (f.equalsIgnoreCase(playerName)) return true;
        }
        return false;
    }

    public void sendFriendRequest(String targetName) {
        if (targetName == null || targetName.isBlank()) return;
        String clean = targetName.trim();
        if (isFriend(clean)) return;
        outgoingRequests.add(clean);
        sendWhisper(clean, PREFIX_REQ);
        toastManager.push("Заявка отправлена", "Игроку " + clean, clean, config.getAccentColor());
    }

    public void acceptFriendRequest(String requesterName) {
        if (requesterName == null || requesterName.isBlank()) return;
        String clean = requesterName.trim();
        if (!isFriend(clean)) {
            config.friends.add(clean);
            config.save();
        }
        incomingRequests.removeIf(r -> r.equalsIgnoreCase(clean));
        outgoingRequests.removeIf(r -> r.equalsIgnoreCase(clean));
        sendWhisper(clean, PREFIX_ACC);
        toastManager.push("Друг добавлен", clean + " в отряде", clean, 0xFF10B981);
    }

    public void declineFriendRequest(String requesterName) {
        incomingRequests.removeIf(r -> r.equalsIgnoreCase(requesterName));
    }

    public void removeFriend(String friendName) {
        config.friends.removeIf(f -> f.equalsIgnoreCase(friendName));
        telemetryMap.keySet().removeIf(k -> k.equalsIgnoreCase(friendName));
        config.save();
    }

    public void sendWhisper(String targetPlayer, String payload) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.player == null || client.getNetworkHandler() == null) return;
        if (targetPlayer.equalsIgnoreCase(client.player.getName().getString())) return;
        client.getNetworkHandler().sendChatCommand("msg " + targetPlayer + " " + payload);
    }

    public void broadcastToFriends(String payload) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.getNetworkHandler() == null) return;
        Collection<PlayerListEntry> entries = client.getNetworkHandler().getPlayerList();
        for (String friend : config.friends) {
            boolean online = entries.stream().anyMatch(e -> e.getProfile().getName().equalsIgnoreCase(friend));
            if (online) {
                sendWhisper(friend, payload);
            }
        }
    }

    public boolean handleIncomingProtocolMessage(String sender, String rawMessage) {
        if (sender == null || rawMessage == null) return false;
        String msg = rawMessage.trim();
        MinecraftClient client = MinecraftClient.getInstance();

        if (msg.equals(PREFIX_REQ)) {
            if (!isFriend(sender)) {
                incomingRequests.add(sender);
                playNotificationSound(client, true);
                toastManager.push("Заявка в друзья", sender + " (Right Alt)", sender, 0xFFFBBF24);
            }
            return true;
        }

        if (msg.equals(PREFIX_ACC)) {
            if (!isFriend(sender)) {
                config.friends.add(sender);
                config.save();
            }
            incomingRequests.removeIf(r -> r.equalsIgnoreCase(sender));
            outgoingRequests.removeIf(r -> r.equalsIgnoreCase(sender));
            playNotificationSound(client, true);
            toastManager.push("Заявка принята!", sender + " теперь друг", sender, 0xFF10B981);
            return true;
        }

        if (msg.startsWith(PREFIX_HP)) {
            String[] parts = msg.substring(PREFIX_HP.length()).split(":");
            if (parts.length >= 5) {
                try {
                    float hp = Float.parseFloat(parts[0]);
                    float maxHp = Float.parseFloat(parts[1]);
                    double x = Double.parseDouble(parts[2]);
                    double y = Double.parseDouble(parts[3]);
                    double z = Double.parseDouble(parts[4]);
                    telemetryMap.put(sender, new FriendTelemetry(sender, hp, maxHp, x, y, z, System.currentTimeMillis()));
                } catch (NumberFormatException ignored) {
                }
            }
            return true;
        }

        return false;
    }

    public void tick(MinecraftClient client) {
        if (client.player == null) return;
        tickCounter++;
        if (tickCounter % 35 == 0 && !config.friends.isEmpty()) {
            String payload = String.format(Locale.ROOT, "%s%.1f:%.1f:%.1f:%.1f:%.1f",
                    PREFIX_HP,
                    client.player.getHealth() + client.player.getAbsorptionAmount(),
                    client.player.getMaxHealth(),
                    client.player.getX(),
                    client.player.getY(),
                    client.player.getZ());
            broadcastToFriends(payload);
        }

        long now = System.currentTimeMillis();
        telemetryMap.values().removeIf(t -> now - t.lastSeenMs() > 15_000L);
    }

    public void playNotificationSound(MinecraftClient client, boolean friendAlert) {
        if (!config.soundNotifications || client.player == null) return;
        client.player.playSound(
                friendAlert ? SoundEvents.ENTITY_EXPERIENCE_ORB_PICKUP : SoundEvents.BLOCK_NOTE_BLOCK_CHIME.value(),
                0.75f,
                friendAlert ? 1.35f : 1.55f
        );
    }
}
