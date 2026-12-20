package com.friendsystemmod.friends;

import com.friendsystemmod.config.ModConfig;
import com.friendsystemmod.gui.ToastManager;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.PlayerListEntry;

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

    private final Queue<String> priorityQueue = new ConcurrentLinkedQueue<>();
    private final Queue<String> backgroundQueue = new ConcurrentLinkedQueue<>();
    private long lastWhisperSentMs = 0L;
    private static volatile String lastSentPriorityCmd = null;
    public static volatile long lastModAutoWhisperMs = 0L;
    public static volatile long muteServerPopUntilMs = 0L;
    private static final long SERVER_CMD_COOLDOWN_MS = 2600L;
    private static final long BACKGROUND_COOLDOWN_MS = 4000L;
    private int tickCounter = 0;

    public FriendManager(ModConfig config, ToastManager toastManager) {
        this.config = config;
        this.toastManager = toastManager;
    }

    public void notifyServerCommandBlocked() {
        lastWhisperSentMs = System.currentTimeMillis();
        if (lastSentPriorityCmd != null && !priorityQueue.contains(lastSentPriorityCmd)) {
            priorityQueue.offer(lastSentPriorityCmd);
            lastSentPriorityCmd = null;
        }
    }

    public static String encodeNumbersToLetters(String input) {
        StringBuilder sb = new StringBuilder(input.length());
        for (char c : input.toCharArray()) {
            if (c >= '0' && c <= '9') sb.append((char) ('a' + (c - '0')));
            else if (c == '.') sb.append('p');
            else if (c == '-') sb.append('m');
            else sb.append(c);
        }
        return sb.toString();
    }

    public static String decodeLettersToNumbers(String encoded) {
        StringBuilder sb = new StringBuilder(encoded.length());
        for (char c : encoded.toCharArray()) {
            if (c >= 'a' && c <= 'j') sb.append((char) ('0' + (c - 'a')));
            else if (c == 'p') sb.append('.');
            else if (c == 'm') sb.append('-');
            else sb.append(c);
        }
        return sb.toString();
    }

    public List<String> getFriends() { return config.friends; }
    public Set<String> getIncomingRequests() { return incomingRequests; }
    public Set<String> getOutgoingRequests() { return outgoingRequests; }
    public Map<String, FriendTelemetry> getTelemetryMap() { return telemetryMap; }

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
        sendSafeWhisper(clean, PREFIX_REQ, "");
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
        sendSafeWhisper(clean, PREFIX_ACC, "");
        toastManager.push("Друг добавлен", clean + " в отряде", clean, 0xFF10B981);
    }

    public void declineFriendRequest(String requesterName) {
        if (requesterName == null) return;
        String clean = requesterName.trim();
        incomingRequests.removeIf(r -> r.equalsIgnoreCase(clean));
    }

    public void removeFriend(String friendName) {
        if (friendName == null) return;
        String clean = friendName.trim();
        config.friends.removeIf(f -> f.equalsIgnoreCase(clean));
        telemetryMap.keySet().removeIf(k -> k.equalsIgnoreCase(clean));
        incomingRequests.removeIf(r -> r.equalsIgnoreCase(clean));
        outgoingRequests.removeIf(r -> r.equalsIgnoreCase(clean));
        config.save();
        toastManager.push("Друг удалён", clean, clean, 0xFFEF4444);
    }

    public void sendSafeWhisper(String targetPlayer, String type, String data) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.player == null || client.getNetworkHandler() == null) return;
        String myName = client.player.getName().getString();
        if (targetPlayer.equalsIgnoreCase(myName)) return;

        String salt = "" + (char) ('a' + (System.nanoTime() % 20)) + (char) ('a' + ((System.nanoTime() / 20) % 20));
        String packet = data.isEmpty() ? (type + " " + myName + " " + salt) : (type + " " + myName + " " + data + " " + salt);
        String cmd = "msg " + targetPlayer + " " + packet;
        long now = System.currentTimeMillis();

        if (type.equals(PREFIX_PING) || type.equals(PREFIX_REQ) || type.equals(PREFIX_ACC)) {
            backgroundQueue.clear();
            if (now - lastWhisperSentMs >= SERVER_CMD_COOLDOWN_MS && priorityQueue.isEmpty()) {
                lastModAutoWhisperMs = now;
                lastWhisperSentMs = now;
                lastSentPriorityCmd = cmd;
                client.getNetworkHandler().sendChatCommand(cmd);
            } else {
                priorityQueue.removeIf(q -> type.equals(PREFIX_PING) && q.startsWith("msg " + targetPlayer + " " + PREFIX_PING));
                priorityQueue.offer(cmd);
            }
            return;
        }

        if (priorityQueue.isEmpty() && backgroundQueue.size() < 4) {
            backgroundQueue.removeIf(q -> q.startsWith("msg " + targetPlayer + " " + PREFIX_HP));
            backgroundQueue.offer(cmd);
        }
    }

    public void broadcastSafeToFriends(String type, String data) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.getNetworkHandler() == null) return;
        Collection<PlayerListEntry> entries = client.getNetworkHandler().getPlayerList();
        for (String friend : new ArrayList<>(config.friends)) {
            boolean online = entries.stream().anyMatch(e -> e.getProfile().getName().equalsIgnoreCase(friend));
            if (online) sendSafeWhisper(friend, type, data);
        }
    }
    public void handleIncomingSafePacket(String type, String sender, String payload) {
        if (sender == null || type == null) return;
        String cleanSender = sender.trim();

        if (type.equals(PREFIX_REQ)) {
            if (outgoingRequests.stream().anyMatch(r -> r.equalsIgnoreCase(cleanSender))) {
                if (!isFriend(cleanSender)) {
                    config.friends.add(cleanSender);
                    config.save();
                }
                incomingRequests.removeIf(r -> r.equalsIgnoreCase(cleanSender));
                outgoingRequests.removeIf(r -> r.equalsIgnoreCase(cleanSender));
                sendSafeWhisper(cleanSender, PREFIX_ACC, "");
                toastManager.push("Новый друг!", cleanSender + " теперь в отряде", cleanSender, 0xFF10B981);
                return;
            }
            if (!isFriend(cleanSender) && incomingRequests.stream().noneMatch(r -> r.equalsIgnoreCase(cleanSender))) {
                incomingRequests.add(cleanSender);
                toastManager.push("Заявка в друзья", cleanSender + " (Right Alt)", cleanSender, 0xFFFBBF24);
            }
            return;
        }
        if (type.equals(PREFIX_ACC)) {
            if (!isFriend(cleanSender)) {
                config.friends.add(cleanSender);
                config.save();
            }
            incomingRequests.removeIf(r -> r.equalsIgnoreCase(cleanSender));
            outgoingRequests.removeIf(r -> r.equalsIgnoreCase(cleanSender));
            toastManager.push("Заявка принята!", cleanSender + " теперь друг", cleanSender, 0xFF10B981);
            return;
        }
        if (type.equals(PREFIX_HP)) {
            String cleanData = payload.split("\\s+")[0];
            List<String> parts = Arrays.asList(cleanData.split("_"));
            if (parts.size() >= 5) {
                try {
                    float hp = Float.parseFloat(decodeLettersToNumbers(parts.get(0)));
                    float maxHp = Float.parseFloat(decodeLettersToNumbers(parts.get(1)));
                    double x = Double.parseDouble(decodeLettersToNumbers(parts.get(2)));
                    double y = Double.parseDouble(decodeLettersToNumbers(parts.get(3)));
                    double z = Double.parseDouble(decodeLettersToNumbers(parts.get(4)));
                    telemetryMap.put(cleanSender, new FriendTelemetry(cleanSender, hp, maxHp, x, y, z, System.currentTimeMillis()));
                } catch (NumberFormatException ignored) {}
            }
        }
    }

    public void tick(MinecraftClient client) {
        if (client.player == null) return;
        tickCounter++;
        long now = System.currentTimeMillis();

        if (!priorityQueue.isEmpty() && now - lastWhisperSentMs >= SERVER_CMD_COOLDOWN_MS) {
            String cmd = priorityQueue.poll();
            if (cmd != null && client.getNetworkHandler() != null) {
                lastModAutoWhisperMs = now;
                lastWhisperSentMs = now;
                lastSentPriorityCmd = cmd;
                client.getNetworkHandler().sendChatCommand(cmd);
            }
        } else if (priorityQueue.isEmpty() && !backgroundQueue.isEmpty() && now - lastWhisperSentMs >= BACKGROUND_COOLDOWN_MS) {
            String cmd = backgroundQueue.poll();
            if (cmd != null && client.getNetworkHandler() != null) {
                lastModAutoWhisperMs = now;
                lastWhisperSentMs = now;
                lastSentPriorityCmd = null;
                client.getNetworkHandler().sendChatCommand(cmd);
            }
        }

        if (tickCounter % 300 == 0 && !config.friends.isEmpty() && priorityQueue.isEmpty()) {
            String rawNums = String.format(Locale.ROOT, "%.1f_%.1f_%.1f_%.1f_%.1f",
                    client.player.getHealth() + client.player.getAbsorptionAmount(),
                    client.player.getMaxHealth(),
                    client.player.getX(), client.player.getY(), client.player.getZ());
            broadcastSafeToFriends(PREFIX_HP, encodeNumbersToLetters(rawNums));
        }
        telemetryMap.values().removeIf(t -> now - t.lastSeenMs() > 25_000L);
    }

    public void playNotificationSound(MinecraftClient client, boolean friendAlert) {
    }
}
