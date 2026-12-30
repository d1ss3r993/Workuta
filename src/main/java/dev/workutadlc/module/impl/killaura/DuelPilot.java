package dev.workutadlc.module.impl.killaura;

import dev.workutadlc.module.impl.killaura.DuelTraining.Observation;

/** Stateful rollout shared by the editor and live Neuro. The physical camera is never changed here. */
final class DuelPilot {
    private final DuelModel.Cursor cursor=new DuelModel.Cursor();
    private Observation last;
    private float lastYaw,lastPitch;
    private int hitAge=60;
    private boolean ready;
    private int stalled;

    void reset() {
        cursor.reset();
        last=null;
        lastYaw=lastPitch=0;
        hitAge=60;
        ready=false;
        stalled=0;
    }
    boolean ready() { return ready; }
    void swing() { hitAge=0; }

    private static float axis(float predicted,float error,float confidence,float cap,float grid) {
        if (Math.abs(error)<=grid*.5f) return 0;
        float fallback=error*.36f;
        if (!Float.isFinite(predicted) || predicted*error<0) predicted=fallback;
        float speed=fallback+(predicted-fallback)*confidence;
        // Settle inside one mouse step instead of oscillating around the target.
        float limit=Math.min(cap,Math.abs(error)+grid*.5f);
        return AngleStep.quantize(speed,confidence>.85f ? 0 : error,grid,limit);
    }

    Rotation step(DuelModel model,Observation now,float sensitivityStep) {
        var frame=now.frame(last==null ? now:last,lastYaw,lastPitch,hitAge,0,0,last==null);
        var turn=cursor.predict(model,frame);
        Rotation current=now.camera();
        float grid=Float.isFinite(sensitivityStep) && sensitivityStep>0 ? sensitivityStep : .001f;
        float error=(float)Math.hypot(frame.yawError(),frame.pitchError());
        boolean idle=Math.hypot(turn.yaw(),turn.pitch())<grid*.5f;
        stalled=idle && error>Math.max(grid,1) ? stalled+1 : 0;
        // Preserve learned pauses in familiar situations. Back off on weak matches or a stalled trace.
        float trust=cursor.confidence()/(1+model.error()/8);
        if (stalled>2) trust*=.25f;
        lastYaw=axis(turn.yaw(),frame.yawError(),trust,model.yawLimit,grid);
        lastPitch=axis(turn.pitch(),frame.pitchError(),trust,model.pitchLimit,grid);
        lastPitch=Math.clamp(current.pitch()+lastPitch,-90,90)-current.pitch();
        ready=last!=null && Math.hypot(lastYaw,lastPitch)<=12;
        last=now;
        hitAge=Math.min(60,hitAge+1);
        return new Rotation(current.yaw()+lastYaw,current.pitch()+lastPitch);
    }
}
