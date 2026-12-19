package com.friendsystemmod.render;

import com.friendsystemmod.config.ModConfig;
import com.friendsystemmod.friends.FriendManager;
import com.friendsystemmod.pings.PingManager;
import com.mojang.blaze3d.systems.RenderSystem;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gl.ShaderProgramKeys;
import net.minecraft.client.render.*;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.math.RotationAxis;
import net.minecraft.util.math.Vec3d;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;

public class WorldOverlayRenderer {
    private static final int FRIEND_GREEN = 0xFF22C55E;

    private final ModConfig config;
    private final FriendManager friendManager;
    private final PingManager pingManager;

    public WorldOverlayRenderer(ModConfig config, FriendManager friendManager, PingManager pingManager) {
        this.config = config;
        this.friendManager = friendManager;
        this.pingManager = pingManager;
    }

    public void render(WorldRenderContext context) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.player == null || client.world == null || client.options.hudHidden) return;

        Vec3d cameraPos = context.camera().getPos();
        MatrixStack matrices = context.matrixStack();
        if (matrices == null) return;

        RenderSystem.enableBlend();
        RenderSystem.blendFuncSeparate(
                GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA,
                GL11.GL_ONE, GL11.GL_ZERO
        );
        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.disableCull();

        try {
            if (config.showWorldMarkers) {
                for (PlayerEntity player : client.world.getPlayers()) {
                    if (player == client.player) continue;
                    String name = player.getName().getString();
                    if (!friendManager.isFriend(name)) continue;

                    double dist = cameraPos.distanceTo(player.getPos());
                    if (dist > config.maxMarkerDistance) continue;

                    renderFriendMarkerAboveHead(
                            matrices, context.camera().getRotation(), cameraPos, client,
                            player.getX(), player.getY() + player.getHeight() + 0.55, player.getZ(), dist
                    );
                }

                for (PingManager.PingMarker ping : pingManager.getActivePings()) {
                    double dist = cameraPos.distanceTo(new Vec3d(ping.x(), ping.y(), ping.z()));
                    if (dist > config.maxMarkerDistance) continue;

                    renderPingInWorld(matrices, context.camera().getRotation(), cameraPos, client, ping, dist);
                }
            }
        } finally {
            RenderSystem.depthFunc(GL11.GL_LEQUAL);
            RenderSystem.depthMask(true);
            RenderSystem.enableDepthTest();
            RenderSystem.enableCull();
            RenderSystem.defaultBlendFunc();
            RenderSystem.disableBlend();
        }
    }
    private void renderPingInWorld(
            MatrixStack matrices,
            org.joml.Quaternionf cameraRotation,
            Vec3d cameraPos,
            MinecraftClient client,
            PingManager.PingMarker ping,
            double distance
    ) {
        int argb = ping.color();
        float r = ((argb >> 16) & 0xFF) / 255f;
        float g = ((argb >> 8) & 0xFF) / 255f;
        float b = (argb & 0xFF) / 255f;

        // 1. Вертикальный световой луч в 3D-мире
        if (config.showPingBeams) {
            matrices.push();
            matrices.translate(ping.x() - cameraPos.x, ping.y() - cameraPos.y, ping.z() - cameraPos.z);
            float spin = (System.currentTimeMillis() % 4000L) / 4000f * 360f;
            matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(spin));

            Matrix4f beamMat = matrices.peek().getPositionMatrix();
            RenderSystem.setShader(ShaderProgramKeys.POSITION_COLOR);
            Tessellator tess = Tessellator.getInstance();
            BufferBuilder buf = tess.begin(VertexFormat.DrawMode.QUADS, VertexFormats.POSITION_COLOR);

            float w = 0.08f;
            float h = 32.0f;
            // Две пересекающиеся плоскости луча
            buf.vertex(beamMat, -w, 0f, 0f).color(r, g, b, 0.55f);
            buf.vertex(beamMat, w, 0f, 0f).color(r, g, b, 0.55f);
            buf.vertex(beamMat, w, h, 0f).color(r, g, b, 0.0f);
            buf.vertex(beamMat, -w, h, 0f).color(r, g, b, 0.0f);

            buf.vertex(beamMat, 0f, 0f, -w).color(r, g, b, 0.55f);
            buf.vertex(beamMat, 0f, 0f, w).color(r, g, b, 0.55f);
            buf.vertex(beamMat, 0f, h, w).color(r, g, b, 0.0f);
            buf.vertex(beamMat, 0f, h, -w).color(r, g, b, 0.0f);

            BufferRenderer.drawWithGlobalProgram(buf.end());
            matrices.pop();
        }

        // 2. Плавающая 3D-метка с иконкой, названием и расстоянием
        float scale = (float) Math.max(0.022, Math.min(0.085, 0.024 * Math.sqrt(Math.max(1.0, distance))));
        matrices.push();
        matrices.translate(ping.x() - cameraPos.x, ping.y() + 1.1 - cameraPos.y, ping.z() - cameraPos.z);
        matrices.multiply(cameraRotation);
        matrices.scale(scale, -scale, scale);

        TextRenderer tr = client.textRenderer;
        String topLine = ping.type().icon + " " + ping.label();
        String botLine = ping.author() + " • " + Math.round(distance) + "m";
        int maxW = Math.max(tr.getWidth(topLine), tr.getWidth(botLine));
        float halfW = maxW / 2.0f + 5.0f;

        Matrix4f posMat = matrices.peek().getPositionMatrix();
        RenderSystem.setShader(ShaderProgramKeys.POSITION_COLOR);
        Tessellator tessellator = Tessellator.getInstance();
        BufferBuilder bg = tessellator.begin(VertexFormat.DrawMode.QUADS, VertexFormats.POSITION_COLOR);
        bg.vertex(posMat, -halfW, -12.0f, 0).color(0.04f, 0.06f, 0.11f, 0.78f);
        bg.vertex(posMat, -halfW, 11.0f, 0).color(0.04f, 0.06f, 0.11f, 0.78f);
        bg.vertex(posMat, halfW, 11.0f, 0).color(0.04f, 0.06f, 0.11f, 0.78f);
        bg.vertex(posMat, halfW, -12.0f, 0).color(0.04f, 0.06f, 0.11f, 0.78f);
        BufferRenderer.drawWithGlobalProgram(bg.end());

        VertexConsumerProvider.Immediate immediate = client.getBufferBuilders().getEntityVertexConsumers();
        RenderSystem.depthFunc(GL11.GL_ALWAYS);
        tr.draw(topLine, -tr.getWidth(topLine) / 2.0f, -9.0f, argb, true, posMat, immediate, TextRenderer.TextLayerType.SEE_THROUGH, 0, 0xF000F0);
        tr.draw(botLine, -tr.getWidth(botLine) / 2.0f, 1.0f, 0xFFE2E8F0, true, posMat, immediate, TextRenderer.TextLayerType.SEE_THROUGH, 0, 0xF000F0);
        immediate.draw();
        RenderSystem.depthFunc(GL11.GL_LEQUAL);

        matrices.pop();
    }

    private void renderFriendMarkerAboveHead(
            MatrixStack matrices,
            org.joml.Quaternionf cameraRotation,
            Vec3d cameraPos,
            MinecraftClient client,
            double x,
            double y,
            double z,
            double distance
    ) {
        float scale = (float) Math.max(0.016, Math.min(0.045, 0.018 * Math.sqrt(Math.max(1.0, distance))));

        matrices.push();
        matrices.translate(x - cameraPos.x, y - cameraPos.y, z - cameraPos.z);
        matrices.multiply(cameraRotation);
        matrices.scale(scale, -scale, scale);

        TextRenderer tr = client.textRenderer;
        String marker = "▼";
        float w = tr.getWidth(marker);

        Matrix4f posMat = matrices.peek().getPositionMatrix();
        VertexConsumerProvider.Immediate immediate = client.getBufferBuilders().getEntityVertexConsumers();

        RenderSystem.setShader(ShaderProgramKeys.POSITION_COLOR);
        Tessellator tessellator = Tessellator.getInstance();
        BufferBuilder bg = tessellator.begin(VertexFormat.DrawMode.QUADS, VertexFormats.POSITION_COLOR);
        float halfW = w / 2.0f + 3.0f;
        bg.vertex(posMat, -halfW, -2.0f, 0).color(0.05f, 0.14f, 0.08f, 0.72f);
        bg.vertex(posMat, -halfW, 9.0f, 0).color(0.05f, 0.14f, 0.08f, 0.72f);
        bg.vertex(posMat, halfW, 9.0f, 0).color(0.05f, 0.14f, 0.08f, 0.72f);
        bg.vertex(posMat, halfW, -2.0f, 0).color(0.05f, 0.14f, 0.08f, 0.72f);
        BufferRenderer.drawWithGlobalProgram(bg.end());

        RenderSystem.depthFunc(GL11.GL_ALWAYS);
        tr.draw(marker, -w / 2.0f, 0.0f, FRIEND_GREEN, true, posMat, immediate, TextRenderer.TextLayerType.SEE_THROUGH, 0, 0xF000F0);
        immediate.draw();
        RenderSystem.depthFunc(GL11.GL_LEQUAL);

        matrices.pop();
    }
}
