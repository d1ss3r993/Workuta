package dev.workutadlc.module.impl;

import dev.workutadlc.gui.HudDragManager;
import dev.workutadlc.render.ColorUtil;
import dev.workutadlc.render.PulseDrawContext;
import dev.workutadlc.theme.M3ColorScheme;
import net.minecraft.client.Minecraft;
import net.minecraft.world.item.ItemStack;

import static dev.workutadlc.render.ColorUtil.scaleAlpha;

/** Glass highlights use the same blur pass as the other widgets. */
final class PrismHud {
    private PrismHud() {}

    static void glass(PulseDrawContext c, M3ColorScheme s, float x, float y, float w, float h,
                      float radius, float opacity, float a) {
        float r=Math.min(Math.min(w,h)*.48f, radius);
        int glass=ColorUtil.lerp(s.surfaceContainerLowest(),s.primary(),.065f);
        c.drawPanel(x,y,w,h,r,glass,.76f*opacity*a);
        c.fillRoundedRectGradientV(x,y,w,h,r,scaleAlpha(0xffdddfff,.10f*a),scaleAlpha(0xff101026,.09f*a));
        c.strokeRoundedRect(x,y,w,h,r,.63f,scaleAlpha(s.onSurface(),.28f*a));
        float half=w*.5f-r;
        if (half < 1) return;
        // A small silver bevel with the strongest glint over the centre.
        int rim=scaleAlpha(0xfffbfbff,.95f*a), end=scaleAlpha(0xffcacffa,.26f*a);
        c.fillRoundedRectGradientH(x+r,y-.4f,half,1.05f,.48f,end,rim);
        c.fillRoundedRectGradientH(x+w*.5f,y-.4f,half,1.05f,.48f,rim,end);
        if(w>32) c.fillPill(x+w*.5f-3,y-.75f,6,1.35f,rim);
    }

    static void gauge(PulseDrawContext c,float x,float y,float hp,float trail,float bonus,float hurt,float a) {
        int hue=ColorUtil.lerp(0xffff645f,0xff75f5c5,Math.clamp((hp-.12f)*2,0f,1f));
        hue=ColorUtil.lerp(hue,0xffff908d,hurt*.72f);
        c.strokeCircle(x,y,10.5f,1.85f,scaleAlpha(0xff999bb4,.28f*a));
        arc(c,x,y,11.4f,trail,1.7f,scaleAlpha(0xffff8773,.86f*a));
        arc(c,x,y,11.4f,hp,1.9f,scaleAlpha(hue,a));
        if(bonus>0) arc(c,x,y,13.4f,Math.min(1,bonus),1,scaleAlpha(0xffffd477,a));
    }

    private static void arc(PulseDrawContext c,float x,float y,float r,float value,float width,int color) {
        if(value>=.998f) c.strokeCircle(x,y,r-width*.5f,width,color);
        else if(value>.002f) c.fillRingSector(x,y,r-width,r,-90+value*180,value*180,width*.47f,color);
    }

    static void inventory(PulseDrawContext c,Minecraft mc,M3ColorScheme s,float scale,float opacity,float a,boolean vertical) {
        if(mc==null || mc.player==null) return;
        var drag=HudDragManager.getInstance();
        var inventory=mc.player.getInventory();
        int columns=vertical ? 3 : 9;
        float w=columns*16+7,h=(27/columns)*16+7;
        float x=drag.resolveX("inventory_hud",w*scale,c.getLogicalWidth());
        float y=drag.resolveY("inventory_hud",h*scale,c.getLogicalHeight());
        // Keep the avatar visible in third person. Once dragged, the player's position wins.
        if (drag.atDefault("inventory_hud")) {
            var helper=dev.workutadlc.module.ModuleManager.getInstance().getFuntimeHelper();
            if (!mc.options.getCameraType().isFirstPerson() || helper!=null && helper.isEnabled()) {
                x=Math.max(4,c.getLogicalWidth()-w*scale-12);
                y=Math.max(4,Math.min(y,drag.resolveY("prism_armor",20*scale,c.getLogicalHeight())-h*scale-7));
            } else {
                y=Math.max(4,Math.min(y,c.getLogicalHeight()-h*scale-c.toLogicalY(44)));
            }
        }
        drag.recordBounds("inventory_hud","Inventory HUD",x,y,w*scale,h*scale);
        c.pushTransform();
        c.scaleAround(x,y,scale,scale);
        c.beginSdfBatch();
        glass(c,s,x,y,w,h,6,opacity,a);
        int slot=scaleAlpha(s.onSurface(),.076f*a);
        for(int i=0;i<27;i++) c.fillRoundedRect(x+4+i%columns*16,y+4+i/columns*16,15,15,2.7f,slot);
        c.endSdfBatch();
        for(int i=0;i<27;i++) {
            ItemStack stack=inventory.getItem(9+i);
            if(stack.isEmpty()) continue;
            float sx=x+5+i%columns*16,sy=y+5+i/columns*16;
            c.drawItem(stack,sx,sy,13);
            if(stack.getCount()>1) {
                String n=Integer.toString(stack.getCount());
                float left=sx+14-c.measureBoldText(n,6);
                c.drawBoldText(n,left+.5f,sy+8.5f,6,scaleAlpha(0xff000000,a));
                c.drawBoldText(n,left,sy+8,6,scaleAlpha(0xffffffff,a));
            }
        }
        c.popTransform();
    }
}
