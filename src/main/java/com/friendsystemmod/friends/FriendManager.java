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
        // Если сервер заблокировал команду из-за КД — ставим последнюю метку обратно в очередь на повторную отправку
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
            backgroundQueue.clear(); // Очищаем фоновый HP, чтобы не мешал метке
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

package com.friendsystemmod.mixin;

import com.friendsystemmod.FriendSystemModClient;
import com.friendsystemmod.friends.FriendManager;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.hud.ChatHud;
import net.minecraft.text.Text;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Mixin(ChatHud.class)
public class ChatHudMixin {

    private static final Pattern SAFE_FSM_PACKET = Pattern.compile("\\b(fsmreq|fsmacc|fsmhp|fsmping)\\s+([A-Za-z0-9_]{2,16})(?:\\s+(.+))?$");
    private static String lastProcessedPacket = "";
    private static long lastProcessedTimeMs = 0L;

    @Inject(
            method = "addMessage(Lnet/minecraft/text/Text;)V",
            at = @At("HEAD"),
            cancellable = true
    )
    private void friendsystemmod$interceptProtocolWhispers(Text message, CallbackInfo ci) {
        if (message == null) return;

        String cleanText = message.getString().replaceAll("§.", "").trim();
        String lower = cleanText.toLowerCase();

        long sinceModWhisper = System.currentTimeMillis() - FriendManager.lastModAutoWhisperMs;
        if (sinceModWhisper >= 0 && sinceModWhisper <= 3500L) {
            if (lower.contains("подождите! команда будет доступна")
                    || lower.contains("до выполнения команды осталось")) {
                FriendManager.muteServerPopUntilMs = System.currentTimeMillis() + 350L;
                if (FriendSystemModClient.getFriendManager() != null) {
                    FriendSystemModClient.getFriendManager().notifyServerCommandBlocked();
                }
                ci.cancel();
                return;
            }
            if (lower.contains("в режиме afk")
                    || lower.contains("может не увидеть сообщение")
                    || lower.contains("запрещенный айпи") || lower.contains("запрещённый айпи")
                    || lower.contains("игрок не в сети") || lower.contains("не найден")
                    || lower.contains("отключил личные сообщения")) {
                FriendManager.muteServerPopUntilMs = System.currentTimeMillis() + 350L;
                ci.cancel();
                return;
            }
        }

        if (!cleanText.contains("fsmreq ") && !cleanText.contains("fsmacc ")
                && !cleanText.contains("fsmhp ") && !cleanText.contains("fsmping ")) {
            return;
        }

        Matcher matcher = SAFE_FSM_PACKET.matcher(cleanText);
        if (matcher.find()) {
            FriendManager.muteServerPopUntilMs = System.currentTimeMillis() + 350L;

            String type = matcher.group(1).trim();
            String sender = matcher.group(2).trim();
            String payload = matcher.group(3) != null ? matcher.group(3).trim() : "";

            long now = System.currentTimeMillis();
            String dedupKey = type + ":" + sender + ":" + payload;
            if (dedupKey.equals(lastProcessedPacket) && now - lastProcessedTimeMs < 500L) {
                ci.cancel();
                return;
            }
            lastProcessedPacket = dedupKey;
            lastProcessedTimeMs = now;

            MinecraftClient client = MinecraftClient.getInstance();
            String myName = (client.player != null) ? client.player.getName().getString() : "";

            if (!sender.equalsIgnoreCase(myName)) {
                FriendManager fm = FriendSystemModClient.getFriendManager();
                if (fm != null) {
                    if (type.equals("fsmping") && FriendSystemModClient.getPingManager() != null) {
                        FriendSystemModClient.getPingManager().receiveRemotePing(sender, payload);
                    } else {
                        fm.handleIncomingSafePacket(type, sender, payload);
                    }
                }
            }

            ci.cancel();
        }
    }
}
