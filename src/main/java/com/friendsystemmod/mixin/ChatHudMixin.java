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
        if (sinceModWhisper >= 0 && sinceModWhisper <= 2500L) {
            if (lower.contains("подождите! команда будет доступна")
                    || lower.contains("до выполнения команды осталось")
                    || lower.contains("запрещенный айпи") || lower.contains("запрещённый айпи")
                    || lower.contains("игрок не в сети") || lower.contains("не найден")
                    || lower.contains("отключил личные сообщения")) {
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
            String type = matcher.group(1).trim();
            String sender = matcher.group(2).trim();
            String payload = matcher.group(3) != null ? matcher.group(3).trim() : "";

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
