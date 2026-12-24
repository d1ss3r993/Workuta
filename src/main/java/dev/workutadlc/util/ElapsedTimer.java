package dev.workutadlc.util;

public final class ElapsedTimer {
    private long startMillis = System.currentTimeMillis();

    public boolean hasElapsed(double delayMillis) {
        return (double) (System.currentTimeMillis() - startMillis) >= delayMillis;
    }

    public boolean hasElapsed(long delayMillis) {
        return System.currentTimeMillis() - startMillis >= delayMillis;
    }

    public boolean hasElapsedStrict(long delayMillis) {
        return System.currentTimeMillis() - startMillis > delayMillis;
    }

    public long elapsedMillis() {
        return System.currentTimeMillis() - startMillis;
    }

    public long getElapsedMillis() {
        return System.currentTimeMillis() - startMillis;
    }

    public void reset() {
        startMillis = System.currentTimeMillis();
    }

    public void setStartMillis(long startMillis) {
        this.startMillis = startMillis;
    }

    public boolean hasClockAdvanced() {
        return startMillis < System.currentTimeMillis();
    }

    public boolean elapsedAndReset(long delayMillis, boolean reset) {
        boolean elapsed = getElapsedMillis() >= delayMillis;
        if (elapsed && reset) {
            reset();
        }
        return elapsed;
    }
}
