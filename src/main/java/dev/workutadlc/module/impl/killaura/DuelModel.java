package dev.workutadlc.module.impl.killaura;

import java.util.Random;
import net.minecraft.util.Mth;

/** Two-axis regression with a short motion-matching memory. All inference state belongs to a Cursor. */
public final class DuelModel {
    public static final int MIN_SAMPLES=120;
    static final int INPUTS=10;
    private static final int HIDDEN=18;
    public record Frame(float yawError,float pitchError,float targetYaw,float targetPitch,
                        float lastYaw,float lastPitch,float range,float vertical,float strength,float sinceHit,
                        float yaw,float pitch,boolean cut) {
        float[] features() {
            return new float[]{scale(yawError,20),scale(pitchError,12),scale(targetYaw,8),scale(targetPitch,6),
                    scale(lastYaw,14),scale(lastPitch,9),scale(range-3,3),scale(vertical,1.2f),
                    strength-.5f,Math.min(1,sinceHit/12f)};
        }
        private static float scale(float x,float unit) { return Math.clamp(x/unit,-4,4); }
    }

    public record Turn(float yaw,float pitch) {}
    private final float[][] hidden=new float[HIDDEN][INPUTS+1];
    private final float[][] output=new float[2][HIDDEN+1];
    private final Frame[] memory;
    private final float[][] vectors;
    private final int trainSize;
    private final Turn[] validation;
    private final float error;
    final float yawLimit,pitchLimit;

    DuelModel(Frame[] samples) {
        if (samples.length<MIN_SAMPLES) throw new IllegalArgumentException("Not enough frames");
        memory=samples.clone();
        vectors=new float[samples.length][];
        for (int i=0;i<samples.length;i++) vectors[i]=memory[i].features();
        // Chronological split. Neither the network nor the motion search sees validation turns.
        trainSize=samples.length*9/10;
        yawLimit=pace(true,10,55);
        pitchLimit=pace(false,4,25);
        Random rng=new Random(56321);
        for (float[] weights:hidden) for (int j=0;j<weights.length;j++) weights[j]=rng.nextFloat(-.3f,.3f);
        float[] layer=new float[HIDDEN];
        for (int epoch=0;epoch<14;epoch++) {
            float rate=.014f/(1+.15f*epoch);
            for (int n=0;n<Math.max(450,trainSize);n++) {
                int row=rng.nextInt(trainSize);
                float[] x=vectors[row];
                Frame f=memory[row];
                forward(x,layer);
                float dy=Math.clamp(f.yaw()/16-dot(output[0],layer),-1,1);
                float dp=Math.clamp(f.pitch()/10-dot(output[1],layer),-1,1);
                for (int j=0;j<HIDDEN;j++) {
                    float grad=(dy*output[0][j]+dp*output[1][j])*(1-layer[j]*layer[j]);
                    update(hidden[j],x,rate*grad);
                }
                update(output[0],layer,rate*dy);
                update(output[1],layer,rate*dp);
            }
        }
        validation=new Turn[Math.min(128,samples.length-trainSize)];
        var cursor=new Cursor();
        double total=0;
        for (int i=0;i<validation.length;i++) {
            Frame f=actual(i);
            if (f.cut()) cursor.reset();
            Turn p=cursor.predict(this,f);
            validation[i]=p;
            total+=Math.hypot(p.yaw-f.yaw,p.pitch-f.pitch);
        }
        error=(float)(total/validation.length);
    }

    // A few extreme turns should not set the speed for an entire recording.
    private float pace(boolean yaw,float min,float max) {
        float[] moving=new float[trainSize];
        int n=0;
        for (int i=0;i<trainSize;i++) {
            float speed=Math.abs(yaw ? memory[i].yaw() : memory[i].pitch());
            if (speed>.05f) moving[n++]=speed;
        }
        if (n==0) return min;
        java.util.Arrays.sort(moving,0,n);
        return Math.clamp(moving[(n-1)*95/100]*1.4f,min,max);
    }

    Frame[] snapshot() { return memory.clone(); }
    public int size() { return memory.length; }
    public int previewSize() { return validation.length; }
    public Frame actual(int i) { return memory[trainSize+i]; }
    public Turn predicted(int i) { return validation[i]; }
    public float error() { return error; }

    private static void update(float[] w,float[] x,float delta) {
        for (int i=0;i<x.length;i++) w[i]+=delta*x[i];
        w[x.length]+=delta;
    }

    private static float dot(float[] weights,float[] input) {
        float sum=weights[input.length];
        for (int j=0;j<input.length;j++) sum+=input[j]*weights[j];
        return sum;
    }

    private void forward(float[] x,float[] layer) {
        for (int j=0;j<HIDDEN;j++) layer[j]=(float)Math.tanh(dot(hidden[j],x));
    }

    public static final class Cursor {
        private final float[] layer=new float[HIDDEN];
        private int previous=-1;
        private DuelModel owner;
        private float confidence;
        float confidence() { return confidence; }

        public void reset() { previous=-1; owner=null; }

        public Turn predict(DuelModel model, Frame context) {
            if (owner!=model || context.cut) {
                previous=-1;
                owner=model;
            }
            float[] x=context.features();
            model.forward(x,layer);
            float y=dot(model.output[0],layer)*16, p=dot(model.output[1],layer)*10;
            int best=0;
            float cost=Float.POSITIVE_INFINITY;
            for (int i=0;i<model.trainSize;i++) {
                float[] v=model.vectors[i];
                boolean continuation=previous>=0 && i==previous+1 && !model.memory[i].cut;
                float d=0;
                for (int j=0;j<INPUTS;j++) {
                    float e=x[j]-v[j];
                    d+=e*e;
                    if (d>cost && !continuation) break;
                }
                if (continuation) d=Math.max(0,d*.42f-.045f);
                if (d<cost || (continuation && d==cost)) { cost=d; best=i; }
            }
            previous=best;
            Frame sample=model.memory[best];
            // Keep exact pauses and short flick sequences when the situation matches.
            float blend=1/(1+cost*1.65f);
            confidence=blend;
            float yaw=Mth.lerp(blend,y,sample.yaw), pitch=Mth.lerp(blend,p,sample.pitch);
            if (cost<.06f) return new Turn(sample.yaw,sample.pitch);
            // Outside the training distribution, steer gently back toward the observed target.
            float fallback=Math.clamp((cost-1.2f)*.26f,0,.8f);
            return new Turn(Mth.lerp(fallback,yaw,context.yawError*.35f),
                    Mth.lerp(fallback,pitch,context.pitchError*.28f));
        }
    }
}
