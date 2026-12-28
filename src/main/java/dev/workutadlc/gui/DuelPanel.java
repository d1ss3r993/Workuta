package dev.workutadlc.gui;

import dev.workutadlc.module.impl.KillAuraModule;
import dev.workutadlc.module.impl.killaura.DuelModel;
import dev.workutadlc.module.impl.killaura.DuelTraining;
import dev.workutadlc.render.PulseDrawContext;
import dev.workutadlc.theme.M3ColorScheme;
import static dev.workutadlc.gui.PulseLocalization.ui;
import static dev.workutadlc.render.ColorUtil.scaleAlpha;

public final class DuelPanel {
    private DuelPanel() {}

    static String time(int count) {
        int seconds=count/20;
        return (seconds/60)+":"+(seconds%60<10?"0":"")+seconds%60;
    }

    private static String status(DuelTraining data) {
        return switch(data.status()) {
            case OFF -> ui("Ручная демонстрация","Manual demonstration");
            case ARMED -> ui("Ожидание KillAura","Waiting for KillAura");
            case PAUSED -> ui("Запись на паузе","Recording paused");
            case MENU -> ui("Пауза в меню","Paused in menu");
            case FOOD -> ui("Пауза · еда или питьё","Paused · eating or drinking");
            case WAIT -> ui("Ожидание PvP","Waiting for PvP");
            case CONFIRM -> ui("Ожидание урона","Waiting for damage");
            case ACTIVE -> data.mace()?ui("Запись · булава","Recording · mace"):ui("Запись · обычное","Recording · standard");
            case FREECAM -> ui("Пауза · Freecam","Paused · Freecam");
            case AUTO_POTION -> ui("Пауза · AutoPotion","Paused · AutoPotion");
            case FULL -> ui("Лимит записи","Recording full");
        };
    }

    public static void indicator(PulseDrawContext ctx,DuelTraining data) {
        String text=status(data)+"    "+time(data.track(data.mace()).size());
        float w=ctx.measureText(text,9)+30,x=(ctx.getLogicalWidth()-w)*.5f;
        ctx.fillRoundedRect(x,39,w,19,9,0xd8101118);
        ctx.fillCircle(x+10,48.5f,2.7f,data.status()==DuelTraining.Status.ACTIVE?0xffff617b:0xffffbc65);
        ctx.drawCenteredText(text,x+w/2+5,48.5f,9,0xfff4f5ff,false);
    }

    static void draw(PulseDrawContext ctx,M3ColorScheme s,KillAuraModule aura,boolean mace,
                     float x,float y,float w,float h,float alpha) {
        var data=aura.neuroSettings().training;
        var t=data.track(mace);
        var model=t.model();
        int ink=scaleAlpha(s.onSurface(),alpha),muted=scaleAlpha(s.onSurfaceVariant(),alpha);
        int accent=scaleAlpha(s.primary(),alpha),mint=scaleAlpha(0xff47d7ab,alpha);
        float left=x+14,right=x+356,width=w-372;
        for (int i=0;i<2;i++) {
            float bx=i==0 ? x : x+340, bw=i==0 ? 330 : w-340;
            ctx.fillRoundedRect(bx,y,bw,h,10,scaleAlpha(s.surfaceContainer(),alpha*.72f));
            ctx.strokeRoundedRect(bx,y,bw,h,10,.75f,scaleAlpha(s.outlineVariant(),alpha*.65f));
        }
        MenuFrame.label(ctx,status(data),left,y+20,11,ink);
        String ka=aura.isEnabled() ? ui("KA включена","KA enabled") : ui("KA выключена","KA disabled");
        MenuFrame.label(ctx,ka,left+302-ctx.measureText(ka,8.6f),y+20,8.6f,accent);
        MenuFrame.label(ctx,ui("Включи KillAura и сражайся вручную.","Enable KillAura and fight manually."),left,y+42,9,muted);
        MenuFrame.label(ctx,ui("На время записи и паузы автоатака отключена.","Auto attacks stay off while teaching or paused."),left,y+57,8.7f,muted);
        ctx.fillPill(left,y+115,302,1,scaleAlpha(muted,.18f));
        MenuFrame.label(ctx,ui("Записи по оружию","Weapon recordings"),left,y+133,10,ink);
        String[] labels={ui("Время в бою","Combat time"),ui("Кадры","Samples"),ui("Паузы до 0,05°","Still frames under 0.05°"),ui("Флики от 14°","Flicks from 14°")};
        for (int i=0;i<4;i++) {
            float bx=left+i%2*154,by=y+190+i/2*63;
            ctx.fillRoundedRect(bx,by,148,56,7,scaleAlpha(s.surfaceContainerLowest(),alpha*.62f));
            MenuFrame.label(ctx,labels[i],bx+11,by+15,8.4f,muted);
            String value=switch(i) {
                case 0 -> time(t.size());
                case 1 -> Integer.toString(t.size());
                case 2 -> Integer.toString(t.rests());
                default -> Integer.toString(t.flicks());
            };
            MenuFrame.label(ctx,value,bx+11,by+36,14,ink);
        }
        MenuFrame.label(ctx,ui("Цель · 20 минут боя","Goal · 20 minutes in combat"),left,y+331,9.3f,ink);
        ctx.fillPill(left,y+345,302,5,scaleAlpha(muted,.16f));
        if (t.size()>0) ctx.fillPill(left,y+345,Math.clamp(302*t.size()/24000f,5,302),5,accent);
        String info=t.failed()?ui("Ошибка данных на диске","Disk or recording error")
                :t.loading()?ui("Загрузка записи…","Loading recording…")
                :t.busy()?ui("Идёт обучение…","Training…")
                :t.size()<DuelModel.MIN_SAMPLES?ui("Для обучения нужно ещё ","Samples needed to train · ")+(DuelModel.MIN_SAMPLES-t.size())
                :t.size()>=DuelTraining.LIMIT ? ui("Лимит 40 минут. Данные сохранены.","40-minute limit reached.")
                :t.rests()>.85f*t.size()?ui("Много пауз. Запиши ещё несколько активных боёв.","Mostly idle. Record more active fights.")
                :ui("Можно обучать. Добавляй разные ситуации боя.","Ready to train. Try different combat situations.");
        MenuFrame.label(ctx,info,left,y+372,8.8f,t.failed()?scaleAlpha(s.error(),alpha):accent);
        MenuFrame.label(ctx,ui("Две модели хранятся локально. Лимит по 40 минут.","Two local models, up to 40 minutes each."),left,y+392,8.4f,muted);
        MenuFrame.label(ctx,ui("Проверка модели","Model validation"),right,y+20,11,ink);
        String label=t.active()!=null ? ui("В Neuro","Used in Neuro") : model==null ? ui("Нет модели","Untrained") : ui("Готова","Ready");
        MenuFrame.label(ctx,label,right+width-ctx.measureText(label,9),y+20,9,accent);
        MenuFrame.label(ctx,ui("Запись","Recorded"),right+13,y+46,8.8f,muted);
        ctx.fillCircle(right+4,y+46,3,accent);
        MenuFrame.label(ctx,ui("Прогноз","Prediction"),right+120,y+46,8.8f,muted);
        ctx.fillCircle(right+111,y+46,3,mint);
        for (int axis=0;axis<2;axis++) {
            float top=y+61+axis*99;
            ctx.fillRoundedRect(right,top,width,91,7,scaleAlpha(s.surfaceContainerLowest(),alpha*.67f));
            MenuFrame.label(ctx,axis==0?"Yaw":"Pitch",right+10,top+13,8.5f,muted);
            float cy=top+51;
            ctx.fillPill(right+9,cy,width-18,.8f,scaleAlpha(muted,.3f));
            if (model==null) {
                ctx.drawCenteredText(ui("Здесь появится график после обучения","Train to see the trace"),right+width/2,cy-12,9,muted,false);
                continue;
            }
            graph(ctx,model,axis==0,right+10,cy,width-20,accent,mint);
        }
        String score=model==null ? ui("Последние 10% записи остаются для проверки.","The last 10% is reserved for validation.")
                :ui("Средняя ошибка за тик · ","Mean error per tick · ")+Math.round(model.error()*100)/100f+"°   /   "+model.previewSize()+ui(" кадров"," frames");
        MenuFrame.label(ctx,score,right,y+275,9.3f,ink);
        MenuFrame.label(ctx,model==null ? ui("Для каждого оружия обучи свою модель.","Train each weapon separately.")
                :ui("Всего в модели · ","Recording size · ")+model.size()+ui("    Новых кадров · ","    New samples · ")+(t.size()-model.size()),right,y+295,8.8f,muted);
        ctx.fillPill(right,y+314,width,1,scaleAlpha(muted,.2f));
        MenuFrame.label(ctx,ui("Когда идёт запись","Recording rules"),right,y+335,10,ink);
        MenuFrame.label(ctx,ui("Только видимый игрок, твой удар и урон в бою.","Visible player, your attack and combat damage are required."),right,y+355,8.7f,muted);
        MenuFrame.label(ctx,ui("Еда, питьё и открытые меню ставят запись на паузу.","Eating, drinking and menus pause recording."),right,y+372,8.7f,muted);
        MenuFrame.label(ctx,ui("Отключи AimAssist, TriggerBot и автоматизацию булавы.","Turn off AimAssist, TriggerBot and automated mace modules."),right,y+389,8.7f,muted);
        MenuFrame.label(ctx,ui("Булава в руке переключает модель автоматически.","Holding a mace switches the model automatically."),right,y+406,8.7f,muted);
    }

    private static void graph(PulseDrawContext ctx,DuelModel model,boolean yaw,float x,float cy,float w,int a,int b) {
        int count=model.previewSize();
        float peak=1;
        for (int i=0;i<count;i++) {
            var f=model.actual(i);
            var p=model.predicted(i);
            peak=Math.max(peak,Math.max(Math.abs(yaw?f.yaw():f.pitch()),Math.abs(yaw?p.yaw():p.pitch())));
        }
        ctx.beginMeshBatch();
        float prevX=x,prevA=cy,prevB=cy;
        for (int i=0;i<count;i++) {
            var f=model.actual(i);
            var p=model.predicted(i);
            float px=x+w*i/(count-1),ay=cy-31*(yaw?f.yaw():f.pitch())/peak,by=cy-31*(yaw?p.yaw():p.pitch())/peak;
            if (i>0 && !f.cut()) {
                ctx.drawLine(prevX,prevA,px,ay,1.6f,a);
                ctx.drawLine(prevX,prevB,px,by,.9f,b);
            }
            prevX=px;prevA=ay;prevB=by;
        }
        ctx.endMeshBatch();
    }
}
