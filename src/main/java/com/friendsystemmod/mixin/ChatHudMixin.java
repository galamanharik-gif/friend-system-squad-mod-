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

    private static final Pattern UNIVERSAL_FSM_PACKET = Pattern.compile("\\[FSM\\|([A-Za-z0-9_]{2,16})\\|([^\\]]+)\\]");

    @Inject(
            method = "addMessage(Lnet/minecraft/text/Text;)V",
            at = @At("HEAD"),
            cancellable = true
    )
    private void friendsystemmod$interceptProtocolWhispers(Text message, CallbackInfo ci) {
        if (message == null) return;

        String cleanText = message.getString().replaceAll("§.", "");

        if (!cleanText.contains("[FSM|")) return;

        Matcher matcher = UNIVERSAL_FSM_PACKET.matcher(cleanText);
        if (matcher.find()) {
            String sender = matcher.group(1).trim();
            String body = matcher.group(2).trim();

            MinecraftClient client = MinecraftClient.getInstance();
            String myName = (client.player != null) ? client.player.getName().getString() : "";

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

            ci.cancel();
        }
    }
}
