package com.friendsystemmod.mixin;

import com.friendsystemmod.FriendSystemModClient;
import com.friendsystemmod.friends.FriendManager;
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
    private static final Pattern INCOMING_WHISPER = Pattern.compile(
            "^(?:\\[)?([A-Za-z0-9_]{2,16})(?:\\])?\\s+(?:whispers to you|шепчет вам)(?:\\])?:\\s*(.+)$",
            Pattern.CASE_INSENSITIVE
    );
    private static final Pattern OUTGOING_WHISPER = Pattern.compile(
            "^(?:\\[)?(?:You|Вы)\\s+(?:whisper to|шепчете)\\s+([A-Za-z0-9_]{2,16})(?:\\])?:\\s*(.+)$",
            Pattern.CASE_INSENSITIVE
    );

    @Inject(
            method = "addMessage(Lnet/minecraft/text/Text;)V",
            at = @At("HEAD"),
            cancellable = true
    )
    private void friendsystemmod$interceptProtocolWhispers(
            Text message,
            CallbackInfo ci
    ) {
        if (message == null) return;
        String plain = message.getString();

        Matcher outMatcher = OUTGOING_WHISPER.matcher(plain.trim());
        if (outMatcher.matches()) {
            String body = outMatcher.group(2).trim();
            if (isProtocolPayload(body)) {
                ci.cancel();
                return;
            }
        }

        Matcher inMatcher = INCOMING_WHISPER.matcher(plain.trim());
        if (inMatcher.matches()) {
            String sender = inMatcher.group(1).trim();
            String body = inMatcher.group(2).trim();
            if (isProtocolPayload(body)) {
                FriendManager fm = FriendSystemModClient.getFriendManager();
                if (fm != null) {
                    if (body.startsWith(FriendManager.PREFIX_PING) && FriendSystemModClient.getPingManager() != null) {
                        FriendSystemModClient.getPingManager().receiveRemotePing(sender, body);
                    } else {
                        fm.handleIncomingProtocolMessage(sender, body);
                    }
                }
                ci.cancel();
            }
        }
    }

    private boolean isProtocolPayload(String body) {
        return body.equals(FriendManager.PREFIX_REQ)
                || body.equals(FriendManager.PREFIX_ACC)
                || body.startsWith(FriendManager.PREFIX_PING)
                || body.startsWith(FriendManager.PREFIX_HP);
    }
}
