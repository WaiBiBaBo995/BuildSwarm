package com.pureneko.buildswarm.client;

import com.pureneko.buildswarm.data.*;
import java.util.*;
import net.minecraft.block.state.IBlockState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.block.model.*;
import net.minecraft.client.renderer.texture.TextureMap;
import net.minecraft.client.renderer.vertex.*;
import net.minecraft.init.*;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.*;
import net.minecraft.util.math.*;
import net.minecraft.world.*;
import net.minecraft.world.biome.Biome;
import org.lwjgl.opengl.GL11;

/** Local, read-only block access for connected models. Draw block quads in one batch per part. */
final class PreviewBlocks implements IBlockAccess {
    private final PreviewSurface surface;
    private final Map<BlockPos,IBlockState> states=new HashMap<>();
    private static final EnumFacing[] FACES={EnumFacing.WEST,EnumFacing.EAST,EnumFacing.DOWN,EnumFacing.UP,EnumFacing.NORTH,EnumFacing.SOUTH,null};
    private final Minecraft mc=Minecraft.getMinecraft();
    private BlockPos origin;
    PreviewBlocks(List<Cell> cells,boolean world,List<Assembly> assemblies) {
        surface=new PreviewSurface(cells);
        for(Cell cell:cells) states.put(cell.pos(),cell.state());
        origin=world?BlockPos.ORIGIN:null;
    }
    PreviewSurface surface() { return surface; }
    void origin(BlockPos at) { origin=at; }
    static BufferBuilder begin() {
        Minecraft.getMinecraft().getTextureManager().bindTexture(TextureMap.LOCATION_BLOCKS_TEXTURE);
        GlStateManager.enableTexture2D();
        GlStateManager.disableLighting();
        GlStateManager.enableBlend();
        GlStateManager.tryBlendFuncSeparate(770,771,1,0);
        GlStateManager.color(1,1,1,1);
        BufferBuilder b=Tessellator.getInstance().getBuffer();
        b.begin(GL11.GL_QUADS,DefaultVertexFormats.POSITION_TEX_COLOR);
        return b;
    }
    static void end() { Tessellator.getInstance().draw(); }

    void draw(BufferBuilder out,Cell cell,int faces,int color) {
        IBlockState state=cell.state();
        BlockPos p=cell.pos();
        try {
            state=state.getActualState(this,p);
            IBakedModel model=mc.getBlockRendererDispatcher().getModelForState(state);
            state=state.getBlock().getExtendedState(state,this,p);
            boolean drawn=false;
            for(int i=0;i<FACES.length;i++) {
                if(i<6&&faces>=0&&(faces&(1<<i))==0) continue;
                for(BakedQuad quad:model.getQuads(state,FACES[i],MathHelper.getPositionRandom(p))) {
                    int tint=quad.hasTintIndex()?mc.getBlockColors().colorMultiplier(state,this,p,quad.getTintIndex()):-1;
                    emit(out,quad,p,color,tint);
                    drawn=true;
                }
            }
            if(drawn) return;
        } catch(RuntimeException missingTile) {
            // A few modded models require a live world or tile entity to provide extended state.
        }
        IBakedModel fallback=mc.getBlockRendererDispatcher().getModelForState(Blocks.STAINED_GLASS.getDefaultState());
        for(EnumFacing face:FACES)
            for(BakedQuad quad:fallback.getQuads(Blocks.STAINED_GLASS.getDefaultState(),face,0))
                emit(out,quad,p,color,0x8BBBBF);
    }
    private static void emit(BufferBuilder out,BakedQuad quad,BlockPos p,int color,int tint) {
        int[] data=quad.getVertexData();
        int stride=data.length/4;
        int uv=quad.getFormat().getUvOffsetById(0)/4;
        if(stride<5||uv<0||uv+1>=stride) return;
        EnumFacing face=quad.getFace();
        float light=face==EnumFacing.UP?1F:face==EnumFacing.DOWN?.55F:face.getAxis()==EnumFacing.Axis.X?.72F:.86F;
        int r=(int)((color>>16&255)*(tint>>16&255)*light/255);
        int g=(int)((color>>8&255)*(tint>>8&255)*light/255);
        int b=(int)((color&255)*(tint&255)*light/255);
        for(int i=0;i<4;i++) {
            int j=i*stride;
            out.pos(p.getX()+Float.intBitsToFloat(data[j]),p.getY()+Float.intBitsToFloat(data[j+1]),p.getZ()+Float.intBitsToFloat(data[j+2]))
                .tex(Float.intBitsToFloat(data[j+uv]),Float.intBitsToFloat(data[j+uv+1])).color(r,g,b,color>>>24).endVertex();
        }
    }
    @Override public TileEntity getTileEntity(BlockPos pos) { return null; }
    @Override public int getCombinedLight(BlockPos pos,int light) { return 0xf000f0; }
    @Override public IBlockState getBlockState(BlockPos pos) { return states.getOrDefault(pos,Blocks.AIR.getDefaultState()); }
    @Override public boolean isAirBlock(BlockPos pos) { return getBlockState(pos).getBlock()==Blocks.AIR; }
    @Override public Biome getBiome(BlockPos pos) {
        return mc.world==null||mc.player==null?Biomes.PLAINS:mc.world.getBiome(origin==null?mc.player.getPosition():origin.add(pos));
    }
    @Override public int getStrongPower(BlockPos pos,EnumFacing direction) { return 0; }
    @Override public WorldType getWorldType() { return WorldType.DEFAULT; }
    @Override public boolean isSideSolid(BlockPos pos,EnumFacing side,boolean fallback) { return getBlockState(pos).isFullCube(); }
}
