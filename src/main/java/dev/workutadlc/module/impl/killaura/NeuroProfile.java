package dev.workutadlc.module.impl.killaura;

/** Limits in degrees per game tick. Other controls are percentages of the base response. */
public record NeuroProfile(int yaw, int pitch, int jump, int lead, int filter, int correction,
                           int overshoot, int tremor, int impulse, int spread) {
    public static final NeuroProfile AUTO = new NeuroProfile(32, 8, 115, 100, 55, 110, 12, 8, 0, 24);
    public static final NeuroProfile BALANCED = new NeuroProfile(32, 7, 110, 100, 0, 100, 100, 100, 100, 100);
    public static final NeuroProfile SHARP = new NeuroProfile(44, 8, 125, 115, 15, 120, 125, 85, 125, 95);
    public static final NeuroProfile STEADY = new NeuroProfile(21, 5, 90, 55, 90, 85, 20, 10, 15, 50);
    public static final NeuroProfile AIRBORNE = new NeuroProfile(34, 9, 175, 90, 40, 110, 55, 45, 40, 65);

    public enum Focus {
        TORSO("Torso", .63), CHEST("Upper body", .75), WHOLE("Full box", .55), CENTER("Center", .50);

        public final String label;
        final double height;

        Focus(String label, double height) {
            this.label = label;
            this.height = height;
        }

        public static Focus from(String name) {
            return switch (name) {
                case "Upper body" -> CHEST;
                case "Full box" -> WHOLE;
                case "Center" -> CENTER;
                default -> TORSO;
            };
        }
    }
}
