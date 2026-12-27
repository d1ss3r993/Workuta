package dev.workutadlc.gui;

/** A second, matching input confirms the request. Changing target invalidates the first click. */
final class ConfirmAction {
    private static final long WINDOW = 2_500_000_000L;
    private String pending;
    private long since;

    boolean accept(String action) {
        if (pending(action)) {
            cancel();
            return true;
        }
        pending = action;
        since = System.nanoTime();
        return false;
    }

    boolean pending(String action) {
        return pending != null && pending.equals(action) && remaining() > 0;
    }

    float remaining() {
        return pending == null ? 0 : Math.max(0, 1 - (System.nanoTime() - since) / (float)WINDOW);
    }

    void cancel() { pending = null; }
}
