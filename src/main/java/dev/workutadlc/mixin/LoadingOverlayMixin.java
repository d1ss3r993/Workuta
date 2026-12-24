package dev.workutadlc.mixin;

import dev.workutadlc.gui.MenuLoading;
import dev.workutadlc.gui.WorkutaDLCMainMenuScreen;
import dev.workutadlc.module.PanicManager;
import dev.workutadlc.theme.M3ThemeManager;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.LoadingOverlay;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.server.packs.resources.ReloadInstance;
import net.minecraft.util.Util;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LoadingOverlay.class)
public abstract class LoadingOverlayMixin {
    @Shadow @Final private Minecraft minecraft;
    @Shadow @Final private ReloadInstance reload;
    @Shadow @Final private boolean fadeIn;
    @Shadow private long fadeInStart;
    @Shadow private long fadeOutStart;
    @Shadow private float currentProgress;
    @Unique private long workuta$start=-1;
    @Unique private long workuta$previous;

    @Inject(method="registerTextures",at=@At("TAIL"))
    private static void workuta$register(TextureManager textures, CallbackInfo ci) {
        MenuLoading.register(textures);
    }

    // Leave completion, exceptions and screen initialization to LoadingOverlay.tick().
    @Inject(method="extractRenderState",at=@At("HEAD"),cancellable=true)
    private void workuta$loading(GuiGraphicsExtractor g,int mx,int my,float delta,CallbackInfo ci) {
        var theme=M3ThemeManager.getInstance();
        if (PanicManager.isPanicked() || !theme.isCustomMainMenuEnabled()) return;
        long now=Util.getMillis();
        if (workuta$start<0) workuta$previous=workuta$start=now;
        if (fadeIn && fadeInStart<0) fadeInStart=now;
        float seconds=(now-workuta$start)/1000f;
        float dt=(now-workuta$previous)/1000f;
        workuta$previous=now;
        boolean finished=fadeOutStart>=0;
        float exit=finished ? Math.clamp((now-fadeOutStart)/950f,0f,1f) : 0;
        float opacity=fadeIn ? MenuLoading.ease((now-fadeInStart)/420f) : 1;
        float target=finished ? 1 : Math.clamp(reload.getActualProgress(),0f,1f);
        currentProgress+=Math.max(0,target-currentProgress)*(1-(float)Math.exp(-dt*(finished ? 22 : 9)));

        var screen=minecraft.gui.screen();
        boolean toMenu=finished && screen instanceof WorkutaDLCMainMenuScreen;
        if (finished || opacity<1) {
            if (screen!=null) {
                if (toMenu) ((WorkutaDLCMainMenuScreen)screen).loadingReveal(exit);
                screen.extractRenderStateWithTooltipAndSubtitles(g,mx,my,delta);
            } else minecraft.gui.hud.extractDeferredSubtitles();
            g.nextStratum();
        }
        MenuLoading.draw(g,theme.getMenuBackdrop(),seconds,currentProgress,opacity,exit,toMenu);
        if (toMenu) ((WorkutaDLCMainMenuScreen)screen).drawLoadingEmblem(g,exit);
        if (exit>=1 && minecraft.gui.overlay()==(Object)this) minecraft.gui.setOverlay(null);
        ci.cancel();
    }
}
