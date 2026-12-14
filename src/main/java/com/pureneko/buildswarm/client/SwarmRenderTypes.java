package com.pureneko.buildswarm.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;

/** Forge exposes the render-state constants to subclasses. */
final class SwarmRenderTypes extends RenderStateShard {
    private SwarmRenderTypes() { super("buildswarm", () -> {}, () -> {}); }

    // Show the entire selection, including the back of the box, without changing world depth.
    private static final DepthTestStateShard OVERLAY_DEPTH=
        new DepthTestStateShard("buildswarm_overlay",org.lwjgl.opengl.GL11.GL_ALWAYS) {
            @Override public void setupRenderState() { RenderSystem.disableDepthTest(); }
            @Override public void clearRenderState() { RenderSystem.enableDepthTest(); }
        };
    static final RenderType FACES=RenderType.create("buildswarm_faces",DefaultVertexFormat.POSITION_COLOR,
        VertexFormat.Mode.TRIANGLE_STRIP,1536,false,false,RenderType.CompositeState.builder()
            .setShaderState(POSITION_COLOR_SHADER).setDepthTestState(OVERLAY_DEPTH)
            .setCullState(NO_CULL).setWriteMaskState(COLOR_WRITE)
            .setTransparencyState(TRANSLUCENT_TRANSPARENCY).createCompositeState(false));
    static final RenderType EDGES=RenderType.create("buildswarm_edges",DefaultVertexFormat.POSITION_COLOR_NORMAL,
        VertexFormat.Mode.LINES,1536,false,false,RenderType.CompositeState.builder()
            .setShaderState(RENDERTYPE_LINES_SHADER).setDepthTestState(OVERLAY_DEPTH)
            .setCullState(NO_CULL).setWriteMaskState(COLOR_WRITE)
            .setTransparencyState(TRANSLUCENT_TRANSPARENCY).createCompositeState(false));
    // Test against terrain, but don't let translucent, unbuilt cells occlude the lens or scan.
    static final RenderType UPCOMING=RenderType.create("buildswarm_upcoming",DefaultVertexFormat.BLOCK,
        VertexFormat.Mode.QUADS,65536,false,true,RenderType.CompositeState.builder()
            .setShaderState(RENDERTYPE_TRANSLUCENT_SHADER).setLightmapState(LIGHTMAP)
            .setTextureState(BLOCK_SHEET_MIPPED).setWriteMaskState(COLOR_WRITE)
            .setTransparencyState(TRANSLUCENT_TRANSPARENCY)
            .setOutputState(TRANSLUCENT_TARGET).createCompositeState(false));
    static final RenderType LAYER=RenderType.create("buildswarm_scan",DefaultVertexFormat.POSITION_TEX_COLOR,
        VertexFormat.Mode.TRIANGLES,4096,false,false,RenderType.CompositeState.builder()
            .setShaderState(new ShaderStateShard(()->ScanBeam.shader))
            .setCullState(NO_CULL).setWriteMaskState(COLOR_WRITE)
            .setTransparencyState(TRANSLUCENT_TRANSPARENCY).createCompositeState(false));
}
