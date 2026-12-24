package dev.workutadlc.module.impl;

import dev.workutadlc.bind.Bind;
import dev.workutadlc.module.Category;
import dev.workutadlc.module.Module;

/**
 * Movement module: removes the vanilla 10-tick jump cooldown via LivingEntityMixin.
 */
public final class NoJumpDelayModule extends Module {
    public NoJumpDelayModule() {
        super("no_jump_delay", "NoJumpDelay", "Removes the delay between consecutive jumps",
                Category.MOVEMENT, Bind.NONE, false);
    }

    public int getTargetDelay() {
        return 0;
    }
}
