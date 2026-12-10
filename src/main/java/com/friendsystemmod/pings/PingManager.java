package com.friendsystemmod.pings;

import com.friendsystemmod.config.ModConfig;
import com.friendsystemmod.friends.FriendManager;
import com.friendsystemmod.gui.ToastManager;
import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.Entity;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.mob.HostileEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.projectile.ProjectileUtil;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.EntityHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CopyOnWriteArrayList;

public class PingManager {
    private static final int MAX_PINGS_PER_WINDOW = 5;
    private static final long RATE_WINDOW_MS = 10_000L;

    public enum PingType {
        WAYPOINT("Точка", "◆", 0xFF00F0FF),
        DANGER("Опасность", "⚠", 0xFFFF3B5C),
        LOOT("Лут", "✦", 0xFFFBBF24),
        REGROUP("Сбор", "✚", 0xFF10B981);

        public final String title;
        public final String icon;
        public final int defaultColor;

        PingType(String title, String icon, int defaultColor) {
            this.title = title;
            this.icon = icon;
            this.defaultColor = defaultColor;
        }
    }

    public record PingMarker(
            String author,
            PingType type,
            String label,
            double x,
            double y,
            double z,
            long createdAtMs,
            int color
    ) {
        public boolean isExpired(int lifetimeSeconds) {
            return System.currentTimeMillis() - createdAtMs > lifetimeSeconds * 1000L;
        }
    }

    private final ModConfig config;
    private final FriendManager friendManager;
    private final ToastManager toastManager;
    private final List<PingMarker> activePings = new CopyOnWriteArrayList<>();
    private final Deque<Long> localPingTimestamps = new ArrayDeque<>();

    public PingManager(ModConfig config, FriendManager friendManager, ToastManager toastManager) {
        this.config = config;
        this.friendManager = friendManager;
        this.toastManager = toastManager;
    }

    public List<PingMarker> getActivePings() {
        return activePings;
    }

    public void tick() {
        activePings.removeIf(p -> p.isExpired(config.pingLifetimeSeconds));
        long now = System.currentTimeMillis();
        while (!localPingTimestamps.isEmpty() && now - localPingTimestamps.peekFirst() > RATE_WINDOW_MS) {
            localPingTimestamps.pollFirst();
        }
    }

    private boolean canPlaceLocalPing(long now) {
        while (!localPingTimestamps.isEmpty() && now - localPingTimestamps.peekFirst() > RATE_WINDOW_MS) {
            localPingTimestamps.pollFirst();
        }
        if (localPingTimestamps.size() >= MAX_PINGS_PER_WINDOW) {
            long oldest = localPingTimestamps.peekFirst();
            long waitSec = Math.max(1L, (RATE_WINDOW_MS - (now - oldest) + 999L) / 1000L);
            toastManager.push(
                    "Лимит меток",
                    "Макс. 5 меток за 10 сек. (жди " + waitSec + "с)",
                    "",
                    0xFFFF3B5C
            );
            return false;
        }
        localPingTimestamps.addLast(now);
        return true;
    }

    public void addLocalPingAndBroadcast(PingType type, double x, double y, double z, String label) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.player == null) return;

        long now = System.currentTimeMillis();
        if (!canPlaceLocalPing(now)) return;

        String author = client.player.getName().getString();
        // Keep only one active ping per player: remove previous ping from this author
        activePings.removeIf(p -> p.author().equalsIgnoreCase(author));

        int color = (type == PingType.WAYPOINT) ? config.getAccentColor() : type.defaultColor;
        PingMarker marker = new PingMarker(author, type, label, x, y, z, now, color);
        activePings.add(marker);
        friendManager.playNotificationSound(client, false);

        toastManager.push(
                type.icon + " " + label,
                String.format(Locale.ROOT, "%.0f, %.0f, %.0f", x, y, z),
                author,
                color
        );

        String payload = String.format(Locale.ROOT, "%s%s:%.1f:%.1f:%.1f:%s",
                FriendManager.PREFIX_PING, type.name(), x, y, z, label.replace(":", " "));
        friendManager.broadcastToFriends(payload);
    }

    public void receiveRemotePing(String author, String rawPayload) {
        if (!rawPayload.startsWith(FriendManager.PREFIX_PING)) return;
        String[] parts = rawPayload.substring(FriendManager.PREFIX_PING.length()).split(":", 5);
        if (parts.length >= 4) {
            try {
                PingType type;
                try {
                    type = PingType.valueOf(parts[0]);
                } catch (IllegalArgumentException e) {
                    type = PingType.WAYPOINT;
                }
                double x = Double.parseDouble(parts[1]);
                double y = Double.parseDouble(parts[2]);
                double z = Double.parseDouble(parts[3]);
                String label = parts.length >= 5 && !parts[4].isBlank() ? parts[4] : type.title;
                int color = (type == PingType.WAYPOINT) ? config.getSecondaryColor() : type.defaultColor;

                activePings.removeIf(p -> p.author().equalsIgnoreCase(author));
                activePings.add(new PingMarker(author, type, label, x, y, z, System.currentTimeMillis(), color));
                friendManager.playNotificationSound(MinecraftClient.getInstance(), false);
                toastManager.push(type.icon + " " + label, "От: " + author, author, color);
            } catch (NumberFormatException ignored) {
            }
        }
    }

    public PlayerEntity getLookedAtPlayer(MinecraftClient client, double maxRange) {
        if (client.player == null || client.world == null) return null;
        Vec3d eyePos = client.player.getCameraPosVec(1.0f);
        Vec3d lookVec = client.player.getRotationVec(1.0f);
        Vec3d endPos = eyePos.add(lookVec.multiply(maxRange));
        Box box = client.player.getBoundingBox().stretch(lookVec.multiply(maxRange)).expand(1.0);
        EntityHitResult entityHit = ProjectileUtil.raycast(
                client.player,
                eyePos,
                endPos,
                box,
                e -> e instanceof PlayerEntity && !e.isSpectator() && e != client.player,
                maxRange * maxRange
        );
        if (entityHit != null && entityHit.getEntity() instanceof PlayerEntity player) {
            return player;
        }
        return null;
    }

    public void pingLookTarget(MinecraftClient client, PingType forcedType) {
        if (client.player == null || client.world == null) return;
        double maxRange = Math.min(config.maxMarkerDistance, 180.0);
        Vec3d eyePos = client.player.getCameraPosVec(1.0f);
        Vec3d lookVec = client.player.getRotationVec(1.0f);
        Vec3d endPos = eyePos.add(lookVec.multiply(maxRange));

        HitResult blockHit = client.player.raycast(maxRange, 1.0f, false);
        Vec3d targetPos = endPos;
        PingType detectedType = forcedType != null ? forcedType : PingType.WAYPOINT;
        String label = detectedType.title;

        if (blockHit instanceof BlockHitResult bhr && bhr.getType() == HitResult.Type.BLOCK) {
            targetPos = bhr.getPos().add(0.0, 0.25, 0.0);
        }

        Box box = client.player.getBoundingBox().stretch(lookVec.multiply(maxRange)).expand(1.0);
        EntityHitResult entityHit = ProjectileUtil.raycast(
                client.player,
                eyePos,
                endPos,
                box,
                e -> !e.isSpectator() && e != client.player,
                maxRange * maxRange
        );
        if (entityHit != null) {
            Entity hitEntity = entityHit.getEntity();
            targetPos = hitEntity.getPos().add(0.0, hitEntity.getHeight() + 0.35, 0.0);
            label = hitEntity.getName().getString();
            if (forcedType == null) {
                if (hitEntity instanceof HostileEntity || (hitEntity instanceof PlayerEntity p && !friendManager.isFriend(p.getName().getString()))) {
                    detectedType = PingType.DANGER;
                } else if (hitEntity instanceof ItemEntity) {
                    detectedType = PingType.LOOT;
                }
            }
        }

        addLocalPingAndBroadcast(detectedType, targetPos.x, targetPos.y, targetPos.z, label);
    }
}
