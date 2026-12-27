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
    private long start;
    public InspectModule() {
        super("inspect","Inspect","Equip a watch in Cosmetics, then hold H to check local time",Category.RENDER,
                Bind.ofKey(InputConstants.KEY_H,BindMode.HOLD),false);
    }
    @Override protected void onEnable() {start=System.nanoTime();}

    public void submit(PoseStack stack, SubmitNodeCollector collector,int watch) {
        float t=(System.nanoTime()-start)*1e-9f*speed.getFloat();
        float rise=Math.min(1,t/.42f);
        rise=rise*rise*(3-2*rise);
        float bob=.008f*(float)Math.sin(t*2.7);
        stack.pushPose();
        stack.translate(.04f+.32f*(1-rise),-.128f+bob-.58f*(1-rise),-.64f);
        stack.rotate(new Quaternionf().rotateZ(-.23f-.74f*(1-rise)+.035f*(float)Math.sin(t*2))
                .rotateY(.12f+.09f*(float)Math.sin(t*1.6)).rotateX(.1f));
        dev.workutadlc.cosmetic.WristWatch.inspect(stack,collector,watch,sleeve.get());
        stack.popPose();
    }

    static float angle(float units,float period) {
        return dev.workutadlc.cosmetic.WristWatch.angle(units,period);
    }
}
