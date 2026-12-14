package com.pureneko.buildswarm.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.pureneko.buildswarm.BuildSwarm;
import java.io.IOException;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.PostChain;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/** The 1.20.1 Screen API does not yet expose the vanilla blur pass. */
abstract class SwarmScreen extends Screen {
    private PostChain blur;
    private int targetWidth, targetHeight;
    private boolean unavailable;

    SwarmScreen(Component title) { super(title); }

    protected void renderBlurredBackground(float partial) {
        if (unavailable) return;
        var target = minecraft.getMainRenderTarget();
        try {
            if (blur == null) {
                blur = new PostChain(minecraft.getTextureManager(), minecraft.getResourceManager(),
                    target, ResourceLocation.withDefaultNamespace("shaders/post/blur.json"));
                targetWidth = targetHeight = -1;
            }
            if (target.width != targetWidth || target.height != targetHeight) {
                targetWidth = target.width;
                targetHeight = target.height;
                blur.resize(targetWidth, targetHeight);
            }
            RenderSystem.disableDepthTest();
            blur.process(partial);
        } catch (IOException | com.google.gson.JsonParseException ex) {
            unavailable = true;
            BuildSwarm.LOG.warn("Unable to load the menu blur effect", ex);
        } finally {
            target.bindWrite(true);
            RenderSystem.enableDepthTest();
        }
    }

    @Override public void removed() {
        if (blur != null) {
            blur.close();
            blur = null;
        }
        super.removed();
    }
}
