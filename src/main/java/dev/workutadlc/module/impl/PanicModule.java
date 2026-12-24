package dev.workutadlc.module.impl;

import dev.workutadlc.bind.Bind;
import dev.workutadlc.module.Category;
import dev.workutadlc.module.Module;
import dev.workutadlc.module.PanicManager;

/**
 * Misc module: completely hides all traces of WorkutaDLC until {@code .retern} is typed in chat.
 */
public final class PanicModule extends Module {
    public PanicModule() {
        super("panic", "Panic", "Completely hides WorkutaDLC until .retern is typed in chat",
                Category.MISC, Bind.NONE, false);
    }

    @Override
    protected void onEnable() {
        PanicManager.getInstance().activatePanic();
    }
}
