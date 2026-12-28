package dev.workutadlc.module.impl.killaura;

import dev.workutadlc.module.impl.killaura.DuelTraining.Observation;

/** Stateful rollout shared by the editor and live Neuro. The physical camera is never changed here. */
final class DuelPilot {
    private final DuelModel.Cursor cursor=new DuelModel.Cursor();
    private Observation last;
    private float lastYaw,lastPitch;
    private int hitAge=60;
    private boolean ready;

    void reset() {
        cursor.reset();
        last=null;
        lastYaw=lastPitch=0;
        hitAge=60;
        ready=false;
    }
    boolean ready() { return ready; }
    void swing() { hitAge=0; }

    Rotation step(DuelModel model,Observation now,float sensitivityStep) {
        var frame=now.frame(last==null ? now:last,lastYaw,lastPitch,hitAge,0,0,last==null);
        var turn=cursor.predict(model,frame);
        Rotation current=now.camera();
        float grid=Math.max(.001f,sensitivityStep);
        lastYaw=Math.clamp(Math.round(turn.yaw()/grid)*grid,-180,180);
        lastPitch=Math.clamp(current.pitch()+Math.round(turn.pitch()/grid)*grid,-90,90)-current.pitch();
        ready=last!=null && Math.hypot(lastYaw,lastPitch)<=12;
        last=now;
        hitAge=Math.min(60,hitAge+1);
        return new Rotation(current.yaw()+lastYaw,current.pitch()+lastPitch);
    }
}
