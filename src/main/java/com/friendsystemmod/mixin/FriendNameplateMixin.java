package com.friendsystemmod.mixin;

import com.friendsystemmod.FriendSystemModClient;
import com.friendsystemmod.friends.FriendManager;
import net.minecraft.client.render.entity.EntityRenderer;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.text.MutableText;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(EntityRenderer.class)
public abstract class FriendNameplateMixin<T extends Entity> {

    @Inject(method = "getDisplayName", at = @At("RETURN"), cancellable = true)
    private void friendsystemmod$greenFriendName(T entity, CallbackInfoReturnable<Text> cir) {
        if (!(entity instanceof PlayerEntity player)) return;
        FriendManager fm = FriendSystemModClient.getFriendManager();
        if (fm == null) return;

        String name = player.getName().getString();
        if (fm.isFriend(name)) {
            Text original = cir.getReturnValue();
            if (original != null) {
                MutableText colored = original.copy().formatted(Formatting.GREEN);
                cir.setReturnValue(colored);
            }
        }
    }
}
