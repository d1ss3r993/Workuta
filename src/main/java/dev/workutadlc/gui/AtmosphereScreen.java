package dev.workutadlc.gui;

import com.mojang.blaze3d.platform.InputConstants;
import dev.workutadlc.config.PulseConfig;
import dev.workutadlc.module.impl.AmbienceModule;
import dev.workutadlc.module.setting.*;
import dev.workutadlc.render.*;
import dev.workutadlc.theme.M3ThemeManager;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.function.DoubleConsumer;
import static dev.workutadlc.render.ColorUtil.*;

/** The game remains visible and running on the left. All edits use the module's actual settings. */
public final class AtmosphereScreen extends Screen {
    private static final String[] TABS={"Атмосфера","Время и свет","Туман","Небо и погода","Музыка"};
    private static final PulseIcon[] ICONS={PulseIcon.AURORA,PulseIcon.SUN,PulseIcon.RENDER,PulseIcon.WORLD,PulseIcon.MUSIC};
    private static final List<String> MAIN=List.of("Рассвет","Пыль","Зима","Япония","Осень","Светлячки","Хэллоуин","Гроза");
    private static final int[] TONES={0xffffb578,0xffd7bf8a,0xff9edaff,0xffffaccd,0xffff8546,0xffbded6c,0xffbc8ded,0xff8a9eff};
    private final Screen parent;
    private final AmbienceModule module;
    private final ModeSetting scene;
    private final PulseDrawContext.Buffers buffers=new PulseDrawContext.Buffers();
    private record Hit(float x,float y,float w,float h,DoubleConsumer action,boolean drag) {}
    private final List<Hit> hits=new ArrayList<>();
    private DoubleConsumer drag;
    private float scale=1,scroll,target,limit,clipTop,clipBottom,mx,my,open;
    private int tab,ink,muted,accent,onAccent,shade;
    private boolean more;
    private ColorSetting picker;
    private long previous;
    private String hint;

    public AtmosphereScreen(Screen parent,AmbienceModule module) {
        super(Component.literal("Атмосфера"));
        this.parent=parent;
        this.module=module;
        this.scene=(ModeSetting)module.getSettings().stream().filter(s->s.getName().equals("Atmosphere")).findFirst().orElseThrow();
        more=!MAIN.contains(scene.get()) && !scene.is("Вручную");
    }

    private static int group(String name) {
        return switch(name) {
            case "Время","Своё время","Время суток","Цвет мира","Тонировка","Интенсивность","Направление света","Вечная ночь" -> 1;
            case "Туман","Убрать туман","Палитра тумана","Цвет тумана","Fog Start","Fog End","Дымка","Высота дымки","Приземный туман","Покрытие" -> 2;
            case "Небо","Sky Style","Облачность","Палитра неба","Режим","Первый цвет","Второй цвет","Star Density",
                 "Метеоры","Даунскейл","Weather","Мягкость" -> 3;
            case "Музыка в мире","Дистанция текста","Размер текста","Объём текста","Соседние строки" -> 4;
            default -> 0;
        };
    }

    private static String label(String name) {
        return switch(name) {
            case "Sky Style" -> "Стиль неба";
            case "Fog Start" -> "Начало тумана";
            case "Fog End" -> "Дальность тумана";
            case "Weather" -> "Погода";
            case "Star Density" -> "Плотность звёзд";
            case "Даунскейл" -> "Снижение разрешения";
            default -> name;
        };
    }

    @Override public boolean isPauseScreen() { return false; }
    @Override public void onClose() {
        PulseConfig.getInstance().saveAsync();
        minecraft.gui.setScreen(parent);
    }
    @Override public void extractBackground(GuiGraphicsExtractor g,int mx,int my,float delta) {}

    @Override public void extractRenderState(GuiGraphicsExtractor g,int mouseX,int mouseY,float delta) {
        if(VisualStealth.isClickGuiSuppressed()) return;
        long now=System.nanoTime();
        var theme=M3ThemeManager.getInstance();
        float dt=theme.animationDelta(previous==0?.016f:Math.clamp((now-previous)*1e-9f,0f,.08f));
        previous=now;
        theme.update(dt);
        open+= (1-open)*(1-(float)Math.exp(-19*dt));
        scroll+= (target-scroll)*(1-(float)Math.exp(-22*dt));
        var s=theme.getScheme();
        var win=minecraft.getWindow();
        float dpi=Math.min(theme.getEffectiveDpiScale(),Math.min(win.getWidth()/1550f,win.getHeight()/930f));
        var c=new PulseDrawContext(g,dpi,buffers);
        scale=c.toLogicalX(1);
        mx=c.toLogicalX(mouseX);
        my=c.toLogicalY(mouseY);
        ink=s.onSurface(); muted=s.onSurfaceVariant(); accent=s.primary(); onAccent=s.onPrimary();
        shade=scaleAlpha(ink,.072f);
        float w=Math.min(445,c.getLogicalWidth()-12), h=Math.min(438,c.getLogicalHeight()-20);
        float x=Math.max(6,c.getLogicalWidth()-w-22)+(1-open)*25,y=(c.getLogicalHeight()-h)/2;
        float left=x+128,rw=w-144;
        hits.clear();
        hint=module.isEnabled()?"Изменения видны в мире":"Включите атмосферу для просмотра";
        c.fillRoundedRect(x-3,y-1,w+6,h+6,19,0x36000000);
        c.fillRoundedRectGradientV(x,y,w,h,16,withAlpha(s.surfaceContainer(),247),withAlpha(s.surface(),244));
        c.strokeRoundedRect(x,y,w,h,16,.65f,scaleAlpha(ink,.19f));
        c.fillRoundedRect(x+116,y+14,.6f,h-28,.3f,scaleAlpha(ink,.12f));
        c.drawIcon(PulseIcon.COSMOS,x+21,y+23,15,accent);
        c.drawBoldText("Мир",x+35,y+15,13,ink);
        for(int j=0;j<TABS.length;j++) {
            int idx=j;
            float cy=y+62+j*32;
            boolean selected=tab==j;
            if(selected||over(x+8,cy-14,100,28)) c.fillRoundedRect(x+8,cy-14,100,28,8,selected?scaleAlpha(accent,.19f):shade);
            c.drawIcon(ICONS[j],x+21,cy,12,selected?accent:muted);
            MenuFrame.label(c,TABS[j],x+33,cy,10.2f,selected?accent:ink);
            button(x+8,cy-14,100,28,()->{ tab=idx;target=scroll=0;picker=null; });
        }
        MenuFrame.label(c,"Atmosphere",x+14,y+h-48,10,muted);
        toggle(c,x+14,y+h-24,module.isEnabled());
        MenuFrame.label(c,module.isEnabled()?"Вкл.":"Выкл.",x+50,y+h-24,10.4f,ink);
        button(x+8,y+h-39,100,30,module::toggle);
        c.drawBoldText(TABS[tab],left,y+11,14,ink);
        MenuFrame.label(c,scene.get(),left,y+34,10.2f,accent);
        c.drawIcon(PulseIcon.CLOSE,x+w-21,y+22,13,over(x+w-37,y+5,32,32)?accent:muted);
        button(x+w-37,y+5,32,32,this::onClose);
        clipTop=y+47;clipBottom=y+h-29;
        c.pushScissor(left-1,clipTop,rw+3,clipBottom-clipTop);
        float row=clipTop-scroll;
        if(tab==0) row=presets(c,left,row,rw);
        for(Setting<?> setting:module.getSettings()) {
            if(setting==scene || !setting.isVisible() || group(setting.getName())!=tab) continue;
            float height=setting instanceof NumberSetting?36:setting==picker?89:28;
            if(row+height>clipTop && row<clipBottom) control(c,setting,left,row,rw,height);
            row+=height;
        }
        c.popScissor();
        limit=Math.max(0,row+scroll-clipBottom+3);
        target=Math.clamp(target,0,limit);
        if(limit>0) {
            float track=clipBottom-clipTop,thumb=Math.max(21,track*track/(track+limit));
            c.fillRoundedRect(x+w-7,clipTop,2,track,1,shade);
            c.fillRoundedRect(x+w-7,clipTop+(track-thumb)*Math.min(1,scroll/limit),2,thumb,1,accent);
        }
        MenuFrame.label(c,c.truncateText(hint,rw,9.5f,false),left,y+h-14,9.5f,muted);
    }

    private float presets(PulseDrawContext c,float x,float y,float w) {
        float half=(w-5)/2;
        for(int j=0;j<MAIN.size();j++) {
            float px=x+(j%2)*(half+5),py=y+(j/2)*27;
            String name=MAIN.get(j);
            boolean on=scene.is(name);
            int tone=TONES[j];
            c.fillRoundedRectGradientH(px,py,half,23,7,scaleAlpha(tone,on?.32f:.12f),
                    over(px,py,half,23)?scaleAlpha(tone,.19f):shade);
            if(on) c.strokeRoundedRect(px,py,half,23,7,.8f,scaleAlpha(accent,.79f));
            c.fillCircle(px+12,py+11.5f,3.8f,tone);
            MenuFrame.label(c,name,px+23,py+11.5f,10.6f,ink);
            action(px,py,half,23,u->choose(name),false);
        }
        y+=108;
        c.drawCenteredText("Вручную",x+half*.5f,y+11,10,scene.is("Вручную")?accent:muted,false);
        c.drawCenteredText(more?"Свернуть":"Ещё сцены",x+w-half*.5f,y+11,10,accent,false);
        action(x,y,half,22,u->choose("Вручную"),false);
        action(x+w-half,y,half,22,u->more=!more,false);
        y+=25;
        if(more) {
            int n=0;
            for(String name:scene.getModes()) if(!MAIN.contains(name) && !name.equals("Вручную")) {
                float px=x+(n%2)*(half+5),py=y+(n/2)*26;
                c.fillRoundedRect(px,py,half,22,6,scene.is(name)?scaleAlpha(accent,.22f):shade);
                c.drawCenteredText(c.truncateText(name,half-6,10,false),px+half/2,py+11,10,ink,false);
                action(px,py,half,22,u->choose(name),false);
                n++;
            }
            y+=((n+1)/2)*26;
        }
        return y+3;
    }

    private void choose(String name) {
        scene.setValue(name);
        picker=null;
        if(!module.isEnabled()) module.toggle();
    }

    private void control(PulseDrawContext c,Setting<?> setting,float x,float y,float w,float h) {
        boolean hover=my>=clipTop && my<clipBottom && over(x,y,w,h);
        String title=label(setting.getName());
        if(hover && !setting.getDescription().isEmpty() && setting.getDescription().charAt(0)>127) hint=setting.getDescription();
        MenuFrame.label(c,c.truncateText(title,w*.61f,10.5f,false),x+2,y+(setting instanceof NumberSetting?9:13),10.5f,hover?accent:ink);
        if(setting instanceof NumberSetting num) {
            float bar=w-10,px=x+5,py=y+24,t=num.getNormalized();
            String value=num.formatValue();
            if(num.getName().equals("Частицы сезона")) value=Math.round(t*100)+"%";
            if(num.getName().equals("Скорость")) value=Math.round(num.getFloat()*100)+"%";
            if(num.getName().equals("Время суток")) {
                int minutes=(num.getInt()*60/1000+360)%1440;
                value=String.format(java.util.Locale.ROOT,"%02d:%02d",minutes/60,minutes%60);
            }
            c.drawCenteredText(value,x+w-26,y+9,10,accent,true);
            c.fillRoundedRect(px,py-2,bar,4,2,shade);
            if(t>.001f) c.fillRoundedRect(px,py-2,t*bar,4,2,accent);
            c.fillCircle(px+t*bar,py,4.4f,accent);
            c.fillCircle(px+t*bar,py,2.7f,onAccent);
            action(x,y+13,w,21,u->num.setNormalized((float)Math.clamp((u-px)/bar,0,1)),true);
        } else if(setting instanceof BooleanSetting flag) {
            toggle(c,x+w-29,y+13,flag.get());
            action(x,y,w,26,u->flag.toggle(),false);
        } else if(setting instanceof ModeSetting m) {
            c.fillRoundedRect(x+w*.6f,y+2,w*.4f,22,6,shade);
            c.drawCenteredText(c.truncateText(m.get(),w*.4f-6,10,false),x+w*.8f,y+13,10,ink,false);
            action(x,y,w,26,u->m.cycle(),false);
        } else if(setting instanceof ColorSetting color) {
            c.fillRoundedRect(x+w-21,y+5,19,16,5,color.get());
            c.drawCenteredText(color.formatHex(),x+w-53,y+13,9.6f,muted,false);
            action(x,y,w,26,u->picker=picker==color?null:color,false);
            if(picker==color) {
                for(int j=0;j<3;j++) {
                    int shift=(2-j)*8,mask=255<<shift;
                    float py=y+36+j*19,bar=w-24;
                    MenuFrame.label(c,"RGB".substring(j,j+1),x+3,py,10,muted);
                    c.fillRoundedRectGradientH(x+18,py-3,bar,6,3,color.get()&~mask,color.get()|mask);
                    c.fillCircle(x+18+bar*((color.get()>>shift)&255)/255f,py,4,ink);
                    action(x+12,py-8,w-12,16,u->color.setValue((color.get()&~mask)|((int)Math.round(255*Math.clamp((u-x-18)/bar,0,1))<<shift)),true);
                }
            }
        }
        c.fillRoundedRect(x,y+h-1,w,.5f,.2f,shade);
    }

    private void toggle(PulseDrawContext c,float x,float y,boolean on) {
        c.fillRoundedRect(x,y-7,27,14,7,on?accent:scaleAlpha(ink,.2f));
        c.fillCircle(x+(on?20:7),y,5,on?onAccent:muted);
    }

    private boolean over(float x,float y,float w,float h) { return mx>=x && mx<x+w && my>=y && my<y+h; }
    private void button(float x,float y,float w,float h,Runnable fn) { hits.add(new Hit(x,y,w,h,u->fn.run(),false)); }
    private void action(float x,float y,float w,float h,DoubleConsumer action,boolean dragging) {
        float top=Math.max(clipTop,y),bottom=Math.min(clipBottom,y+h);
        if(bottom>top) hits.add(new Hit(x,top,w,bottom-top,action,dragging));
    }
    @Override public boolean mouseClicked(MouseButtonEvent e,boolean twice) {
        if(e.button()!=InputConstants.MOUSE_BUTTON_LEFT || VisualStealth.isClickGuiSuppressed()) return false;
        mx=(float)e.x()*scale;my=(float)e.y()*scale;
        for(Hit hit:hits) if(over(hit.x,hit.y,hit.w,hit.h)) {
            drag=hit.drag?hit.action:null;
            if(drag!=null) target=scroll;
            hit.action.accept(mx);
            return true;
        }
        return false;
    }
    @Override public boolean mouseDragged(MouseButtonEvent e,double dx,double dy) {
        if(drag==null) return false;
        drag.accept(e.x()*scale);
        return true;
    }
    @Override public boolean mouseReleased(MouseButtonEvent e) {
        boolean active=drag!=null;drag=null;return active;
    }
    @Override public boolean mouseScrolled(double x,double y,double horizontal,double vertical) {
        if(drag==null) target=Math.clamp(target-(float)vertical*36,0,limit);
        return true;
    }
}
