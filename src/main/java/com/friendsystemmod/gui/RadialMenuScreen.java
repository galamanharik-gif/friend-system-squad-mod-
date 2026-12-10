package com.friendsystemmod.gui;

import com.friendsystemmod.config.ModConfig;
import com.friendsystemmod.friends.FriendManager;
import com.friendsystemmod.pings.PingManager;
import com.friendsystemmod.render.HudOverlayRenderer;
import com.friendsystemmod.render.UiRenderer;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;

public class RadialMenuScreen extends Screen {
    public enum Sector {
        DANGER("ОПАСНОСТЬ", "⚠", 0xFFFF3B5C),
        WAYPOINT("ТОЧКА", "◆", 0xFF00F0FF),
        REGROUP("СБОР", "✚", 0xFF10B981),
        LOOT("ЛУТ", "✦", 0xFFFBBF24),
        INVITE("ИНВАЙТ", "◈", 0xFFD946EF),
        SETTINGS("МЕНЮ", "⚙", 0xFF38BDF8);

        public final String title;
        public final String icon;
        public final int color;

        Sector(String title, String icon, int color) {
            this.title = title;
            this.icon = icon;
            this.color = color;
        }
    }

    private final ModConfig config;
    private final FriendManager friendManager;
    private final PingManager pingManager;
    private final ToastManager toastManager;
    private final HudOverlayRenderer hudRenderer;

    private int activeSectorIndex = -1;
    private int lastSoundSector = -1;
    private float openProgress = 0.0f;
    private final float[] sectorHoverAnim = new float[6];

    public RadialMenuScreen(ModConfig config, FriendManager friendManager, PingManager pingManager, ToastManager toastManager) {
        super(Text.literal("Radial Tactical Wheel"));
        this.config = config;
        this.friendManager = friendManager;
        this.pingManager = pingManager;
        this.toastManager = toastManager;
        this.hudRenderer = new HudOverlayRenderer(config, friendManager, pingManager, toastManager);
    }

    @Override
    public void tick() {
        super.tick();
        if (openProgress < 1.0f) {
            openProgress = Math.min(1.0f, openProgress + 0.22f);
        }
        for (int i = 0; i < 6; i++) {
            float target = (i == activeSectorIndex) ? 1.0f : 0.0f;
            sectorHoverAnim[i] += (target - sectorHoverAnim[i]) * 0.28f;
        }
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        MinecraftClient client = MinecraftClient.getInstance();
        context.fill(0, 0, this.width, this.height, 0x5504070E);

        int cx = this.width / 2;
        int cy = this.height / 2;

        double dx = mouseX - cx;
        double dy = mouseY - cy;
        double dist = Math.sqrt(dx * dx + dy * dy);

        if (dist >= 20.0) {
            double angleRad = Math.atan2(dy, dx) + Math.PI / 2.0;
            double deg = Math.toDegrees(angleRad);
            if (deg < 0) deg += 360.0;
            double shifted = (deg + 30.0) % 360.0;
            activeSectorIndex = (int) (shifted / 60.0) % 6;
        } else {
            activeSectorIndex = -1;
        }

        if (activeSectorIndex != -1 && activeSectorIndex != lastSoundSector) {
            lastSoundSector = activeSectorIndex;
            if (config.soundNotifications && client.player != null) {
                client.player.playSound(SoundEvents.UI_BUTTON_CLICK.value(), 0.35f, 1.65f);
            }
        }

        float ease = 1f - (float) Math.pow(1f - openProgress, 3);
        int baseRadius = Math.round(74 * ease);
        int accent = config.getAccentColor();

        UiRenderer.drawRoundedOutline(context, cx - baseRadius - 22, cy - baseRadius - 22,
                (baseRadius + 22) * 2, (baseRadius + 22) * 2, baseRadius + 22, UiRenderer.withAlpha(accent, 0x33));

        Sector[] sectors = Sector.values();
        for (int i = 0; i < sectors.length; i++) {
            Sector s = sectors[i];
            double deg = i * 60.0 - 90.0;
            double rad = Math.toRadians(deg);

            float hover = sectorHoverAnim[i];
            int pop = Math.round(hover * 6f);
            int sx = cx + Math.round((float) Math.cos(rad) * (baseRadius + pop));
            int sy = cy + Math.round((float) Math.sin(rad) * (baseRadius + pop));

            int nodeW = 68;
            int nodeH = 26;
            int nx = sx - nodeW / 2;
            int ny = sy - nodeH / 2;

            boolean isSelected = (i == activeSectorIndex);
            int nodeBg = isSelected ? UiRenderer.withAlpha(s.color, 0x38) : config.getCardBackgroundColor();
            int nodeBorder = isSelected ? s.color : UiRenderer.withAlpha(s.color, 0x77);

            UiRenderer.drawGlassCard(context, nx, ny, nodeW, nodeH, 7, nodeBg, nodeBorder, isSelected);
            context.drawCenteredTextWithShadow(this.textRenderer, s.icon + " " + s.title, sx, ny + 9, isSelected ? 0xFFFFFFFF : s.color);
        }

        int hubR = 30;
        Sector hubSector = (activeSectorIndex >= 0) ? sectors[activeSectorIndex] : null;
        int hubBorder = hubSector != null ? hubSector.color : accent;
        UiRenderer.drawGlassCard(context, cx - hubR, cy - hubR, hubR * 2, hubR * 2, hubR, config.getPanelBackgroundColor(), hubBorder, true);

        if (hubSector != null) {
            context.drawCenteredTextWithShadow(this.textRenderer, hubSector.icon, cx, cy - 10, hubSector.color);
            context.drawCenteredTextWithShadow(this.textRenderer, hubSector.title, cx, cy + 1, 0xFFFFFFFF);
        } else {
            context.drawCenteredTextWithShadow(this.textRenderer, "◈", cx, cy - 9, accent);
            context.drawCenteredTextWithShadow(this.textRenderer, "RADIAL", cx, cy + 2, 0xFFF8FAFC);
        }

        super.render(context, mouseX, mouseY, delta);
        hudRenderer.renderSquadHud(context, client, false, -1, -1, -1, -1);
        toastManager.render(context, client);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0 && activeSectorIndex >= 0) {
            executeSectorAction(Sector.values()[activeSectorIndex]);
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean keyReleased(int keyCode, int scanCode, int modifiers) {
        if (keyCode == GLFW.GLFW_KEY_V) {
            if (activeSectorIndex >= 0) {
                executeSectorAction(Sector.values()[activeSectorIndex]);
            } else {
                this.close();
            }
            return true;
        }
        return super.keyReleased(keyCode, scanCode, modifiers);
    }

    private void executeSectorAction(Sector sector) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.player == null) {
            this.close();
            return;
        }

        switch (sector) {
            case DANGER -> {
                pingManager.pingLookTarget(client, PingManager.PingType.DANGER);
                this.close();
            }
            case WAYPOINT -> {
                pingManager.pingLookTarget(client, PingManager.PingType.WAYPOINT);
                this.close();
            }
            case REGROUP -> {
                pingManager.pingLookTarget(client, PingManager.PingType.REGROUP);
                this.close();
            }
            case LOOT -> {
                pingManager.pingLookTarget(client, PingManager.PingType.LOOT);
                this.close();
            }
            case INVITE -> {
                PlayerEntity looked = pingManager.getLookedAtPlayer(client, 24.0);
                if (looked != null) {
                    friendManager.sendFriendRequest(looked.getName().getString());
                } else {
                    toastManager.push("Нет цели", "Наведите прицел на игрока", "", 0xFFFBBF24);
                }
                this.close();
            }
            case SETTINGS -> {
                client.setScreen(new FriendSystemScreen(config, friendManager, pingManager, toastManager));
            }
        }
    }

    @Override
    public void renderBackground(DrawContext context, int mouseX, int mouseY, float delta) {}

    @Override
    public boolean shouldPause() {
        return false;
    }
}
