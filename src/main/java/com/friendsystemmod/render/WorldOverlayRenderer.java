package com.friendsystemmod.render;

import com.friendsystemmod.config.ModConfig;
import com.friendsystemmod.friends.FriendManager;
import com.mojang.blaze3d.systems.RenderSystem;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gl.ShaderProgramKeys;
import net.minecraft.client.render.*;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.math.Vec3d;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;

public class WorldOverlayRenderer {
    private static final int FRIEND_GREEN = 0xFF22C55E;

    private final ModConfig config;
    private final FriendManager friendManager;

    public WorldOverlayRenderer(ModConfig config, FriendManager friendManager) {
        this.config = config;
        this.friendManager = friendManager;
    }

    public void render(WorldRenderContext context) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.player == null || client.world == null || client.options.hudHidden) return;
        if (!config.showWorldMarkers) return;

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
            for (PlayerEntity player : client.world.getPlayers()) {
                if (player == client.player) continue;
                String name = player.getName().getString();
                if (!friendManager.isFriend(name)) continue;

                double dist = cameraPos.distanceTo(player.getPos());
                if (dist > config.maxMarkerDistance) continue;

                renderFriendMarkerAboveHead(
                        matrices,
                        context.camera().getRotation(),
                        cameraPos,
                        client,
                        player.getX(),
                        player.getY() + player.getHeight() + 0.55,
                        player.getZ(),
                        dist
                );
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
