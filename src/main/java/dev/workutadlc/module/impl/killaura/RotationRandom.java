package dev.workutadlc.module.impl.killaura;

import java.util.Arrays;

public final class RotationRandom {
    final long[] randomState;

    public RotationRandom() {
        this(System.nanoTime() ^ System.currentTimeMillis());
    }

    public RotationRandom(long timestamp) {
        this.randomState = new long[4];
        long seedValue = timestamp;

        for (int i = 0; i < 4; i++) {
            seedValue += -7046029254386353131L;
            long mixedSeed = (seedValue ^ seedValue >>> 30) * -4658895280553007687L;
            mixedSeed = (mixedSeed ^ mixedSeed >>> 27) * -7723592293110705685L;
            this.randomState[i] = mixedSeed ^ mixedSeed >>> 31;
        }
    }

    RotationRandom(long[] randomState) {
        this.randomState = randomState;
    }

    public RotationRandom copy() {
        return new RotationRandom(Arrays.copyOf(this.randomState, 4));
    }

    public long nextLong() {
        long rotateLeft =
                Long.rotateLeft(this.randomState[0] + this.randomState[3], 23)
                        + this.randomState[0];
        long timestamp = this.randomState[1] << 17;
        this.randomState[2] = this.randomState[2] ^ this.randomState[0];
        this.randomState[3] = this.randomState[3] ^ this.randomState[1];
        this.randomState[1] = this.randomState[1] ^ this.randomState[2];
        this.randomState[0] = this.randomState[0] ^ this.randomState[3];
        this.randomState[2] = this.randomState[2] ^ timestamp;
        this.randomState[3] = Long.rotateLeft(this.randomState[3], 45);
        return rotateLeft;
    }

    public double nextDouble() {
        return (this.nextLong() >>> 11) * 1.1102230246251565E-16;
    }

    public double sampleDouble(double distance, double maximum) {
        return distance + (maximum - distance) * this.nextDouble();
    }

    public float sampleFloat(float amount, float maximum) {
        return (float) this.sampleDouble(amount, maximum);
    }
}
