package com.friendsystemmod.mixin;

import com.friendsystemmod.friends.FriendManager;
import net.minecraft.client.gui.hud.ChatHud;
import net.minecraft.client.gui.hud.MessageIndicator;
import net.minecraft.network.message.MessageSignatureData;
import net.minecraft.text.Text;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Mixin(ChatHud.class)
public class ChatHudMixin {

    // Ищем пакет формата [FSM:TYPE:SENDER:PAYLOAD] в любом месте сообщения
    private static final Pattern FSM_PATTERN = Pattern.compile("\\[FSM:([A-Z_]+):([a-zA-Z0-9_]{3,16}):([^\\]]*)\\]");

    @Inject(
        method = "addMessage(Lnet/minecraft/text/Text;Lnet/minecraft/network/message/MessageSignatureData;Lnet/minecraft/client/gui/hud/MessageIndicator;)V",
        at = @At("HEAD"),
        cancellable = true
    )
    private void onAddMessage(Text message, MessageSignatureData signature, MessageIndicator indicator, CallbackInfo ci) {
        if (message == null) return;

        // Убираем все цветовые коды (§a, §f, hex-цвета), чтобы серверное оформление не ломало поиск
        String rawText = message.getString().replaceAll("§.", "");

        if (rawText.contains("[FSM:")) {
            Matcher matcher = FSM_PATTERN.matcher(rawText);
            if (matcher.find()) {
                String type = matcher.group(1);
                String sender = matcher.group(2);
                String payload = matcher.group(3);

                // Обрабатываем входящий пакет
                FriendManager.getInstance().handleIncomingPacket(type, sender, payload);
            }
            // Скрываем сообщение из чата (и входящее, и ваше исходящее подтверждение от сервера)
            ci.cancel();
        }
    }
}
