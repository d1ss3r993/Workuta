package dev.workutadlc.gui;

import com.mojang.blaze3d.platform.NativeImage;
import dev.workutadlc.render.ThemeEmblemRenderer;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.SimpleTexture;
import net.minecraft.client.renderer.texture.TextureContents;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.ResourceManager;

import java.io.IOException;

/** Splash artwork must be available before fonts, atlases and the first resource reload. */
public final class MenuLoading {
    private MenuLoading() {}

    public static void register(TextureManager textures) {
        register(textures, ThemeEmblemRenderer.CLIENT_AVATAR_TEXTURE);
    }

    private static void register(TextureManager textures, Identifier id) {
        textures.registerAndLoad(id, new SimpleTexture(id) {
            @Override public TextureContents loadContents(ResourceManager resources) throws IOException {
                if (resources.getResource(id).isPresent()) return super.loadContents(resources);
                try (var stream = MenuLoading.class.getResourceAsStream("/assets/workutadlc/" + id.getPath())) {
                    if (stream == null) throw new IOException("Missing splash texture " + id);
                    return new TextureContents(NativeImage.read(stream), null);
                }
            }
        });
    }

    public static float ease(float t) {
        t = Math.clamp(t, 0f, 1f);
        return t*t*(3-2*t);
    }

    private static int tint(int color, float alpha) {
        return (Math.round(255 * Math.clamp(alpha, 0f, 1f)) << 24) | (color & 0xffffff);
    }

    private static void image(GuiGraphicsExtractor g, Identifier id, int x, int y, int w, int h, float a) {
        if (a > 0) g.blit(RenderPipelines.GUI_TEXTURED, id, x,y,0f,0f,w,h,w,h,tint(0xffffff,a));
    }

    public static void draw(GuiGraphicsExtractor g, float seconds,
                            float progress, float opacity, float exit, boolean toMenu) {
        int w=g.guiWidth(), h=g.guiHeight(), cx=w/2, cy=h/2;
        float fade=opacity*(1-ease(exit));
        if (fade>0) {
            g.fillGradient(0,0,w,h,tint(0x0d0e10,fade),tint(0x010102,fade));
            // No custom shaders or font atlases are available on the first resource load.
            for (int i=1;i<=86;i++) {
                int x=(int)(w*((i*.618034)%1)), y=(int)(h*((i*i*.33117+seconds*.009)%1));
                float glow=.26f+.18f*(float)Math.sin(i+seconds*1.7);
                g.fill(x,y,x+1,y+1,tint(0xffffff,glow*fade));
            }
        }
        float intro=ease(seconds/.35f);
        float ui=opacity*intro*(1-ease(exit*2.4f));
        int unit=Math.min(w,h);
        int size=Math.round(unit*(.196f+.014f*intro+.004f*(float)Math.sin(seconds*3.2f)));
        if (!toMenu) {
            int y=cy-Math.round(unit*.025f* (1-ease(exit)));
            image(g,ThemeEmblemRenderer.CLIENT_AVATAR_TEXTURE,cx-size/2,y-size/2,size,size,
                    opacity*intro*(1-ease(exit*1.6f)));
        }
        if (ui<=0) return;
        int half=Math.max(18,Math.round(unit*.145f)), y=cy+Math.round(unit*.132f);
        int thickness=Math.max(2,Math.round(unit*.006f));
        int left=cx-half, end=left+Math.round(2*half*progress);
        g.fill(left,y,cx+half,y+thickness,tint(0xffffff,.22f*ui));
        if (end>left) {
            g.fill(left,y,end,y+thickness,tint(0xdadade,ui));
            int spark=left+(int)((end-left)*((seconds*.7f)%1));
            g.fill(spark,y,Math.min(end,spark+thickness*2),y+thickness,tint(0xffffff,.85f*ui));
            g.fill(end-1,y-1,end+1,y+thickness+1,tint(0xffffff,ui));
        }
    }
}
