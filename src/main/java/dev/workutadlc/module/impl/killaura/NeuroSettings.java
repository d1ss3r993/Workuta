package dev.workutadlc.module.impl.killaura;

import dev.workutadlc.module.setting.ModeSetting;
import dev.workutadlc.module.setting.NumberSetting;
import java.util.List;
import java.util.function.ToIntFunction;
import static dev.workutadlc.module.impl.killaura.NeuroProfile.*;

/** Both the module drawer and the live preview edit the same config-backed values. */
public final class NeuroSettings {
    public final DuelTraining training = new DuelTraining();
    public final ModeSetting style = new ModeSetting("Neuro profile", "Manual keeps your edits when switching profiles",
            List.of("Balanced", "Sharp", "Steady", "Airborne", "Manual"), "Balanced");
    public final ModeSetting focus = new ModeSetting("Neuro focus", "Preferred region of the target",
            java.util.Arrays.stream(Focus.values()).map(zone -> zone.label).toList(), Focus.TORSO.label);

    public final NumberSetting reaction = new NumberSetting("Neuro reaction",
            "Delay before turning to a new target and reacting to direction changes", 50,250,50,150,"ms");
    public final NumberSetting missChance = new NumberSetting("Neuro miss chance",
            "Occasionally swing without hitting. Never twice in a row.",0,25,1,3,"%");

    public int reactionTicks() { return reaction.getInt()/50; }

    public record Control(NumberSetting setting, ToIntFunction<NeuroProfile> read) {
        Control(String name, String description, int min, int max, int step, String unit, ToIntFunction<NeuroProfile> read) {
            this(new NumberSetting(name, description, min, max, step, read.applyAsInt(BALANCED), unit), read);
        }

        int value() { return setting.getInt(); }
    }

    private final Control yaw = new Control("Yaw limit", "Horizontal speed per tick", 8, 55, 1, "°", NeuroProfile::yaw);
    private final Control pitch = new Control("Pitch limit", "Vertical speed on level ground", 2, 18, 1, "°", NeuroProfile::pitch);
    private final Control jump = new Control("Jump response", "Additional pitch speed when height changes", 0, 200, 5, "%", NeuroProfile::jump);
    private final Control lead = new Control("Motion lead", "Carry horizontal motion between observations", 0, 150, 5, "%", NeuroProfile::lead);
    private final Control filter = new Control("Stabilization", "Filter small movements while keeping quick turns responsive", 0, 100, 5, "%", NeuroProfile::filter);
    private final Control correction = new Control("Final correction", "How quickly the stroke settles", 40, 160, 5, "%", NeuroProfile::correction);
    private final Control overshoot = new Control("Turn overshoot", "Landing variation on large turns", 0, 175, 5, "%", NeuroProfile::overshoot);
    private final Control tremor = new Control("Micro motion", "Amplitude of short hand movements", 0, 175, 5, "%", NeuroProfile::tremor);
    private final Control impulse = new Control("Swing impulse", "Horizontal movement after a swing or at distance", 0, 175, 5, "%", NeuroProfile::impulse);
    private final Control spread = new Control("Point spread", "How far the focus can wander within the box", 0, 150, 5, "%", NeuroProfile::spread);

    public final List<Control> controls = List.of(yaw, pitch, jump, lead, filter, correction, overshoot, tremor, impulse, spread);

    public NeuroProfile profile() {
        return switch (style.get()) {
            case "Sharp" -> SHARP;
            case "Steady" -> STEADY;
            case "Airborne" -> AIRBORNE;
            case "Manual" -> new NeuroProfile(yaw.value(), pitch.value(), jump.value(), lead.value(), filter.value(),
                    correction.value(), overshoot.value(), tremor.value(), impulse.value(), spread.value());
            default -> BALANCED;
        };
    }

    public Focus region() { return Focus.from(focus.get()); }

    /** Editing a preset creates a complete personal copy. Merely browsing never overwrites it. */
    public void edit(Control control, double value) {
        if (!style.is("Manual")) {
            NeuroProfile base = profile();
            for (Control c : controls) c.setting().setValueQuiet((double)c.read().applyAsInt(base));
            style.setValue("Manual");
        }
        control.setting().setValue(value);
    }

    public void reset() {
        style.setValue(style.getDefaultValue());
        focus.setValue(focus.getDefaultValue());
        reaction.setValue(reaction.getDefaultValue());
        missChance.setValue(missChance.getDefaultValue());
        for (Control c : controls) c.setting().setValue(c.setting().getDefaultValue());
    }
}
