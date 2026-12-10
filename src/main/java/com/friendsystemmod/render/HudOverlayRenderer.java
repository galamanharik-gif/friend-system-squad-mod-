package com.friendsystemmod.render;

import com.friendsystemmod.config.ModConfig;
import com.friendsystemmod.friends.FriendManager;
import com.friendsystemmod.gui.ToastManager;
import com.friendsystemmod.pings.PingManager;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.entity.player.PlayerEntity;

import java.util.ArrayList;
import java.util.List;

public class HudOverlayRenderer {
    private final ModConfig config;
    private final FriendManager friendManager;
    private final PingManager pingManager;
    private final ToastManager toastManager;

    public HudOverlayRenderer(ModConfig config, FriendManager friendManager, PingManager pingManager, ToastManager toastManager) {
        this.config = config;
        this.friendManager = friendManager;
        this.pingManager = pingManager;
        this.toastManager = toastManager;
    }

    public void render(DrawContext context, float tickDelta) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.player == null || client.world == null || client.options.hudHidden) return;

        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        if (config.showCompass) {
            renderTopCompass(context, client);
        }

        if (config.showSquadHud) {
            renderSquadHud(context, client, false, -1, -1, -1, -1);
        }

        if (config.showOffscreenIndicators) {
            renderOffscreenIndicators(context, client);
        }

        toastManager.render(context, client);
        RenderSystem.defaultBlendFunc();
    }

    public void renderSquadHud(
            DrawContext context,
            MinecraftClient client,
            boolean editMode,
            int avoidX,
            int avoidY,
            int avoidW,
            int avoidH
    ) {
        if (client.player == null) return;
        List<OnlineFriendEntry> online = collectOnlineFriends(client);
        if (online.isEmpty() && !editMode) return;

        if (online.isEmpty() && editMode) {
            online.add(new OnlineFriendEntry("SquadMember_1", 18f, 20f, 24.0, null, null, true));
            online.add(new OnlineFriendEntry("SquadMember_2", 5f, 20f, 62.0, null, null, false));
        }

        int cardW = 144;
        int cardH = 29;
        int gap = 5;
        int scaledW = Math.round(cardW * config.hudScale);
        int scaledH = Math.round((online.size() * (cardH + gap) - gap) * config.hudScale);

        int drawX = config.squadHudX;
        int drawY = config.squadHudY;

        // Prevent Squad HUD from overlapping the main menu window when open
        if (editMode && avoidW > 0 && avoidH > 0) {
            boolean overlapsX = drawX < avoidX + avoidW + 6 && drawX + scaledW > avoidX - 6;
            boolean overlapsY = drawY - 16 < avoidY + avoidH + 6 && drawY + scaledH > avoidY - 6;
            if (overlapsX && overlapsY) {
                if (avoidX - scaledW - 10 >= 6) {
                    drawX = avoidX - scaledW - 10;
                } else {
                    drawX = 8;
                    drawY = Math.max(22, avoidY + avoidH + 18);
                }
            }
        }

        context.getMatrices().push();
        context.getMatrices().translate(drawX, drawY, 0);
        context.getMatrices().scale(config.hudScale, config.hudScale, 1.0f);

        int accent = config.getAccentColor();
        int cardBg = config.getCardBackgroundColor();
        TextRenderer tr = client.textRenderer;

        if (editMode) {
            int totalH = online.size() * (cardH + gap) - gap;
            UiRenderer.drawGlassCard(context, -4, -15, cardW + 8, totalH + 19, 8, 0x55090E1A, accent, false);
            context.drawTextWithShadow(tr, "✥ SQUAD HUD (DRAG)", 2, -11, accent);
        }

        int y = 0;
        for (OnlineFriendEntry entry : online) {
            boolean lowHp = entry.hp <= config.lowHpThreshold;
            float pulse = (float) (0.5 + 0.5 * Math.sin(System.currentTimeMillis() / 480.0));
            int borderCol = lowHp
                    ? UiRenderer.lerpColor(0xFF991B1B, 0xFFFF3B5C, pulse)
                    : UiRenderer.withAlpha(accent, 0xCC);

            UiRenderer.drawGlassCard(context, 0, y, cardW, cardH, 7, cardBg, borderCol, lowHp);
            UiRenderer.drawPlayerHead(context, client, entry.name, 5, y + 6, 17);

            int dotCol = entry.inRenderRange ? 0xFF10B981 : 0xFF38BDF8;
            UiRenderer.fillRoundedRect(context, 19, y + 20, 4, 4, 2, dotCol);

            String title = (lowHp ? "⚠ " : "") + tr.trimToWidth(entry.name, 74);
            context.drawTextWithShadow(tr, title, 27, y + 5, lowHp ? 0xFFFF6B81 : 0xFFF8FAFC);

            String distStr = entry.distance >= 0 ? String.format("%.0fm", entry.distance) : "ON";
            int distW = tr.getWidth(distStr);
            context.drawTextWithShadow(tr, distStr, cardW - distW - 6, y + 5, 0xFF94A3B8);

            int barX = 27;
            int barY = y + 17;
            int barW = cardW - 33;
            int barH = 5;
            float ratio = entry.maxHp > 0 ? entry.hp / entry.maxHp : 1f;
            int startHpCol = lowHp ? 0xFFDC2626 : 0xFFF59E0B;
            int endHpCol = lowHp ? 0xFFFF3B5C : accent;
            UiRenderer.drawProgressBar(context, barX, barY, barW, barH, ratio, startHpCol, endHpCol);

            y += cardH + gap;
        }

        context.getMatrices().pop();
    }

    private void renderTopCompass(DrawContext context, MinecraftClient client) {
        if (client.player == null) return;
        int screenW = client.getWindow().getScaledWidth();
        int compassW = 200;
        int compassH = 18;
        int x = (screenW - compassW) / 2;
        int y = 6;

        int accent = config.getAccentColor();
        UiRenderer.drawGlassCard(context, x, y, compassW, compassH, 9, config.getPanelBackgroundColor(), UiRenderer.withAlpha(accent, 0xBB), false);

        float yaw = normalizeYaw(client.player.getYaw());
        int centerX = x + compassW / 2;
        TextRenderer tr = client.textRenderer;

        String[] dirs = {"S", "SW", "W", "NW", "N", "NE", "E", "SE"};
        for (int i = 0; i < dirs.length; i++) {
            float dirAngle = i * 45f;
            float diff = wrapDegrees(dirAngle - yaw);
            if (Math.abs(diff) <= 85f) {
                int tx = centerX + Math.round((diff / 85f) * (compassW / 2f - 12));
                boolean major = (i % 2 == 0);
                int col = dirs[i].equals("N") ? 0xFFFF3B5C : (major ? 0xFFF8FAFC : 0xFF64748B);
                context.drawCenteredTextWithShadow(tr, dirs[i], tx, y + 5, col);
            }
        }

        context.fill(centerX, y + 1, centerX + 1, y + 4, accent);
        String degText = String.format("%03.0f°", yaw);
        int pillW = tr.getWidth(degText) + 6;
        UiRenderer.fillRoundedRect(context, centerX - pillW / 2, y + compassH - 2, pillW, 10, 3, 0xEE0B101B);
        UiRenderer.drawRoundedOutline(context, centerX - pillW / 2, y + compassH - 2, pillW, 10, 3, accent);
        context.drawCenteredTextWithShadow(tr, degText, centerX, y + compassH - 1, accent);

        for (OnlineFriendEntry friend : collectOnlineFriends(client)) {
            if (friend.worldX == null || friend.worldZ == null) continue;
            float angleToFriend = angleToPoint(client.player.getX(), client.player.getZ(), friend.worldX, friend.worldZ);
            float diff = wrapDegrees(angleToFriend - yaw);
            if (Math.abs(diff) <= 85f) {
                int bx = centerX + Math.round((diff / 85f) * (compassW / 2f - 12));
                UiRenderer.fillRoundedRect(context, bx - 2, y + 2, 4, 3, 1, accent);
            }
        }

        for (PingManager.PingMarker ping : pingManager.getActivePings()) {
            float angleToPing = angleToPoint(client.player.getX(), client.player.getZ(), ping.x(), ping.z());
            float diff = wrapDegrees(angleToPing - yaw);
            if (Math.abs(diff) <= 85f) {
                int bx = centerX + Math.round((diff / 85f) * (compassW / 2f - 12));
                UiRenderer.fillRoundedRect(context, bx - 2, y + compassH - 5, 4, 3, 1, ping.color());
            }
        }
    }

    private void renderOffscreenIndicators(DrawContext context, MinecraftClient client) {
        if (client.player == null) return;
        int screenW = client.getWindow().getScaledWidth();
        int screenH = client.getWindow().getScaledHeight();
        int cx = screenW / 2;
        int cy = screenH / 2;
        float radiusX = Math.min(screenW * 0.36f, 175f);
        float radiusY = Math.min(screenH * 0.34f, 110f);
        float yaw = normalizeYaw(client.player.getYaw());

        for (PingManager.PingMarker ping : pingManager.getActivePings()) {
            float targetAngle = angleToPoint(client.player.getX(), client.player.getZ(), ping.x(), ping.z());
            float diff = wrapDegrees(targetAngle - yaw);
            if (Math.abs(diff) > 55f) {
                double rad = Math.toRadians(diff - 90f);
                int ix = cx + Math.round((float) Math.cos(rad) * radiusX);
                int iy = cy + Math.round((float) Math.sin(rad) * radiusY);
                UiRenderer.fillRoundedRect(context, ix - 8, iy - 8, 16, 16, 8, 0xCC0B101B);
                UiRenderer.drawRoundedOutline(context, ix - 8, iy - 8, 16, 16, 8, ping.color());
                context.drawCenteredTextWithShadow(client.textRenderer, ping.type().icon, ix, iy - 4, ping.color());
            }
        }
    }

    private List<OnlineFriendEntry> collectOnlineFriends(MinecraftClient client) {
        List<OnlineFriendEntry> result = new ArrayList<>();
        if (client.getNetworkHandler() == null || client.player == null) return result;

        for (String friendName : friendManager.getFriends()) {
            boolean inTab = client.getNetworkHandler().getPlayerList().stream()
                    .anyMatch(e -> e.getProfile().getName().equalsIgnoreCase(friendName));
            if (!inTab) continue;

            PlayerEntity worldPlayer = client.world != null ? client.world.getPlayers().stream()
                    .filter(p -> p.getName().getString().equalsIgnoreCase(friendName))
                    .findFirst().orElse(null) : null;

            FriendManager.FriendTelemetry tel = friendManager.getTelemetryMap().get(friendName);

            float hp = 20f;
            float maxHp = 20f;
            double dist = -1;
            Double wx = null;
            Double wz = null;
            boolean inRender = false;

            if (worldPlayer != null) {
                hp = worldPlayer.getHealth() + worldPlayer.getAbsorptionAmount();
                maxHp = worldPlayer.getMaxHealth();
                dist = client.player.distanceTo(worldPlayer);
                wx = worldPlayer.getX();
                wz = worldPlayer.getZ();
                inRender = true;
            } else if (tel != null) {
                hp = tel.hp();
                maxHp = tel.maxHp();
                double dx = tel.x() - client.player.getX();
                double dy = tel.y() - client.player.getY();
                double dz = tel.z() - client.player.getZ();
                dist = Math.sqrt(dx * dx + dy * dy + dz * dz);
                wx = tel.x();
                wz = tel.z();
            }

            result.add(new OnlineFriendEntry(friendName, hp, maxHp, dist, wx, wz, inRender));
        }
        return result;
    }

    private float angleToPoint(double px, double pz, double tx, double tz) {
        double dx = tx - px;
        double dz = tz - pz;
        return normalizeYaw((float) (Math.toDegrees(Math.atan2(-dx, dz))));
    }

    private float normalizeYaw(float yaw) {
        float res = yaw % 360f;
        if (res < 0) res += 360f;
        return res;
    }

    private float wrapDegrees(float deg) {
        float d = (deg + 180f) % 360f;
        if (d < 0) d += 360f;
        return d - 180f;
    }

    private record OnlineFriendEntry(String name, float hp, float maxHp, double distance, Double worldX, Double worldZ, boolean inRenderRange) {}
}
