package com.friendsystemmod.gui;

import com.friendsystemmod.config.ModConfig;
import com.friendsystemmod.render.UiRenderer;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.util.math.MathHelper;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

public class ToastManager {
    public record ToastItem(String title, String subtitle, String avatarPlayer, int accentColor, long createdAtMs, long durationMs) {}

    private final ModConfig config;
    private final List<ToastItem> toasts = new CopyOnWriteArrayList<>();

    public ToastManager(ModConfig config) {
        this.config = config;
    }

    public void push(String title, String subtitle, String avatarPlayer, int accentColor) {
        if (!config.showToasts) return;
        toasts.add(new ToastItem(title, subtitle, avatarPlayer, accentColor, System.currentTimeMillis(), 3800L));
        while (toasts.size() > 3) {
            toasts.remove(0);
        }
    }

    public void tick() {
        long now = System.currentTimeMillis();
        toasts.removeIf(t -> now - t.createdAtMs() > t.durationMs());
    }

    public void render(DrawContext context, MinecraftClient client) {
        if (toasts.isEmpty() || !config.showToasts) return;
        TextRenderer tr = client.textRenderer;
        int screenW = client.getWindow().getScaledWidth();
        long now = System.currentTimeMillis();

        int cardW = 156;
        int cardH = 30;
        int y = 10;

        for (ToastItem toast : toasts) {
            long elapsed = now - toast.createdAtMs();
            float inT = MathHelper.clamp(elapsed / 220f, 0f, 1f);
            float outT = MathHelper.clamp((toast.durationMs() - elapsed) / 280f, 0f, 1f);
            float slide = 1f - (float) Math.pow(1f - Math.min(inT, outT), 3);

            int targetX = screenW - cardW - 10;
            int startX = screenW + 10;
            int x = Math.round(startX + (targetX - startX) * slide);

            UiRenderer.drawGlassCard(
                    context,
                    x,
                    y,
                    cardW,
                    cardH,
                    7,
                    config.getCardBackgroundColor(),
                    toast.accentColor(),
                    false
            );

            UiRenderer.fillRoundedRect(context, x + 3, y + 4, 2, cardH - 8, 1, toast.accentColor());

            int textX = x + 9;
            if (toast.avatarPlayer() != null && !toast.avatarPlayer().isEmpty()) {
                UiRenderer.drawPlayerHead(context, client, toast.avatarPlayer(), x + 8, y + 7, 16);
                textX = x + 28;
            }

            context.drawTextWithShadow(tr, tr.trimToWidth(toast.title(), cardW - (textX - x) - 6), textX, y + 5, toast.accentColor());
            context.drawTextWithShadow(tr, tr.trimToWidth(toast.subtitle(), cardW - (textX - x) - 6), textX, y + 16, 0xFFE2E8F0);

            y += cardH + 5;
        }
    }
}
