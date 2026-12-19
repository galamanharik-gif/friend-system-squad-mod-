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

    // Универсальный формат: [FSM|SenderNick|Payload] — сработает на любом сервере (FunTime, ReallyWorld, HolyWorld и др.)
    private static final Pattern UNIVERSAL_FSM_PACKET = Pattern.compile("\\[FSM\\|([A-Za-z0-9_]{2,16})\\|([^\\]]+)\\]");

    @Inject(
            method = "addMessage(Lnet/minecraft/text/Text;)V",
            at = @At("HEAD"),
            cancellable = true
    )
    private void friendsystemmod$interceptProtocolWhispers(Text message, CallbackInfo ci) {
        if (message == null) return;

        // Очищаем текст от всех цветовых и форматирующих кодов (§a, §l, hex и т.д.)
        String cleanText = message.getString().replaceAll("§.", "");

        if (!cleanText.contains("[FSM|")) return;

        Matcher matcher = UNIVERSAL_FSM_PACKET.matcher(cleanText);
        if (matcher.find()) {
            String sender = matcher.group(1).trim();
            String body = matcher.group(2).trim();

            MinecraftClient client = MinecraftClient.getInstance();
            String myName = (client.player != null) ? client.player.getName().getString() : "";

            // Если отправитель НЕ мы сами (то есть это входящее сообщение, а не эхо нашего /msg)
            if (!sender.equalsIgnoreCase(myName)) {
                FriendManager fm = FriendSystemModClient.getFriendManager();
                if (fm != null) {
                    if (body.startsWith(FriendManager.PREFIX_PING) && FriendSystemModClient.getPingManager() != null) {
                        FriendSystemModClient.getPingManager().receiveRemotePing(sender, body);
                    } else {
                        fm.handleIncomingProtocolMessage(sender, body);
                    }
                }
            }

            // В любом случае скрываем техническое сообщение из чата (и входящее, и исходящее)
            ci.cancel();
        }
    }
}
