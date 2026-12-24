package dev.workutadlc.module.impl.killaura;

public enum RotationMode {
    SILENT("ÐÐµÐ·Ð°Ð¼ÐµÑ‚Ð½Ñ‹Ð¹"),
    STRICT("Ð¡Ñ‚Ñ€Ð¾Ð³Ð¸Ð¹"),
    TARGET("Ð¢Ð°Ñ€Ð³ÐµÑ‚"),
    FREE("Ð¡Ð²Ð¾Ð±Ð¾Ð´Ð½Ñ‹Ð¹");

    final String label;

    RotationMode(String label) {
        this.label = label;
    }

    public String label() {
        return this.label;
    }

    public static RotationMode fromName(String text) {
        if (text == null) {
            return SILENT;
        }

        return switch (text) {
            case "ÐÐµÐ·Ð°Ð¼ÐµÑ‚Ð½Ñ‹Ð¹" -> SILENT;
            case "Ð¡Ñ‚Ñ€Ð¾Ð³Ð¸Ð¹" -> STRICT;
            case "Ð¢Ð°Ñ€Ð³ÐµÑ‚" -> TARGET;
            case "Ð¡Ð²Ð¾Ð±Ð¾Ð´Ð½Ñ‹Ð¹" -> FREE;
            default -> SILENT;
        };
    }
}
