package dev.workutadlc.module.impl.killaura;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.workutadlc.module.impl.KillAuraModule;
import dev.workutadlc.module.setting.ModeSetting;
import dev.workutadlc.module.setting.NumberSetting;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Personal rotation-only presets and snapshots. These never enable a module or touch unrelated options. */
public final class RotationPresets {
    public static final int SIZE = 3;
    private static final String CUSTOM = "custom";
    private final List<ModeSetting> modes;
    private final List<NumberSetting> sliders = new ArrayList<>();
    private final Snapshot[] slots = new Snapshot[SIZE];
    private final String[] names = new String[SIZE];

    public static final class Snapshot {
        private final JsonObject data;

        private Snapshot(JsonObject data) { this.data = data; }

        public String mode() { return data.get("Rotation").getAsString(); }
        public String neuroStyle() { return data.get("Neuro profile").getAsString(); }
        public String matrixFocus() { return data.get("Matrix focus").getAsString(); }
        public String customPath() { return data.getAsJsonObject(CUSTOM).get("pointPath").getAsString(); }

        @Override public boolean equals(Object value) {
            return value instanceof Snapshot other && data.equals(other.data);
        }

        @Override public int hashCode() { return data.hashCode(); }
    }

    public RotationPresets(KillAuraModule aura) {
        var neuro=aura.neuroSettings();
        var matrix=aura.matrixSettings();
        modes=List.of(aura.getRotationSetting(),neuro.style,neuro.focus,matrix.focus);
        sliders.add(neuro.reaction);
        sliders.add(neuro.missChance);
        for (var control : neuro.controls) sliders.add(control.setting());
        sliders.addAll(matrix.controls);
    }

    public Snapshot capture() {
        JsonObject data=new JsonObject();
        for (var mode : modes) data.addProperty(mode.getName(),mode.get());
        for (var slider : sliders) data.addProperty(slider.getName(),slider.getValue());
        data.add(CUSTOM,CustomRotationProfile.get().toJson());
        return new Snapshot(data);
    }

    public void applyToEditor(Snapshot snapshot, KillAuraModule aura) {
        if (aura.getRotationSetting().is("Custom")) {
            CustomRotationProfile.get().fromJson(snapshot.data.getAsJsonObject(CUSTOM));
        } else if (aura.getRotationSetting().is("Neuro")) {
            var neuro = aura.neuroSettings();
            for (var mode : List.of(neuro.style, neuro.focus))
                mode.setValueQuiet(snapshot.data.get(mode.getName()).getAsString());
            for (var slider : List.of(neuro.reaction, neuro.missChance))
                slider.setValueQuiet(snapshot.data.get(slider.getName()).getAsDouble());
            for (var control : neuro.controls) {
                var slider = control.setting();
                slider.setValueQuiet(snapshot.data.get(slider.getName()).getAsDouble());
            }
        }
    }

    public void apply(Snapshot snapshot) {
        for (var mode : modes) mode.setValueQuiet(snapshot.data.get(mode.getName()).getAsString());
        for (var slider : sliders) slider.setValueQuiet(snapshot.data.get(slider.getName()).getAsDouble());
        CustomRotationProfile.get().fromJson(snapshot.data.getAsJsonObject(CUSTOM));
    }

    public Snapshot slot(int index) { return slots[index]; }
    public void save(int index) { slots[index]=capture(); }
    public void clear(int index) {
        slots[index]=null;
        names[index]=null;
    }

    public String name(int index) { return names[index]==null ? "" : names[index]; }

    public void rename(int index, String text) {
        if (slots[index]!=null) names[index]=label(text).strip();
    }

    public static String label(String text) {
        if (text==null) return "";
        StringBuilder clean=new StringBuilder();
        text.codePoints().filter(c->Character.isLetterOrDigit(c) || " ._-+".indexOf(c)>=0)
                .limit(24).forEach(clean::appendCodePoint);
        return clean.toString();
    }

    public JsonObject toJson() {
        var json=new JsonObject();
        for (int i=0; i<SIZE; i++) {
            if (slots[i]==null) continue;
            var data=slots[i].data.deepCopy();
            if (!name(i).isEmpty()) data.addProperty("name",name(i));
            json.add(Integer.toString(i),data);
        }
        return json;
    }

    public void fromJson(JsonElement raw) {
        Arrays.fill(slots,null);
        Arrays.fill(names,null);
        if (raw==null || !raw.isJsonObject()) return;
        var json=raw.getAsJsonObject();
        for (int i=0; i<SIZE; i++) {
            var input=json.get(Integer.toString(i));
            if (input==null || !input.isJsonObject()) continue;
            var obj=input.getAsJsonObject();
            slots[i]=readSlot(obj);
            var title=obj.get("name");
            if (title!=null && title.isJsonPrimitive() && title.getAsJsonPrimitive().isString()) {
                rename(i,title.getAsString());
            }
        }
    }

    // Validate each slot independently before it can be applied. Never stage data in the running profile.
    private Snapshot readSlot(JsonObject input) {
        var custom=input.get(CUSTOM);
        if (custom==null || !custom.isJsonObject()) return null;
        JsonObject data=new JsonObject();
        for (var mode : modes) {
            var value=input.get(mode.getName());
            if (value==null || !value.isJsonPrimitive()) return null;
            String selected=value.getAsString();
            if ("Rotation".equals(mode.getName())) selected=KillAuraRotationEngine.knownMode(selected);
            if (selected==null || !mode.getModes().contains(selected)) return null;
            data.addProperty(mode.getName(),selected);
        }
        for (var slider : sliders) {
            var value=input.get(slider.getName());
            if (value==null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isNumber()) return null;
            double number=value.getAsDouble();
            if (!Double.isFinite(number) || number<slider.getMin() || number>slider.getMax()) return null;
            data.addProperty(slider.getName(),number);
        }
        data.add(CUSTOM,CustomRotationProfile.normalized(custom.getAsJsonObject()));
        return new Snapshot(data);
    }
}
