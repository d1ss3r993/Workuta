package dev.workutadlc.module.impl.killaura;

/** The fallback is always available. Personal rotations live outside shareable game configs. */
public final class NeuroSettings {
    public final DuelTraining training;

    public NeuroSettings() { this(new DuelTraining()); }
    NeuroSettings(DuelTraining training) { this.training=training; }

    public NeuroProfile profile() { return NeuroProfile.AUTO; }
    public NeuroProfile.Focus region() { return NeuroProfile.Focus.TORSO; }
    public int reactionTicks() { return 2; }
}
