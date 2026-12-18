package com.pureneko.buildswarm.client;

import java.util.List;
import lombok.var;
import net.minecraft.util.math.MathHelper;

/** Timing and layout of the key list are independent of the status above the hotbar. */
final class ControlHints {
    private static final long INTRO=3_000_000_000L,IDLE=5_000_000_000L;
    private long entered,lastUse;

    void enter(long now) { entered=lastUse=now; }
    void used(long now) { lastUse=now; }
    boolean expanded(long now) { return now-entered<INTRO||now-lastUse>=IDLE; }

    @lombok.Value @lombok.experimental.Accessors(fluent=true)
    static class Hint {
        String key;
        String action;

        int capWidth(Font font) { return Math.max(18,font.width(key)+13); }
    }

    @lombok.Value @lombok.experimental.Accessors(fluent=true)
    static class Layout {
        int step;
        float scale;
        float top;
    }
    static Layout layout(int width,int height,int[] widths,int bottom,int statusWidth) {
        int count=widths.length;
        int center=height/2-Math.min(Math.max(0,bottom-61),height/6);
        int available=2*center-10;
        int clearWidth=(width-Math.max(190,statusWidth))/2-9;
        // Only rows wide enough to reach the status line need the extra vertical clearance.
        for(int i=count-1;2*(i+1)>count;i--) {
            if(widths[i]<=clearWidth) continue;
            int gap=2*(height-center-Math.min(bottom,height/2));
            available=Math.min(available,gap*count/(2*(i+1)-count));
            break;
        }
        int step=MathHelper.clamp(available/count,13,18);
        int total=count*step-1;
        float scale=Math.min(1f,(float)available/total);
        return new Layout(step,scale,(float)Math.floor(center-total*scale/2));
    }

    @SuppressWarnings("deprecation") // Batch the pixel bevels with GuiGraphics.
    static void draw(GuiGraphics g,Font font,List<Hint> hints,int bottom,int statusWidth) {
        if(hints.isEmpty()) return;
        int[] widths=new int[hints.size()];
        for(int i=0;i<hints.size();i++) {
            var hint=hints.get(i);
            widths[i]=hint.capWidth(font)+2+font.width(hint.action());
        }
        var layout=layout(g.guiWidth(),g.guiHeight(),widths,bottom,statusWidth);
        var pose=g.pose();
        pose.pushPose();
        pose.translate(5,layout.top(),0);
        pose.scale(layout.scale(),layout.scale(),1);
        g.drawManaged(()->{
            int height=layout.step()-1;
            for(int i=0;i<hints.size();i++) {
                var hint=hints.get(i);
                int y=i*layout.step(),width=hint.capWidth(font);
                float fit=Math.min(1f,(g.guiWidth()/2f-17)/(widths[i]*layout.scale()));
                pose.pushPose();
                pose.scale(fit,1,1);
                keycap(g,y,width,height);
                int textY=y+Math.max(1,(height-font.lineHeight-1)/2);
                g.drawString(font,hint.key(),(width-font.width(hint.key()))/2,textY,0xFFFFFFFF,true);
                g.drawString(font,hint.action(),width+2,textY,0xFFFFFFFF,true);
                pose.popPose();
            }
        });
        pose.popPose();
    }

    private static void keycap(GuiGraphics g,int y,int w,int h) {
        int bottom=y+h;
        // Stepped corners, dark skirt, raised face and a single-pixel highlight.
        g.fill(1,y,w-1,bottom,0xFF090B10);
        g.fill(0,y+1,w,bottom-1,0xFF090B10);
        g.fill(1,y+1,w-1,bottom-1,0xFF292E3B);
        g.fill(2,y+1,w-2,bottom-2,0xFF343A47);
        g.fill(1,y+1,w-1,y+3,0xFF444B57);
        g.fill(3,y+1,w-3,bottom-3,0xFF252A36);
        g.fill(4,y+1,w-4,bottom-4,0xFF424751);
        g.fill(5,y+1,w-5,y+2,0xFF5A606A);
        g.fill(4,y+2,w-4,y+4,0xFF484E5B);
        g.fill(5,bottom-5,w-5,bottom-4,0xFF4D5260);
        g.fill(4,bottom-2,w-4,bottom-1,0xFF383E4C);
    }
}
