package dev.workutadlc.gui;

import dev.workutadlc.cosmetic.CosmeticDef;
import dev.workutadlc.render.anim.SpringAnimation;
import net.minecraft.util.Mth;

/** Orientation, framing and manual zoom are independent, so browsing never undoes a user's zoom. */
final class WardrobeCamera {
    enum View {
        FRONT(-20, 1), BACK(166, 1), WINGS(178, .71f), WRIST(-46, 1);

        final float yaw, fit;
        View(float yaw, float fit) {
            this.yaw = yaw;
            this.fit = fit;
        }

        static View forItem(CosmeticDef item) {
            return switch (item.type) {
                case "wings" -> WINGS;
                case "bodywear", "cape" -> BACK;
                case "watch" -> WRIST;
                default -> FRONT;
            };
        }
    }

    private final SpringAnimation yaw = new SpringAnimation(-20, new SpringAnimation.SpringSpec(168, .94f));
    private final SpringAnimation framing = new SpringAnimation(1, new SpringAnimation.SpringSpec(220, 1));
    private final SpringAnimation zoom = new SpringAnimation(1, new SpringAnimation.SpringSpec(390, 1));
    private final SpringAnimation fit = new SpringAnimation(1, new SpringAnimation.SpringSpec(260, 1));
    private View home = View.FRONT;
    private View candidate;
    private float hoverTime;
    private boolean manual;

    float yaw() { return yaw.getValue(); }
    float scale() { return Math.min(framing.getValue(), fit.getValue()) * zoom.getValue(); }

    void fitOutfit(float limit) {
        // Fit a larger item immediately. Ease back in when removing it, preserving manual zoom.
        if (limit < fit.getValue()) fit.snapTo(limit);
        else fit.setTarget(limit);
    }

    void focus(View view) {
        home = view;
        manual = false;
        candidate = null;
        aim(view);
    }

    private void aim(View view) {
        yaw.setTarget(yaw() + Mth.wrapDegrees(view.yaw - yaw()));
        framing.setTarget(view.fit);
    }

    void update(float dt, View hover) {
        // Ignore the cards the cursor merely passes over on the way to an item.
        if (candidate != hover) {
            candidate = hover;
            hoverTime = 0;
        }
        if (!manual && hoverTime < .14f) {
            hoverTime += dt;
            if (hoverTime >= .14f) aim(hover == null ? home : hover);
        }
        yaw.update(dt);
        framing.update(dt);
        fit.update(dt);
        zoom.update(dt);
    }

    void drag(float degrees) {
        manual = true;
        yaw.snapTo(Mth.wrapDegrees(degrees));
    }

    void flip() {
        manual = true;
        yaw.setTarget(yaw() + 180);
    }

    void scroll(float steps) {
        zoom.setTarget(Math.clamp(zoom.getTarget() + steps * .08f, .55f, 1.8f));
    }

    void reset() {
        focus(home);
        zoom.setTarget(1);
    }
}
