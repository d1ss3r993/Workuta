package dev.workutadlc.module.impl;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.workutadlc.bind.Bind;
import dev.workutadlc.bind.BindMode;
import dev.workutadlc.module.Category;
import dev.workutadlc.module.Module;
import dev.workutadlc.module.setting.*;
import net.minecraft.client.renderer.SubmitNodeCollector;
import org.joml.Quaternionf;

/** First-person cosmetics only. No interaction with the held item, inventory or world. */
public final class InspectModule extends Module {
    private final ColorSetting sleeve=addSetting(new ColorSetting("Рукав","Цвет рукава",0xff29344d));
    private final NumberSetting speed=addSetting(new NumberSetting("Темп","Скорость осмотра",.5,2,.1,1,"x"));
    private final ModeSetting strap = addSetting(new ModeSetting("Ремешок", "Материал браслета на часах",
            java.util.List.of("По модели", "Титан", "Кожа", "Каучук", "Розовое золото"), "По модели"));
    private final NumberSetting size = addSetting(new NumberSetting("Размер часов", "Размер корпуса на запястье", .8, 1.1, .05, 1, "x"));
    private long start;
    private long release;
    private float from;

    public String strap() { return strap.get(); }
    public float caseScale() { return size.getFloat(); }

    public InspectModule() {
        super("inspect","Inspect","Equip a watch in Cosmetics, then hold H to check local time",Category.RENDER,
                Bind.ofKey(InputConstants.KEY_H,BindMode.HOLD),false);
    }
    @Override protected void onEnable() {
        long now = System.nanoTime();
        from = release == 0 ? 0 : progress(now);
        release = 0;
        start = now;
    }

    @Override protected void onDisable() {
        long now = System.nanoTime();
        from = progress(now);
        release = now;
    }

    private float progress(long now) {
        if (start == 0) return 0;
        boolean lowering = release != 0;
        float u = Math.clamp((now - (lowering ? release : start)) * 1e-9f * speed.getFloat()
                / (lowering ? .29f : .42f), 0f, 1f);
        return from + ((lowering ? 0 : 1) - from) * u * u * (3 - 2*u);
    }

    public boolean visible() {
        return isEnabled() || (release != 0 && !dev.workutadlc.module.PanicManager.isPanicked()
                && progress(System.nanoTime()) > .001f);
    }

    public void submit(PoseStack stack, SubmitNodeCollector collector, int watch) {
        long now = System.nanoTime();
        float t = (now-start)*1e-9f*speed.getFloat();
        float rise = progress(now);
        float bob = .005f*(float)Math.sin(t*2.7);
        stack.pushPose();
        try {
            stack.translate(.018f+.32f*(1-rise), -.085f+bob-.62f*(1-rise), -.62f-.09f*(1-rise));
            stack.rotate(new Quaternionf().rotateZ(-.13f-.82f*(1-rise)+.024f*(float)Math.sin(t*2))
                    .rotateY(.12f+.09f*(float)Math.sin(t*1.6)).rotateX(.10f+.36f*(1-rise)));
            dev.workutadlc.cosmetic.WristWatch.inspect(stack, collector, watch, sleeve.get());
        } finally {
            stack.popPose();
        }
    }

    static float angle(float units,float period) {
        return dev.workutadlc.cosmetic.WristWatch.angle(units,period);
    }
}
