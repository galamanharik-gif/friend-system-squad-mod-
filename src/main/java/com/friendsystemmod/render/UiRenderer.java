package com.friendsystemmod.render;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.PlayerSkinDrawer;
import net.minecraft.client.network.PlayerListEntry;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.MathHelper;

public final class UiRenderer {
    private static final Identifier DEFAULT_STEVE_SKIN = Identifier.ofVanilla("textures/entity/player/wide/steve.png");

    private UiRenderer() {}

    public static void fillRoundedRect(DrawContext ctx, int x, int y, int w, int h, int radius, int color) {
        if (w <= 0 || h <= 0) return;
        int r = Math.max(0, Math.min(radius, Math.min(w / 2, h / 2)));
        if (r == 0) {
            ctx.fill(x, y, x + w, y + h, color);
            return;
        }

        ctx.fill(x + r, y, x + w - r, y + h, color);
        ctx.fill(x, y + r, x + r, y + h - r, color);
        ctx.fill(x + w - r, y + r, x + w, y + h - r, color);

        for (int dy = 0; dy < r; dy++) {
            double distY = r - dy - 0.5;
            double chord = Math.sqrt(Math.max(0.0, r * r - distY * distY));
            int inset = r - (int) Math.round(chord);

            if (inset < r) {
                ctx.fill(x + inset, y + dy, x + r, y + dy + 1, color);
                ctx.fill(x + w - r, y + dy, x + w - inset, y + dy + 1, color);

                ctx.fill(x + inset, y + h - 1 - dy, x + r, y + h - dy, color);
                ctx.fill(x + w - r, y + h - 1 - dy, x + w - inset, y + h - dy, color);
            }
        }
    }

    public static void drawRoundedOutline(DrawContext ctx, int x, int y, int w, int h, int radius, int color) {
        if (w <= 1 || h <= 1) return;
        int r = Math.max(0, Math.min(radius, Math.min(w / 2, h / 2)));
        if (r == 0) {
            ctx.fill(x, y, x + w, y + 1, color);
            ctx.fill(x, y + h - 1, x + w, y + h, color);
            ctx.fill(x, y + 1, x + 1, y + h - 1, color);
            ctx.fill(x + w - 1, y + 1, x + w, y + h - 1, color);
            return;
        }

        ctx.fill(x + r, y, x + w - r, y + 1, color);
        ctx.fill(x + r, y + h - 1, x + w - r, y + h, color);
        ctx.fill(x, y + r, x + 1, y + h - r, color);
        ctx.fill(x + w - 1, y + r, x + w, y + h - r, color);

        int prevInset = r;
        for (int dy = 0; dy < r; dy++) {
            double distY = r - dy - 0.5;
            double chord = Math.sqrt(Math.max(0.0, r * r - distY * distY));
            int inset = r - (int) Math.round(chord);
            int span = Math.max(1, prevInset - inset);

            ctx.fill(x + inset, y + dy, x + inset + span, y + dy + 1, color);
            ctx.fill(x + w - inset - span, y + dy, x + w - inset, y + dy + 1, color);

            ctx.fill(x + inset, y + h - 1 - dy, x + inset + span, y + h - dy, color);
            ctx.fill(x + w - inset - span, y + h - 1 - dy, x + w - inset, y + h - dy, color);

            prevInset = inset;
        }
    }

    public static void drawNeonGlow(DrawContext ctx, int x, int y, int w, int h, int radius, int glowColor, int layers) {
        // Subtle clean shadow instead of heavy glowing halos
        int shadowCol = 0x38000000;
        fillRoundedRect(ctx, x + 2, y + 3, w, h, radius, shadowCol);
    }

    public static void drawGlassCard(DrawContext ctx, int x, int y, int w, int h, int radius, int bgColor, int borderColor, boolean glow) {
        if (glow) {
            drawNeonGlow(ctx, x, y, w, h, radius, borderColor, 1);
        }
        fillRoundedRect(ctx, x, y, w, h, radius, bgColor);
        drawRoundedOutline(ctx, x, y, w, h, radius, borderColor);
    }

    public static void drawProgressBar(DrawContext ctx, int x, int y, int w, int h, float progress, int startColor, int endColor) {
        float clamped = MathHelper.clamp(progress, 0f, 1f);
        int radius = h / 2;
        fillRoundedRect(ctx, x, y, w, h, radius, 0xCC0D1117);
        int fillW = Math.round(w * clamped);
        if (fillW > 0) {
            int activeCol = lerpColor(startColor, endColor, clamped);
            fillRoundedRect(ctx, x, y, Math.max(h, fillW), h, radius, activeCol);
        }
    }

    public static void drawToggleSwitch(DrawContext ctx, int x, int y, int w, int h, float animProgress, int accentColor) {
        int trackColor = lerpColor(0xFF21262D, withAlpha(accentColor, 0xDD), animProgress);
        int borderColor = lerpColor(0xFF30363D, accentColor, animProgress);
        int radius = h / 2;
        fillRoundedRect(ctx, x, y, w, h, radius, trackColor);
        drawRoundedOutline(ctx, x, y, w, h, radius, borderColor);

        int knobSize = h - 4;
        int travel = w - knobSize - 4;
        int knobX = x + 2 + Math.round(travel * animProgress);
        int knobY = y + 2;
        fillRoundedRect(ctx, knobX, knobY, knobSize, knobSize, knobSize / 2, 0xFFF0F6FC);
    }

    public static void drawPlayerHead(DrawContext ctx, MinecraftClient client, String playerName, int x, int y, int size) {
        Identifier skin = DEFAULT_STEVE_SKIN;
        if (client != null && client.getNetworkHandler() != null && playerName != null) {
            for (PlayerListEntry entry : client.getNetworkHandler().getPlayerList()) {
                if (entry.getProfile().getName().equalsIgnoreCase(playerName)) {
                    skin = entry.getSkinTextures().texture();
                    break;
                }
            }
        }
        fillRoundedRect(ctx, x - 1, y - 1, size + 2, size + 2, 2, 0x66000000);
        PlayerSkinDrawer.draw(ctx, skin, x, y, size, true, false, 0xFFFFFFFF);
    }

    public static void drawBadge(DrawContext ctx, TextRenderer tr, String text, int x, int y, int accentColor) {
        int padX = 5;
        int w = tr.getWidth(text) + padX * 2;
        int h = 12;
        fillRoundedRect(ctx, x, y, w, h, 3, 0xCC161B22);
        drawRoundedOutline(ctx, x, y, w, h, 3, withAlpha(accentColor, 0x88));
        ctx.drawTextWithShadow(tr, text, x + padX, y + 2, accentColor);
    }

    public static int withAlpha(int argb, int alpha) {
        return ((alpha & 0xFF) << 24) | (argb & 0x00FFFFFF);
    }

    public static int lerpColor(int c1, int c2, float t) {
        t = MathHelper.clamp(t, 0f, 1f);
        int a1 = (c1 >> 24) & 0xFF, r1 = (c1 >> 16) & 0xFF, g1 = (c1 >> 8) & 0xFF, b1 = c1 & 0xFF;
        int a2 = (c2 >> 24) & 0xFF, r2 = (c2 >> 16) & 0xFF, g2 = (c2 >> 8) & 0xFF, b2 = c2 & 0xFF;
        int a = Math.round(a1 + (a2 - a1) * t);
        int r = Math.round(r1 + (r2 - r1) * t);
        int g = Math.round(g1 + (g2 - g1) * t);
        int b = Math.round(b1 + (b2 - b1) * t);
        return (a << 24) | (r << 16) | (g << 8) | b;
    }
}
