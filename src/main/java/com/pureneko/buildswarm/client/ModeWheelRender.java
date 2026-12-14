package com.pureneko.buildswarm.client;

import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import com.pureneko.buildswarm.ClientConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.ShaderInstance;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;

final class ModeWheelRender implements AutoCloseable {
    static ShaderInstance shader;
    private TextureTarget capture;

    boolean draw(GuiGraphics g, int radius, int inner, float angle, float upper, float lower, float arrow) {
        if (shader == null) return false;
        g.flush();
        var main = Minecraft.getInstance().getMainRenderTarget();
        boolean blur = ClientConfig.UI_BLUR.get();
        int previousTexture = RenderSystem.getShaderTexture(0);
        var previousShader = RenderSystem.getShader();
        if (blur) {
            int width = Math.max(1, main.width / 4), height = Math.max(1, main.height / 4);
            if (capture == null) capture = new TextureTarget(width, height, false, Minecraft.ON_OSX);
            else if (capture.width != width || capture.height != height) capture.resize(width, height, Minecraft.ON_OSX);
            GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, main.frameBufferId);
            GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, capture.frameBufferId);
            GlStateManager._glBlitFrameBuffer(0, 0, main.width, main.height, 0, 0, width, height, GL11.GL_COLOR_BUFFER_BIT, GL11.GL_LINEAR);
            main.bindWrite(true);
            RenderSystem.setShaderTexture(0, capture.getColorTextureId());
        }
        shader.safeGetUniform("Wheel").set((float)radius, (float)inner, angle, arrow);
        shader.safeGetUniform("Backdrop").set((float)main.width, (float)main.height, blur ? 1f : 0f, 0f);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.setShader(() -> shader);
        shader.safeGetUniform("Sectors").set(upper, lower);
        int edge = radius + 5;
        var matrix = g.pose().last().pose();
        var buffer = Tesselator.getInstance().getBuilder();
        buffer.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
        buffer.vertex(matrix, -edge, -edge, 0).uv(-edge, -edge).endVertex();
        buffer.vertex(matrix, -edge, edge, 0).uv(-edge, edge).endVertex();
        buffer.vertex(matrix, edge, edge, 0).uv(edge, edge).endVertex();
        buffer.vertex(matrix, edge, -edge, 0).uv(edge, -edge).endVertex();
        BufferUploader.drawWithShader(buffer.end());
        RenderSystem.depthMask(true);
        RenderSystem.enableDepthTest();
        RenderSystem.disableBlend();
        RenderSystem.setShaderTexture(0, previousTexture);
        RenderSystem.setShader(() -> previousShader);
        return true;
    }

    @Override public void close() {
        if (capture != null) {
            capture.destroyBuffers();
            capture = null;
        }
    }
}
