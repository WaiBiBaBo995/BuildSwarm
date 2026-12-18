package com.pureneko.buildswarm.client;

import java.io.IOException;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.client.shader.ShaderGroup;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.text.ITextComponent;

abstract class SwarmScreen extends Screen {
    private ShaderGroup blur;
    private int targetWidth,targetHeight;
    private boolean unavailable;
    SwarmScreen(ITextComponent title) { super(title); }

    protected void renderBlurredBackground(float partial) {
        if(unavailable||!OpenGlHelper.isFramebufferEnabled()||!OpenGlHelper.shadersSupported) return;
        try {
            if(blur==null) {
                blur=new ShaderGroup(minecraft.getTextureManager(),minecraft.getResourceManager(),
                    minecraft.getFramebuffer(),new ResourceLocation("shaders/post/blur.json"));
                targetWidth=targetHeight=-1;
            }
            if(targetWidth!=minecraft.displayWidth||targetHeight!=minecraft.displayHeight) {
                targetWidth=minecraft.displayWidth;
                targetHeight=minecraft.displayHeight;
                blur.createBindFramebuffers(targetWidth,targetHeight);
            }
            GlStateManager.disableDepth();
            blur.render(partial);
        } catch(IOException|RuntimeException unavailableShader) {
            unavailable=true;
        } finally {
            minecraft.getFramebuffer().bindFramebuffer(true);
            GlStateManager.enableDepth();
            GlStateManager.color(1,1,1,1);
        }
    }
    @Override public void removed() {
        if(blur!=null) { blur.deleteShaderGroup(); blur=null; }
        super.removed();
    }
}
