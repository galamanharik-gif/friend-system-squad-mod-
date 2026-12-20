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
