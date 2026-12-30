package dev.workutadlc.gui;

import dev.workutadlc.module.Module;
import dev.workutadlc.module.ModuleManager;
import dev.workutadlc.module.impl.InterfaceModule;
import dev.workutadlc.module.setting.*;
import dev.workutadlc.render.ColorUtil;
import dev.workutadlc.render.PulseDrawContext;
import dev.workutadlc.theme.M3ColorScheme;

import java.util.ArrayList;
import java.util.List;

import static dev.workutadlc.gui.PulseLocalization.*;

/** Popup in logical HUD coordinates. Actions edit the same settings that profiles serialize. */
final class HudContextMenu {
    private static final int ROW = 19, HEADER = 24;
    private record Widget(String id, String name, Setting<?> setting) {
        boolean visible() {
            return setting instanceof BooleanSetting flag ? flag.get() : ((MultiSelectSetting)setting).isSelected(name);
        }
        void set(boolean active) {
            if (setting instanceof BooleanSetting flag) flag.setValue(active);
            else ((MultiSelectSetting)setting).setSelected(name, active);
        }
    }
    private record Item(String label, String value, Runnable click, NumberSetting number, boolean danger) {}
    private final List<Item> rows = new ArrayList<>();
    private InterfaceModule hud;
    private String id, title;
    private float originX, originY, x, y, width, height, progress;
    private int offset, visible;

    boolean open() { return id != null; }
    void close() { id = null; rows.clear(); hud = null; }

    private static Setting<?> find(Module owner, String key) {
        for (var setting : owner.getSettings()) if (setting.getName().equals(key)) return setting;
        throw new IllegalArgumentException(key);
    }

    void show(InterfaceModule ui, String target, float mx, float my) {
        hud = ui;
        id = target;
        originX = mx;
        originY = my;
        progress = 0;
        offset = visible = 0;
        rebuild();
    }

    private void option(MultiSelectSetting group, String name) {
        toggle(optionLabel(name), group.isSelected(name), () -> group.toggle(name));
    }

    private void toggle(String label, boolean on, Runnable action) {
        rows.add(new Item(label, on ? ui("Вкл","On") : ui("Выкл","Off"), action, null, false));
    }

    private void setting(String name) {
        Setting<?> s = find(hud, name);
        if (!s.isVisible()) return;
        if (s instanceof BooleanSetting flag) toggle(settingLabel(name), flag.get(), flag::toggle);
        if (s instanceof NumberSetting number) number(settingLabel(name), number);
        if (s instanceof ModeSetting mode)
            rows.add(new Item(settingLabel(name), optionLabel(mode.get()), mode::cycle, null, false));
        if (s instanceof MultiSelectSetting group)
            for (String key : group.getOptions()) option(group, key);
    }

    private void number(String label, NumberSetting number) {
        rows.add(new Item(label, number.formatValue(), null, number, false));
    }

    private void rebuild() {
        rows.clear();
        var elements = find(hud,"HUD Elements");
        var options = (MultiSelectSetting)find(hud,"HUD Options");
        var widgets = new ArrayList<>(List.of(
                new Widget("watermark","Watermark",elements),
                new Widget("coordinates","Coordinates",options),
                new Widget("arraylist","ArrayList",elements),
                new Widget("target_hud","Target HUD",elements),
                new Widget("potion_hud","Potion HUD",elements),
                new Widget("keybinds_hud","Keybinds HUD",elements),
                new Widget("armor_hud","Armor HUD",elements),
                new Widget("keystrokes","Keystrokes",elements),
                new Widget("media_hud","Media Player",elements),
                new Widget("island","Dynamic Island",find(hud,"Dynamic Island")),
                new Widget("hotbar","Custom Hotbar",find(hud,"Custom Hotbar"))));
        if (hud.prism()) widgets.add(new Widget("inventory_hud","Inventory HUD",find(hud,"Inventory HUD")));
        var helper = ModuleManager.getInstance().getFuntimeHelper();
        if (helper != null && helper.isEnabled())
            widgets.add(new Widget("funtime_hud","FuntimeHelper",find(helper,"Show HUD")));
        if (id.isEmpty()) {
            title = ui("Добавить виджет","Add widget");
            for (Widget w : widgets) {
                if (!w.visible()) rows.add(new Item(optionLabel(w.name()), "+", () -> {
                    w.set(true);
                    close();
                }, null, false));
            }
            if (rows.isEmpty()) rows.add(new Item(ui("Все виджеты добавлены","All widgets added"),"",null,null,false));
            setting("HUD Scale");
            return;
        }
        String key = id.equals("armor_vertical") || id.equals("prism_armor") ? "armor_hud" : id;
        Widget selected = widgets.stream().filter(w -> w.id().equals(key)).findFirst().orElse(null);
        if (selected == null || !selected.visible()) { close(); return; }
        title = optionLabel(selected.name());
        var scale = hud.widgetScale(key);
        if (scale != null) number(ui("Размер","Size"),scale);
        switch (key) {
            case "hotbar" -> {
                var hearts = (BooleanSetting)find(hud,"Custom Hearts");
                var hunger = (BooleanSetting)find(hud,"Custom Hunger");
                toggle(ui("Сердца","Hearts"),hearts.get(),hearts::toggle);
                toggle(ui("Индикатор голода","Hunger"),hunger.get(),hunger::toggle);
            }
            case "inventory_hud" -> setting("Vertical Inventory");
            case "armor_hud" -> {
                var layout = (ModeSetting)find(hud,"Armor Layout");
                toggle(ui("Вертикально","Vertical"),layout.is("Vertical"),
                        () -> layout.setValue(layout.is("Vertical") ? "Horizontal" : "Vertical"));
                option(options,"Show Totems");
            }
            case "arraylist" -> setting("ArrayList Categories");
            case "media_hud" -> option(options,"Media Lyrics");
            case "keystrokes" -> option(options,"Mouse & CPS");
            case "potion_hud" -> option(options,"Hide Vanilla Effects");
            case "island" -> {
                for (String name : List.of("Island toggles","Island network","Island levels","Island air",
                        "Island use","Island durability","Alerts","Armor %","Effect Time")) setting(name);
            }
            case "funtime_hud" -> {
                var group = (MultiSelectSetting)find(helper,"HUD Options");
                for (String name : group.getOptions()) option(group,name);
            }
        }
        if (!hud.isHudLocked() && !key.equals("hotbar") && !key.equals("island")) {
            rows.add(new Item(ui("Сбросить позицию","Reset position"),"", () -> {
                HudDragManager.getInstance().restoreDefault(id);
                close();
            },null,false));
        }
        rows.add(new Item(ui("Убрать","Remove"),"", () -> {
            selected.set(false);
            close();
        },null,true));
    }

    void scroll(double dy) {
        offset = Math.clamp(offset - (int)Math.signum(dy), 0, Math.max(0,rows.size()-visible));
    }

    boolean contains(float mx, float my) {
        return open() && mx >= x && mx <= x+width && my >= y && my <= y+height;
    }

    void click(float mx, float my) {
        if (!contains(mx,my) || (my < y+HEADER && mx > x+width-23)) { close(); return; }
        int index = (int)Math.floor((my-y-HEADER)/ROW);
        if (index < 0 || index >= visible || offset+index >= rows.size()) return;
        Item row = rows.get(offset+index);
        if (row.number != null) {
            NumberSetting n = row.number;
            if (mx < x+width-75) return;
            if (mx > x+width-22) n.setValue(n.get()+n.getStep());
            else if (mx < x+width-54) n.setValue(n.get()-n.getStep());
            else n.setValue(n.getDefaultValue());
        } else if (row.click != null) row.click.run();
        if (open()) {
            if (id.equals("armor_vertical") || id.equals("armor_hud") || id.equals("prism_armor"))
                id = ((ModeSetting)find(hud,"Armor Layout")).is("Vertical") ? "armor_vertical" : hud.prism() ? "prism_armor" : "armor_hud";
            rebuild();
        }
    }

    void draw(PulseDrawContext ctx, M3ColorScheme s, float mx, float my, float dt) {
        if (!open()) return;
        progress = Math.min(1, progress + dt*10);
        width = Math.min(181,ctx.getLogicalWidth()-8);
        float bottom = ctx.getLogicalHeight()-ctx.toLogicalY(16)-4;
        visible = Math.clamp((int)((bottom-HEADER-10)/ROW),1,rows.size());
        offset = Math.min(offset, rows.size()-visible);
        height = HEADER+visible*ROW+5;
        x = Math.clamp(originX,4,Math.max(4,ctx.getLogicalWidth()-width-4));
        y = Math.clamp(originY,4,Math.max(4,bottom-height)) + 3*(1-progress);
        ctx.drawElevationShadow(x,y,width,height,7,2,s.shadow());
        ctx.fillRoundedRect(x,y,width,height,7,ColorUtil.scaleAlpha(s.surfaceContainerLow(),.99f));
        ctx.strokeRoundedRect(x,y,width,height,7,.7f,s.outlineVariant());
        ctx.drawBoldText(title,x+9,y+6,8.4f,s.primary());
        ctx.drawCenteredText("×",x+width-12,y+11,11,s.onSurfaceVariant(),false);
        ctx.fillRect(x+6,y+HEADER-2,width-12,.6f,s.outlineVariant());
        for (int i=0;i<visible;i++) {
            Item row = rows.get(offset+i);
            float cy = y+HEADER+(i+.5f)*ROW;
            int color = row.danger ? s.error() : s.primary();
            if (contains(mx,my) && Math.abs(my-cy)<ROW/2f && (row.click!=null || row.number!=null))
                ctx.fillRoundedRect(x+4,cy-9,width-8,18,4,ColorUtil.scaleAlpha(color,.16f));
            float right = x+width-11;
            float space = row.number!=null ? 76 : ctx.measureBoldText(row.value,7.3f)+12;
            ctx.drawText(ctx.truncateText(row.label,width-space-13,7.6f,false),x+10,cy-ctx.lineHeight(7.6f)/2,
                    7.6f,row.danger ? color : s.onSurface());
            if (row.number!=null) {
                ctx.fillPill(right-57,cy-.5f,6,1,color);
                ctx.drawCenteredText(row.value,right-27,cy,7.3f,s.onSurface(),true);
                ctx.drawCenteredText("+",right,cy,10,color,true);
            } else if (row.danger) {
                ctx.fillPill(right-6,cy-.5f,6,1,color);
            } else {
                ctx.drawBoldText(row.value,right-ctx.measureBoldText(row.value,7.3f),cy-ctx.lineHeight(7.3f)/2,7.3f,color);
            }
        }
        if (visible<rows.size()) {
            float unit = visible*ROW/(float)rows.size();
            ctx.fillPill(x+width-3,y+HEADER+unit*offset,1.5f,visible*unit,s.primary());
        }
    }
}
