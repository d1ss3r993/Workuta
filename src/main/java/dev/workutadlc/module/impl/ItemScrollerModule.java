package dev.workutadlc.module.impl;

import dev.workutadlc.bind.Bind;
import dev.workutadlc.module.Category;
import dev.workutadlc.module.Module;
import dev.workutadlc.module.setting.BooleanSetting;
import dev.workutadlc.module.setting.NumberSetting;

/**
 * Player module: drag with LMB + Shift over container slots to quick-move stacks smoothly.
 */
public final class ItemScrollerModule extends Module {
    private final NumberSetting delay = addSetting(new NumberSetting(
            "Delay", "Minimum delay between scrolled slots in ms", 0.0, 200.0, 5.0, 0.0, "ms"
    ));
    private final BooleanSetting requireShift = addSetting(new BooleanSetting(
            "Require Shift", "Require holding Shift while dragging LMB across slots", true
    ));

    private int lastSlotIndex = -1;
    private long lastMoveMs = 0L;

    public ItemScrollerModule() {
        super("item_scroller", "ItemScroller", "Drag with LMB (+Shift) across inventory/chest slots to move items quickly",
                Category.PLAYER, Bind.NONE, false);
    }

    @Override
    protected void onDisable() {
        resetDrag();
    }

    public boolean canQuickMove(int slotIndex, boolean shiftDown, long nowMs) {
        if (!isEnabled() || slotIndex < 0) {
            return false;
        }
        if (requireShift.get() && !shiftDown) {
            return false;
        }
        if (slotIndex == lastSlotIndex) {
            return false;
        }
        return (nowMs - lastMoveMs) >= delay.getInt();
    }

    public void recordMove(int slotIndex, long nowMs) {
        lastSlotIndex = slotIndex;
        lastMoveMs = nowMs;
    }

    public void resetDrag() {
        lastSlotIndex = -1;
        lastMoveMs = 0L;
    }
}
