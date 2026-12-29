package dev.workutadlc.gui;

import dev.workutadlc.config.PulseConfig;
import dev.workutadlc.module.impl.AmbienceModule;
import dev.workutadlc.module.setting.*;
import dev.workutadlc.render.*;
import dev.workutadlc.theme.M3ThemeManager;

import java.util.ArrayList;
import java.util.List;
import java.util.function.DoubleConsumer;
import static dev.workutadlc.render.ColorUtil.*;

/** The same controls, settings, section and scroll position travel between both layouts. */
final class AtmosphereEditor {
    static final float WIDTH=464, HEIGHT=436;
    private static final String[] TABS={"Сцены","Время и свет","Туман","Небо и погода","Музыка"};
    private static final PulseIcon[] ICONS={PulseIcon.AURORA,PulseIcon.SUN,PulseIcon.RENDER,PulseIcon.WORLD,PulseIcon.MUSIC};
    private static final String[] MASTERS={"","Время","Туман","Небо","Музыка в мире"};
    private static final List<String> MAIN=List.of("Рассвет","Пыль","Зима","Япония","Осень","Светлячки","Хэллоуин","Гроза");
    private static final int[] TONES={0xffffb578,0xffd7bf8a,0xff9edaff,0xffffaccd,0xffff8546,0xffbded6c,0xffbc8ded,0xff8a9eff};
    private final AmbienceModule module;
    private final ModeSetting scene;
    private final Runnable back;
    private final BooleanSetting[] masters = new BooleanSetting[TABS.length];
    private record Hit(float x,float y,float w,float h,DoubleConsumer action,boolean drag) {}
    private final List<Hit> hits=new ArrayList<>();
    private DoubleConsumer drag;
    private float scroll,target,limit,clipTop,clipBottom,mx,my,enter,selection;
    private int tab,ink,muted,accent,onAccent,shade;
    private boolean more,side;
    private ColorSetting picker;
    private String hint;

    AtmosphereEditor(AmbienceModule module,Runnable back) {
        this.module=module;
        this.back=back;
        this.scene=(ModeSetting)module.getSettings().stream().filter(s->s.getName().equals("Atmosphere")).findFirst().orElseThrow();
        for (Setting<?> setting:module.getSettings()) {
            int section = group(setting.getName());
            if (setting instanceof BooleanSetting flag && setting.getName().equals(MASTERS[section])) masters[section]=flag;
        }
        more=!MAIN.contains(scene.get()) && !scene.is("Вручную");
        side=M3ThemeManager.getInstance().sideAtmosphere();
    }

    boolean side() { return side; }
    private void layout(boolean toSide) {
        if (side==toSide) return;
        side=toSide;
        enter=0;
        drag=null;
        M3ThemeManager.getInstance().setSideAtmosphere(side);
        PulseConfig.getInstance().markDirty();
    }

    private void section(int index) {
        if (tab==index) return;
        tab=index;
        target=scroll=0;
        picker=null;
        drag=null;
    }

    private void animate(float dt) {
        float speed = 1-(float)Math.exp(-22*dt);
        enter += (1-enter)*speed;
        selection += (tab-selection)*speed;
        scroll += (target-scroll)*speed;
    }

    static MenuFrame.Transform sideTransform(float width,float height,int percent) {
        float scale=Math.min(Math.min(width/765f,height/(HEIGHT+34)),Math.clamp(percent/100f,.70f,1.12f));
        return new MenuFrame.Transform(width/2,height/2,scale,0,(width-WIDTH*scale)/2-18*scale,0);
    }

    void drawSide(PulseDrawContext c,float mouseX,float mouseY,float alpha,float dt) {
        var s=M3ThemeManager.getInstance().getScheme();
        float x=(c.getLogicalWidth()-WIDTH)/2,y=(c.getLogicalHeight()-HEIGHT)/2;
        c.drawElevationShadow(x,y,WIDTH,HEIGHT,16,4,scaleAlpha(s.shadow(),.78f*alpha));
        c.drawAtmosphereGlass(x,y,WIDTH,HEIGHT,16,lerp(s.surface(),s.primary(),.035f),alpha);
        c.fillRoundedRectGradientV(x,y,WIDTH,HEIGHT,16,scaleAlpha(s.surfaceContainerHigh(),.32f*alpha),
                scaleAlpha(s.surfaceContainerLowest(),.46f*alpha));
        c.strokeRoundedRect(x,y,WIDTH,HEIGHT,16,.72f,scaleAlpha(s.onSurface(),.18f*alpha));
        draw(c,x+12,y+10,WIDTH-24,HEIGHT-20,mouseX,mouseY,alpha,dt);
    }

    private void preview(PulseDrawContext c,float x,float y,float a) {
        boolean hover = over(x,y,138,111);
        c.fillRoundedRect(x,y,138,111,10,scaleAlpha(ink,hover?.09f:.048f));
        c.drawWorldPreview(x+4,y+4,130,79,7,a);
        c.strokeRoundedRect(x,y,138,111,10,.65f,scaleAlpha(hover?accent:ink,hover?.54f:.12f));
        c.fillCircle(x+13,y+96,3,module.isEnabled()?accent:muted);
        MenuFrame.label(c,c.truncateText(module.isEnabled()?scene.get():"Мир",89,9.5f,false),
                x+21,y+96,9.5f,ink);
        c.drawIcon(PulseIcon.RENDER,x+124,y+96,11,hover?accent:muted);
        button(x,y,138,111,()->layout(true));
        if (hover) hint="Открыть настройки сбоку";
    }

    void draw(PulseDrawContext c,float x,float y,float w,float h,float mouseX,float mouseY,float a,float dt) {
        hits.clear();
        animate(dt);
        a *= .60f + .40f*enter;
        var s=M3ThemeManager.getInstance().getScheme();
        mx=mouseX;
        my=mouseY;
        ink=scaleAlpha(s.onSurface(),a);
        muted=scaleAlpha(s.onSurfaceVariant(),a);
        accent=scaleAlpha(s.primary(),a);
        onAccent=scaleAlpha(s.onPrimary(),a);
        shade=scaleAlpha(ink,.075f);
        hint=module.isEnabled()?"Esc  ·  Вернуться в мир":"Включите атмосферу или выберите сцену";
        if (!side) preview(c,x-159,y+265,a);
        float right=x+w;
        c.fillRoundedRect(x+1,y+1,32,32,10,scaleAlpha(accent,.13f));
        c.drawIcon(PulseIcon.COSMOS,x+17,y+17,19,accent);
        c.drawBoldText("Атмосфера",x+41,y+1,13,ink);
        MenuFrame.label(c,scene.get(),x+41,y+26,9.5f,muted);
        String previewLabel="Предпросмотр";
        float menuWidth=67,previewWidth=30+c.measureText(previewLabel,9.8f);
        float switchWidth=menuWidth+previewWidth+5;
        float segmented=right-71-switchWidth;
        c.fillRoundedRect(segmented,y+3,switchWidth,27,8,scaleAlpha(s.surfaceContainerLowest(),.69f*a));
        for (int j=0;j<2;j++) {
            boolean floating=j==1,active=side==floating;
            float sx=segmented+2+j*(menuWidth+1);
            float buttonWidth=floating?previewWidth:menuWidth;
            boolean hot=over(sx,y+5,buttonWidth,23);
            if(active||hot) c.fillRoundedRect(sx,y+5,buttonWidth,23,6,active?scaleAlpha(accent,.18f):shade);
            int tone=active?accent:hot?ink:muted;
            c.strokeRoundedRect(sx+7,y+12,11,9,2,.85f,tone);
            if(floating) c.fillRoundedRect(sx+13.5f,y+13,3,7,1,tone);
            else c.fillRoundedRect(sx+9,y+14,7,5,1,tone);
            MenuFrame.label(c,floating?previewLabel:"В меню",sx+23,y+16.5f,9.8f,tone);
            button(sx,y+3,buttonWidth,27,()->layout(floating));
        }
        toggle(c,right-61,y+16.5f,module.isEnabled());
        button(right-66,y,36,33,module::toggle);
        boolean close=over(right-26,y+3,26,27);
        if(close) c.fillRoundedRect(right-26,y+3,26,27,8,shade);
        c.drawIcon(PulseIcon.CLOSE,right-13,y+16.5f,13,close?accent:muted);
        button(right-26,y+3,26,27,back);
        if(close) hint="К списку модулей";
        c.fillRect(x,y+41,w,.6f,scaleAlpha(ink,.12f));

        float nav=side?123:138;
        float top=y+50,bottom=y+h;
        float left=x+nav+17,rw=w-nav-27;
        float body=bottom-top;
        int inset=scaleAlpha(s.surfaceContainerLowest(),(side?.57f:.66f)*a);
        c.fillRoundedRect(x,top,nav,body,11,inset);
        c.fillRoundedRect(left-9,top,rw+19,body,11,inset);
        float cursor=top+6+selection*47;
        c.fillRoundedRect(x+5,cursor,nav-10,43,8,scaleAlpha(accent,.155f));
        c.fillPill(x+5,cursor+13,2,17,accent);
        for(int j=0;j<TABS.length;j++) {
            int index=j;
            float cy=top+27.5f+j*47;
            boolean selected=tab==j,hot=over(x+5,cy-21,nav-10,42);
            if(hot) c.fillRoundedRect(x+5,cy-21,nav-10,42,8,shade);
            c.drawIcon(ICONS[j],x+18,cy,12,selected?accent:muted);
            MenuFrame.label(c,TABS[j],x+30,cy-7,10,selected?accent:ink);
            var master=masters[j];
            if(master!=null) {
                float px=x+nav-32;
                c.fillPill(px,cy+3,18,10,master.get()?accent:scaleAlpha(ink,.2f));
                c.fillCircle(px+(master.get()?13:5),cy+8,3.55f,master.get()?onAccent:muted);
                button(px-5,cy,28,20,master::toggle);
            }
            String status=master==null?scene.get():master.get()?"Вкл.":"Выкл.";
            MenuFrame.label(c,c.truncateText(status,nav-42,8.7f,false),x+30,cy+7,8.7f,muted);
            button(x+5,cy-21,nav-10,42,()->section(index));
        }
        c.fillRect(x+12,bottom-41,nav-24,.65f,shade);
        c.drawIcon(PulseIcon.CHEVRON_UP,x+17,bottom-20,10,muted);
        MenuFrame.label(c,"К модулям",x+29,bottom-20,10,over(x,bottom-38,nav,36)?accent:muted);
        button(x+4,bottom-38,nav-8,36,back);

        clipTop=top+7;
        clipBottom=bottom-28;
        c.pushScissor(left-1,clipTop,rw+2,clipBottom-clipTop);
        float row=clipTop-scroll+4*(1-enter);
        if(tab==0) row=presets(c,left,row,rw);
        for(Setting<?> setting:module.getSettings()) {
            if(setting==scene || setting==masters[tab] || !setting.isVisible() || group(setting.getName())!=tab) continue;
            float height=setting instanceof NumberSetting?39:setting==picker?92:33;
            if(row+height>clipTop && row<clipBottom) control(c,setting,left,row,rw,height);
            row+=height;
        }
        c.popScissor();
        limit=Math.max(0,row+scroll-clipBottom+3);
        target=Math.clamp(target,0,limit);
        if(limit>0) {
            float track=clipBottom-clipTop,thumb=Math.max(21,track*track/(track+limit));
            c.fillPill(right-5,clipTop,1.6f,track,shade);
            c.fillPill(right-5,clipTop+(track-thumb)*Math.min(1,scroll/limit),1.6f,thumb,scaleAlpha(accent,.72f));
        }
        c.fillRect(left,bottom-25,rw,.6f,shade);
        MenuFrame.label(c,c.truncateText(hint,rw-4,9.3f,false),left+2,bottom-13,9.3f,muted);
    }

    private static int group(String name) {
        return switch(name) {
            case "Время","Своё время","Время суток","Цвет мира","Тонировка","Интенсивность","Направление света","Вечная ночь" -> 1;
            case "Туман","Убрать туман","Палитра тумана","Цвет тумана","Fog Start","Fog End","Дымка","Высота дымки","Приземный туман","Покрытие" -> 2;
            case "Небо","Sky Style","Облачность","Палитра неба","Режим","Первый цвет","Второй цвет","Star Density",
                 "Метеоры","Даунскейл","Weather","Мягкость","Скорость" -> 3;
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

    private float presets(PulseDrawContext c,float x,float y,float w) {
        float half=(w-6)/2;
        for(int j=0;j<MAIN.size();j++) {
            float px=x+(j%2)*(half+6),py=y+(j/2)*31;
            if(py+27<=clipTop || py>=clipBottom) continue;
            String name=MAIN.get(j);
            boolean on=scene.is(name);
            boolean hot=over(px,py,half,27);
            int tone=TONES[j];
            c.fillRoundedRectGradientH(px,py,half,27,7,scaleAlpha(tone,on?.32f:hot?.21f:.13f),
                    hot?scaleAlpha(tone,.14f):shade);
            if(on) c.strokeRoundedRect(px,py,half,27,7,.8f,scaleAlpha(accent,.72f));
            float cx=px+14,cy=py+13.5f;
            int color=lerp(tone,ink,M3ThemeManager.getInstance().isDarkMode()?.05f:.36f);
            switch (j) {
                case 0 -> c.drawIcon(PulseIcon.SUNSET,cx,cy,14,color);
                case 1 -> {
                    for(int k=-1;k<=1;k++) c.fillPill(cx-5+k*1.6f,cy+k*3,10,1.3f,color);
                }
                case 2 -> Frost.crystal(c,cx,cy,7,Math.PI/2,color);
                case 3 -> {
                    for(int k=0;k<5;k++) c.fillCircle(cx+3.8f*(float)Math.sin(k*1.257),cy+3.8f*(float)Math.cos(k*1.257),2.1f,color);
                    c.fillCircle(cx,cy,1.3f,color);
                }
                case 4 -> c.drawIcon(PulseIcon.AURORA,cx,cy,13,color);
                case 5 -> c.drawIcon(PulseIcon.APPEARANCE,cx,cy,14,color);
                case 6 -> c.drawIcon(PulseIcon.MOON,cx,cy,13,color);
                default -> {
                    c.fillTriangle(cx+2,cy-7,color,cx-5,cy+1,color,cx+.5f,cy+1,color);
                    c.fillTriangle(cx-2,cy+7,color,cx+5,cy-1,color,cx-.5f,cy-1,color);
                }
            }
            MenuFrame.label(c,name,px+26,cy,10.5f,on?ink:lerp(ink,muted,.26f));
            if(on) c.drawIcon(PulseIcon.CHECK,px+half-12,cy,10,accent);
            action(px,py,half,27,u->choose(name),false);
        }
        y+=124;
        if(scene.is("Вручную")||over(x,y,half,22)) c.fillRoundedRect(x,y,half,22,6,shade);
        c.drawCenteredText("Вручную",x+half*.5f,y+11,10,scene.is("Вручную")?accent:muted,false);
        c.drawCenteredText(more?"Свернуть":"Ещё сцены",x+w-half*.5f-6,y+11,10,accent,false);
        c.drawIcon(more?PulseIcon.CHEVRON_UP:PulseIcon.CHEVRON_DOWN,x+w-half*.5f+30,y+11,10,accent);
        action(x,y,half,22,u->choose("Вручную"),false);
        action(x+w-half,y,half,22,u->more=!more,false);
        y+=26;
        if(more) {
            int n=0;
            for(String name:scene.getModes()) if(!MAIN.contains(name) && !name.equals("Вручную")) {
                float px=x+(n%2)*(half+6),py=y+(n/2)*27;
                c.fillRoundedRect(px,py,half,23,6,scene.is(name)?scaleAlpha(accent,.22f):shade);
                c.drawCenteredText(c.truncateText(name,half-6,10,false),px+half/2,py+11,10,ink,false);
                action(px,py,half,23,u->choose(name),false);
                n++;
            }
            y+=((n+1)/2)*27;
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
        MenuFrame.label(c,c.truncateText(title,w*.58f,10.5f,false),x+2,y+(setting instanceof NumberSetting?10:16),10.5f,hover?accent:ink);
        if(setting instanceof NumberSetting num) {
            float bar=w-10,px=x+5,py=y+26,t=num.getNormalized();
            String value=num.formatValue();
            if(num.getName().equals("Частицы сезона")) value=Math.round(num.getFloat()*100)+"%";
            if(num.getName().equals("Скорость")) value=Math.round(num.getFloat()*100)+"%";
            if(num.getName().equals("Время суток")) {
                int minutes=(num.getInt()*60/1000+360)%1440;
                value=String.format(java.util.Locale.ROOT,"%02d:%02d",minutes/60,minutes%60);
            }
            c.drawCenteredText(value,x+w-26,y+10,10,accent,true);
            c.fillRoundedRect(px,py-2,bar,4,2,shade);
            if(t>.001f) c.fillRoundedRect(px,py-2,t*bar,4,2,accent);
            c.fillCircle(px+t*bar,py,4.4f,accent);
            c.fillCircle(px+t*bar,py,2.7f,onAccent);
            action(x,y+13,w,24,u->num.setNormalized((float)Math.clamp((u-px)/bar,0,1)),true);
        } else if(setting instanceof BooleanSetting flag) {
            toggle(c,x+w-29,y+16,flag.get());
            action(x,y,w,31,u->flag.toggle(),false);
        } else if(setting instanceof ModeSetting m) {
            c.fillRoundedRect(x+w*.6f,y+5,w*.4f,22,6,shade);
            c.drawCenteredText(c.truncateText(m.get(),w*.4f-6,10,false),x+w*.8f,y+16,10,ink,false);
            action(x,y,w,31,u->m.cycle(),false);
        } else if(setting instanceof ColorSetting color) {
            c.fillRoundedRect(x+w-21,y+8,19,16,5,color.get());
            c.drawCenteredText(color.formatHex(),x+w-53,y+16,9.6f,muted,false);
            action(x,y,w,31,u->picker=picker==color?null:color,false);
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
    boolean click(float mouseX,float mouseY) {
        mx=mouseX;
        my=mouseY;
        // Smaller controls (the switches in the section list) are registered first.
        for(Hit hit:hits) if(over(hit.x,hit.y,hit.w,hit.h)) {
            drag=hit.drag?hit.action:null;
            if(drag!=null) target=scroll;
            hit.action.accept(mx);
            if(drag==null) hits.clear();
            PulseConfig.getInstance().markDirty();
            return true;
        }
        return false;
    }

    boolean drag(float x) {
        if(drag==null) return false;
        drag.accept(x);
        return true;
    }

    boolean release(float x) {
        if(!drag(x)) return false;
        drag=null;
        PulseConfig.getInstance().markDirty();
        return true;
    }

    void scroll(double amount) {
        if(drag==null) target=Math.clamp(target-(float)amount*36,0,limit);
    }
}
