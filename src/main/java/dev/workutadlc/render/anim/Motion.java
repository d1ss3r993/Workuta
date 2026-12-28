package dev.workutadlc.render.anim;

/** Small, bounded easing curves shared by screen and HUD timelines. */
public final class Motion {
    private Motion() {}

    public static float smooth(float progress) {
        float t = Math.clamp(progress, 0f, 1f);
        return t * t * (3f - 2f * t);
    }

    public static float stagger(float progress, float delay) {
        float start = Math.clamp(delay, 0f, .5f);
        return smooth((progress - start) / (1 - start));
    }

    public static float easeOut(float progress) {
        float left = 1 - Math.clamp(progress, 0f, 1f);
        return 1 - left * left * left;
    }
}
