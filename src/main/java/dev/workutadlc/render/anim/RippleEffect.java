package dev.workutadlc.render.anim;

import dev.workutadlc.render.ColorUtil;
import dev.workutadlc.render.PulseDrawContext;

/**
 * Material You radial ink ripple analytically clipped to its rounded host container.
 */
public final class RippleEffect {
    private final float centerX;
    private final float centerY;
    private final float boxX;
    private final float boxY;
    private final float boxW;
    private final float boxH;
    private final float rLeft;
    private final float rRight;
    private final float maxRadius;
    private final int baseColor;
    private final boolean clipToContent;

    private float radius;
    private float alpha = 0.22f;

    public RippleEffect(
            float centerX, float centerY,
            float boxX, float boxY, float boxW, float boxH,
            float rLeft, float rRight,
            int baseColor,
            boolean clipToContent
    ) {
        this.centerX = centerX;
        this.centerY = centerY;
        this.boxX = boxX;
        this.boxY = boxY;
        this.boxW = boxW;
        this.boxH = boxH;
        this.rLeft = rLeft;
        this.rRight = rRight;
        this.baseColor = baseColor;
        this.clipToContent = clipToContent;

        float dx = Math.max(centerX - boxX, (boxX + boxW) - centerX);
        float dy = Math.max(centerY - boxY, (boxY + boxH) - centerY);
        this.maxRadius = (float) Math.hypot(dx, dy) + 6.0f;
        this.radius = 4.0f;
    }

    public boolean isClipToContent() {
        return clipToContent;
    }

    public boolean update(float dt) {
        float expandSpeed = maxRadius * 3.4f;
        radius = Math.min(maxRadius, radius + expandSpeed * dt);
        if (radius >= maxRadius * 0.42f) {
            alpha -= 0.56f * dt;
        }
        return alpha <= 0.004f;
    }

    public void render(PulseDrawContext ctx) {
        if (alpha <= 0.004f) {
            return;
        }
        ctx.drawRoundedRipple(
                boxX, boxY, boxW, boxH,
                rLeft, rRight,
                centerX, centerY,
                radius,
                ColorUtil.scaleAlpha(baseColor, alpha)
        );
    }
}
