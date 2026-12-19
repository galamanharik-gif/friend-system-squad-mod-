package com.friendsystemmod.friends;

import com.friendsystemmod.config.ModConfig;
import com.friendsystemmod.gui.ToastManager;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.PlayerListEntry;
import net.minecraft.sound.SoundEvents;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;

public class FriendManager {
    public static final String PREFIX_REQ = "fsmreq";
    public static final String PREFIX_ACC = "fsmacc";
    public static final String PREFIX_PING = "fsmping";
    public static final String PREFIX_HP = "fsmhp";

    public record FriendTelemetry(String name, float hp, float maxHp, double x, double y, double z, long lastSeenMs) {}

    private final ModConfig config;
    private final ToastManager toastManager;
    private final Set<String> incomingRequests = Collections.newSetFromMap(new ConcurrentHashMap<>());
    private final Set<String> outgoingRequests = Collections.newSetFromMap(new ConcurrentHashMap<>());
    private final Map<String, FriendTelemetry> telemetryMap = new ConcurrentHashMap<>();

    private final Queue<String> whisperQueue = new ConcurrentLinkedQueue<>();
    private long lastWhisperSentMs = 0L;
    private static final long WHISPER_COOLDOWN_MS = 1250L;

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

        if (incomingRequests.stream().anyMatch(r -> r.equalsIgnoreCase(clean))) {
            acceptFriendRequest(clean);
            return;
        }

        outgoingRequests.add(clean);
        sendWhisperPriority(clean, PREFIX_REQ, "");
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
        sendWhisperPriority(clean, PREFIX_ACC, "");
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

    private void sendWhisperPriority(String targetPlayer, String type, String data) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.player == null || client.getNetworkHandler() == null) return;
        String myName = client.player.getName().getString();
        if (targetPlayer.equalsIgnoreCase(myName)) return;

        String packet = data.isEmpty() ? (type + " " + myName) : (type + " " + myName + " " + data);
        client.getNetworkHandler().sendChatCommand("msg " + targetPlayer + " " + packet);
        lastWhisperSentMs = System.currentTimeMillis();
    }

    public void sendSafeWhisper(String targetPlayer, String type, String data) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.player == null || client.getNetworkHandler() == null) return;
        String myName = client.player.getName().getString();
        if (targetPlayer.equalsIgnoreCase(myName)) return;

        if (type.equals(PREFIX_PING) || type.equals(PREFIX_REQ) || type.equals(PREFIX_ACC)) {
            sendWhisperPriority(targetPlayer, type, data);
            return;
        }

        String packet = data.isEmpty() ? (type + " " + myName) : (type + " " + myName + " " + data);
        if (whisperQueue.size() < 10) {
            whisperQueue.offer("msg " + targetPlayer + " " + packet);
        }
    }

    public void broadcastSafeToFriends(String type, String data) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.getNetworkHandler() == null) return;
        Collection<PlayerListEntry> entries = client.getNetworkHandler().getPlayerList();
        for (String friend : config.friends) {
            boolean online = entries.stream().anyMatch(e -> e.getProfile().getName().equalsIgnoreCase(friend));
            if (online) {
                sendSafeWhisper(friend, type, data);
            }
        }
    }

    public void handleIncomingSafePacket(String type, String sender, String payload) {
        if (sender == null || type == null) return;
        MinecraftClient client = MinecraftClient.getInstance();

        if (type.equals(PREFIX_REQ)) {
            if (outgoingRequests.stream().anyMatch(r -> r.equalsIgnoreCase(sender))) {
                if (!isFriend(sender)) {
                    config.friends.add(sender);
                    config.save();
                }
                incomingRequests.removeIf(r -> r.equalsIgnoreCase(sender));
                outgoingRequests.removeIf(r -> r.equalsIgnoreCase(sender));
                sendWhisperPriority(sender, PREFIX_ACC, "");
                playNotificationSound(client, true);
                toastManager.push("Новый друг!", sender + " теперь в отряде", sender, 0xFF10B981);
                return;
            }

            if (!isFriend(sender) && incomingRequests.stream().noneMatch(r -> r.equalsIgnoreCase(sender))) {
                incomingRequests.add(sender);
                playNotificationSound(client, true);
                toastManager.push("Заявка в друзья", sender + " (Right Alt)", sender, 0xFFFBBF24);
            }
            return;
        }

        if (type.equals(PREFIX_ACC)) {
            if (!isFriend(sender)) {
                config.friends.add(sender);
                config.save();
            }
            incomingRequests.removeIf(r -> r.equalsIgnoreCase(sender));
            outgoingRequests.removeIf(r -> r.equalsIgnoreCase(sender));
            playNotificationSound(client, true);
            toastManager.push("Заявка принята!", sender + " теперь друг", sender, 0xFF10B981);
            return;
        }

        if (type.equals(PREFIX_HP)) {
            String[] parts = payload.split("\\s+");
            if (parts.length >= 5) {
                try {
                    float hp = Float.parseFloat(parts[0].replace("_", "."));
                    float maxHp = Float.parseFloat(parts[1].replace("_", "."));
                    double x = Double.parseDouble(parts[2].replace("_", "."));
                    double y = Double.parseDouble(parts[3].replace("_", "."));
                    double z = Double.parseDouble(parts[4].replace("_", "."));
                    telemetryMap.put(sender, new FriendTelemetry(sender, hp, maxHp, x, y, z, System.currentTimeMillis()));
                } catch (NumberFormatException ignored) {
                }
            }
        }
    }

    public void tick(MinecraftClient client) {
        if (client.player == null) return;
        tickCounter++;

        long now = System.currentTimeMillis();
        if (!whisperQueue.isEmpty() && now - lastWhisperSentMs >= WHISPER_COOLDOWN_MS) {
            String cmd = whisperQueue.poll();
            if (cmd != null && client.getNetworkHandler() != null) {
                client.getNetworkHandler().sendChatCommand(cmd);
                lastWhisperSentMs = now;
            }
        }

        if (tickCounter % 55 == 0 && !config.friends.isEmpty()) {
            String data = String.format(Locale.ROOT, "%.1f %.1f %.1f %.1f %.1f",
                    client.player.getHealth() + client.player.getAbsorptionAmount(),
                    client.player.getMaxHealth(),
                    client.player.getX(),
                    client.player.getY(),
                    client.player.getZ()).replace(".", "_");
            broadcastSafeToFriends(PREFIX_HP, data);
        }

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
