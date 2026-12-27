package dev.workutadlc.gui;

import dev.workutadlc.module.ModuleManager;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.util.Mth;
import dev.workutadlc.module.impl.TargetEspModule;
import dev.workutadlc.render.ColorUtil;
import dev.workutadlc.render.PulseDrawContext;
import dev.workutadlc.render.PulseIcon;
import dev.workutadlc.render.TargetMesh;
import dev.workutadlc.theme.M3ColorScheme;

/**
 * Live enemy-player ESP preview card docked beside ClickGUI on Visuals/ESP views.
 * Reflects EntityESP, NameTags, Arrows, and live animated TargetESP.
 */
final class EspPreviewRenderer {
    private EspPreviewRenderer() { }

    enum View {
        ITEMS, FRIEND, TARGET;
        String label() {
            return switch (this) {
                case ITEMS -> PulseLocalization.ui("Предметы","Items");
                case FRIEND -> PulseLocalization.ui("Друзья","Friends");
                case TARGET -> PulseLocalization.ui("Цель","Target");
            };
        }
    }

    private static final EquipmentSlot[] ARMOR = {
            EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET
    };

    static void render(PulseDrawContext ctx, M3ColorScheme s, float x, float y, float w, float h,
                       float alpha, View view, float yaw, boolean closable) {
        if (alpha <= .02f) return;
        var player=Minecraft.getInstance().player;
        var mm=ModuleManager.getInstance();
        var esp=mm.getEntityEsp();
        var nameTags=mm.getNameTags();
        var targetEsp=mm.getTargetEsp();
        boolean target=view==View.TARGET;
        boolean friend=view==View.FRIEND;
        boolean espOn=esp.isEnabled() && !target;
        boolean tagsOn=nameTags.isEnabled();
        int primary=s.primary(),ink=ColorUtil.scaleAlpha(s.onSurface(),alpha);
        float opacity=dev.workutadlc.theme.M3ThemeManager.getInstance().getEffectiveMenuSurfaceAlpha();
        ctx.drawPanel(x,y,w,h,14,s.surface(),opacity*alpha);
        ctx.drawGlassSheen(x,y,w,h,14,.62f*alpha);
        ctx.strokePanel(x,y,w,h,14,.7f,ColorUtil.scaleAlpha(s.onSurface(),.14f*alpha));
        Frost.edge(ctx,x,y,w,14,alpha);
        ctx.drawIcon(PulseIcon.RENDER,x+16,y+17,12,ColorUtil.scaleAlpha(primary,alpha));
        MenuFrame.label(ctx,PulseLocalization.ui("Превью ESP","ESP Preview"),x+29,y+17,11,ink);
        if(closable) ctx.drawIcon(PulseIcon.CLOSE,x+w-16,y+17,10,ink);
        ctx.fillRect(x+10,y+33,w-20,.6f,ColorUtil.scaleAlpha(s.outlineVariant(),.42f*alpha));

        float time=(System.currentTimeMillis()%1_000_000L)*.001f;
        float vx=x+6, vy=y+36, vw=w-12, vh=h-72;
        float cx=x+w/2;
        float boxH=Math.min(vh-92, target ? vw/(1.32f*Math.max(1,targetEsp.getSize())) : vw*1.22f);
        float figScale=boxH/112f, boxW=boxH*.53f;
        float cy=vy+vh/2+2, boxX=cx-boxW/2, boxY=cy-boxH/2;
        float orbit=.445f*targetEsp.getSize(), t=time*targetEsp.getSpeed();
        float hp=player==null?20:player.getHealth();
        float hpPct=player==null?1:Mth.clamp(hp/Math.max(1,player.getMaxHealth()),0,1);
        ctx.pushScissor(vx,vy,vw,vh);
        float floor=boxY+boxH;
        ctx.fillRoundedRectGradientV(vx,vy,vw,vh,9,ColorUtil.scaleAlpha(s.surface(),.15f*alpha),
                ColorUtil.scaleAlpha(s.onSurface(),.045f*alpha));
        int grid=ColorUtil.scaleAlpha(ColorUtil.lerp(s.onSurface(),primary,.45f),.13f*alpha);
        for(int i=-5;i<=5;i++)
            ctx.drawLine(cx+i*vw*.055f,floor-12,cx+i*vw*.22f,vy+vh,.65f,grid);
        for(int i=0;i<6;i++) {
            float gy=floor-12+i*i*2.7f;
            ctx.drawLine(vx,gy,vx+vw,gy,.65f,grid);
        }
        ctx.fillPill(cx-boxW*.56f,boxY+boxH+1,boxW*1.12f,4,ColorUtil.scaleAlpha(s.shadow(),alpha*.32f));
        if(espOn && esp.previewStyle().equals("Glow")) {
            ctx.drawShadow(boxX,boxY,boxW,boxH,14,16,0,ColorUtil.scaleAlpha(esp.previewColor(s),alpha*.32f));
        }
        if(target) drawOrbit(ctx,targetEsp,s,cx,boxY+boxH,boxH,false,t,orbit,alpha);
        boolean playerModelDrawn = false;
        if (player!=null) {
            float stageW=Math.min(vw,boxH*1.15f);
            playerModelDrawn = ctx.drawPlayerPreview(cx-stageW/2,cy-boxH*.72f,stageW,boxH*1.46f,
                    yaw,java.util.List.of(),true);
        }
        if (!playerModelDrawn) drawPlayerFigure(ctx,cx,boxY,boxW,boxH,s,alpha,player);

        // Match the selected overlay and health value in the sample tag.
        if (espOn) {
            float pad = Math.min(5,5*figScale);
            float ex = boxX - pad;
            float ey = boxY - pad;
            float ew = boxW + pad * 2.0f;
            float eh = boxH + pad * 2.0f;
            int espCol = ColorUtil.scaleAlpha(esp.previewColor(s), .92f*alpha);
            String style = esp.previewStyle();
            if (esp.previewElement("Fill") && !style.equals("Glow") && !style.equals("Flame")) {
                ctx.fillRect(ex,ey,ew,eh,ColorUtil.scaleAlpha(espCol,.042f));
            }
            switch(style) {
                case "Corner Box" -> {
                    float cl = Math.min(ew,eh)*.24f;
                    for (int i=0;i<4;i++) {
                        float px=ex+(i%2)*ew, py=ey+(i/2)*eh;
                        ctx.drawLine(px,py,px+(1-2*(i%2))*cl,py,1.4f,espCol);
                        ctx.drawLine(px,py,px,py+(1-2*(i/2))*cl,1.4f,espCol);
                    }
                }
                case "Glow" -> { /* Drawn behind the model. */ }
                case "Flame" -> {
                    ctx.beginMeshBatch();
                    for(int i=0;i<18;i++) {
                        float px=ex+i*ew/18;
                        float fy=ey+eh;
                        ctx.fillTriangle(px,fy,espCol,px+ew/18,fy,espCol,px+3,fy-eh*(.2f+.1f*(float)Math.sin(time*5+i)),ColorUtil.withAlpha(espCol,0));
                    }
                    ctx.endMeshBatch();
                }
                default -> {
                    ctx.strokeRoundedRect(ex,ey,ew,eh,1,1.2f,espCol);
                    if (style.equals("3D Box") || style.equals("Full")) {
                        ctx.strokeRoundedRect(ex+6,ey-5,ew,eh,1,.85f,ColorUtil.scaleAlpha(espCol,.6f));
                        for(int i=0;i<4;i++) {
                            float px=ex+(i%2)*ew,py=ey+(i/2)*eh;
                            ctx.drawLine(px,py,px+6,py-5,1,espCol);
                        }
                    }
                }
            }
            if (esp.previewElement("Health Bar")) {
                float barX = ex - 5.5f;
                ctx.fillRoundedRect(barX, ey, 3.0f, eh, 1.5f, ColorUtil.scaleAlpha(0xFF000000, 0.55f * alpha));
                int hpCol = ColorUtil.lerp(0xFFEF4444, 0xFF22C55E, hpPct);
                float fillH = eh * hpPct;
                ctx.fillRoundedRect(barX, ey + eh - fillH, 3.0f, fillH, 1.5f, ColorUtil.scaleAlpha(hpCol, 0.95f * alpha));
            }
        }

        if(target) drawOrbit(ctx,targetEsp,s,cx,boxY+boxH,boxH,true,t,orbit,alpha);
        if(tagsOn && player!=null) {
            float ty=boxY-25;
            String name=ctx.truncateText(player.getName().getString(),vw-69,9,false);
            String health=nameTags.previewElement("Show Health") ? "  "+Math.round(hp)+" HP" : "";
            String star=friend && nameTags.previewElement("Highlight Friends") ? "  ★" : "";
            float tw=ctx.measureText(name+health+star,9)+12;
            float left=cx-tw/2;
            ctx.fillRoundedRect(left,ty,tw,15,4,ColorUtil.scaleAlpha(0xff0c0e12,.91f*alpha));
            MenuFrame.label(ctx,name,left+6,ty+7.5f,9,ColorUtil.scaleAlpha(friend?0xff8bf6c4:0xffffffff,alpha));
            if(!health.isEmpty()) {
                int hpInk=ColorUtil.scaleAlpha(hpPct<.35f?s.error():s.primary(),alpha);
                MenuFrame.label(ctx,health,left+6+ctx.measureText(name,9),ty+7.5f,9,hpInk);
                ctx.fillPill(left+5,ty+13,tw-10,1,ColorUtil.scaleAlpha(s.onSurface(),alpha*.16f));
                if(hpPct>0) ctx.fillPill(left+5,ty+13,(tw-10)*hpPct,1,hpInk);
            }
            if(!star.isEmpty()) MenuFrame.label(ctx,star,left+6+ctx.measureText(name+health,9),ty+7.5f,9,ColorUtil.scaleAlpha(0xffffd66d,alpha));
            if(nameTags.previewElement("Show Armor")) {
                int count=0;
                for(var slot:ARMOR) if(!player.getItemBySlot(slot).isEmpty()) count++;
                if(count>0) {
                    float ix=cx-count*8;
                    ctx.fillRoundedRect(ix-3,ty-19,count*16+6,17,4,ColorUtil.scaleAlpha(0xff0c0e12,.83f*alpha));
                    for(var slot:ARMOR) {
                        var stack=player.getItemBySlot(slot);
                        if(stack.isEmpty()) continue;
                        ctx.drawItem(stack,ix+1,ty-18,14);
                        if(stack.isDamageableItem()) {
                            float dur=1-stack.getDamageValue()/(float)Math.max(1,stack.getMaxDamage());
                            ctx.fillPill(ix+2,ty-5,12*dur,1.3f,ColorUtil.scaleAlpha(ColorUtil.lerp(0xffef5050,0xff85ed79,dur),alpha));
                        }
                        ix+=16;
                    }
                }
            }
            if(!target && nameTags.previewElement("Show Held Items")) {
                float iy=boxY+boxH+10;
                if(item(ctx,player.getMainHandItem(),cx,iy,vw,alpha)) iy+=17;
                item(ctx,player.getOffhandItem(),cx,iy,vw,alpha);
            }
        }
        if(target) {
            float ty=boxY+boxH+20;
            ctx.drawCenteredText("‹   "+targetEsp.getStyleName()+"   ›",cx,ty,10,ColorUtil.scaleAlpha(primary,alpha),false);
        }
        ctx.popScissor();
        float bw=(w-12)/3;
        for(var tab:View.values()) {
            float tx=x+6+tab.ordinal()*bw;
            if(tab==view) ctx.fillRoundedRect(tx,y+h-30,bw,23,6,ColorUtil.scaleAlpha(primary,.16f*alpha));
            ctx.drawCenteredText(tab.label(),tx+bw/2,y+h-18.5f,w<196?8:9.5f,
                    ColorUtil.scaleAlpha(tab==view?primary:s.onSurfaceVariant(),alpha),tab==view);
        }
    }

    private static boolean item(PulseDrawContext ctx, ItemStack stack,float cx,float y,float max,float a) {
        if(stack.isEmpty()) return false;
        String name=ctx.truncateText(stack.getHoverName().getString(),max-28,8.5f,false);
        float width=ctx.measureText(name,8.5f)+24;
        ctx.fillRoundedRect(cx-width/2,y,width,15,4,ColorUtil.scaleAlpha(0xff0c0e12,.9f*a));
        ctx.drawItem(stack,cx-width/2+3,y+1,13);
        MenuFrame.label(ctx,name,cx-width/2+18,y+7.5f,8.5f,ColorUtil.scaleAlpha(0xffffffff,a));
        return true;
    }

    private static void drawOrbit(PulseDrawContext ctx,TargetEspModule target,M3ColorScheme scheme,float x,float y,
                                  float h,boolean front,float time,float orbit,float a) {
        ctx.beginMeshBatch();
        new TargetMesh(ctx,x,y,h,front).draw(target.getStyleName(),time,orbit,
                target.previewPrimaryColor(scheme),target.previewSecondaryColor(scheme),a,target.isGlowEnabled(),36);
        ctx.endMeshBatch();
    }

    private static void drawPlayerFigure(
            PulseDrawContext ctx, float cx, float topY, float bw, float bh, M3ColorScheme s, float alpha,
            net.minecraft.client.player.LocalPlayer player
    ) {
        int skin = ColorUtil.scaleAlpha(0xFFC49A7A, 0.92f * alpha);
        int hair = ColorUtil.scaleAlpha(0xFF3E2A20, 0.95f * alpha);
        int shirt = ColorUtil.scaleAlpha(ColorUtil.lerp(0xFF1F6E7A, s.primary(), 0.18f), 0.94f * alpha);
        int pants = ColorUtil.scaleAlpha(0xFF283558, 0.95f * alpha);
        int outline = ColorUtil.scaleAlpha(0xFF0A0D14, 0.50f * alpha);

        float headSz = bw * 0.44f;
        float hx = cx - headSz * 0.5f;
        float torsoW = bw * 0.46f;
        float torsoH = bh * 0.34f;
        float torsoY = topY + headSz + 1.0f;
        float armW = bw * 0.21f;
        float armH = torsoH * 0.98f;
        float legW = torsoW * 0.47f;
        float legH = bh - (torsoY - topY) - torsoH - 1.0f;
        float legY = torsoY + torsoH + 1.0f;

        // Arms
        ctx.fillRoundedRect(cx - torsoW * 0.5f - armW - 1.0f, torsoY, armW, armH, 2.0f, shirt);
        ctx.fillRoundedRect(cx + torsoW * 0.5f + 1.0f, torsoY, armW, armH, 2.0f, shirt);
        ctx.fillRoundedRect(cx - torsoW * 0.5f - armW - 1.0f, torsoY + armH * 0.68f, armW, armH * 0.32f, 1.5f, skin);
        ctx.fillRoundedRect(cx + torsoW * 0.5f + 1.0f, torsoY + armH * 0.68f, armW, armH * 0.32f, 1.5f, skin);

        // Legs
        ctx.fillRoundedRect(cx - torsoW * 0.5f, legY, legW, legH, 2.0f, pants);
        ctx.fillRoundedRect(cx + torsoW * 0.5f - legW, legY, legW, legH, 2.0f, pants);

        // Torso
        ctx.fillRoundedRect(cx - torsoW * 0.5f, torsoY, torsoW, torsoH, 2.5f, shirt);
        ctx.strokePanel(cx - torsoW * 0.5f, torsoY, torsoW, torsoH, 2.5f, 0.5f, outline);

        // Head: real player's skin when available, otherwise a neutral face.
        boolean drewSkin = false;
        if (player != null) {
            try {
                ctx.drawPlayerHead(player.getSkin(), hx, topY, headSz, ColorUtil.scaleAlpha(0xFFFFFFFF, alpha));
                drewSkin = true;
            } catch (RuntimeException ignored) {
                drewSkin = false;
            }
        }
        if (!drewSkin) {
            ctx.fillRoundedRect(hx, topY, headSz, headSz, 3.0f, skin);
            ctx.fillRoundedRect(hx, topY, headSz, headSz * 0.34f, 3.0f, 3.0f, 0.0f, 0.0f, hair);
            int eyeWhite = ColorUtil.scaleAlpha(0xFFFFFFFF, 0.9f * alpha);
            int eyePupil = ColorUtil.scaleAlpha(0xFF4338CA, 0.95f * alpha);
            float ey = topY + headSz * 0.52f;
            ctx.fillRect(cx - headSz * 0.30f, ey, headSz * 0.18f, headSz * 0.12f, eyeWhite);
            ctx.fillRect(cx - headSz * 0.22f, ey, headSz * 0.10f, headSz * 0.12f, eyePupil);
            ctx.fillRect(cx + headSz * 0.12f, ey, headSz * 0.18f, headSz * 0.12f, eyeWhite);
            ctx.fillRect(cx + headSz * 0.12f, ey, headSz * 0.10f, headSz * 0.12f, eyePupil);
        }
        ctx.strokePanel(hx, topY, headSz, headSz, 3.0f, 0.5f, outline);
    }

}
