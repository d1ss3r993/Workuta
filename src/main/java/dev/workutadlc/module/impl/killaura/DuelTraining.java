package dev.workutadlc.module.impl.killaura;

import dev.workutadlc.module.impl.killaura.DuelModel.Frame;
import java.io.*;
import java.nio.file.*;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.concurrent.*;
import java.util.zip.*;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Client-thread owned. The worker receives immutable snapshots, never entities or account data. */
public final class DuelTraining {
    public enum Status { OFF, ARMED, PAUSED, MENU, FOOD, WAIT, CONFIRM, ACTIVE, FREECAM, AUTO_POTION, FULL }
    public static final int LIMIT=48000;
    private static final int MAGIC=0x57445231;
    private static final ExecutorService WORKER=Executors.newSingleThreadExecutor(r->{
        Thread t=new Thread(r,"Workuta-duel-training");
        t.setDaemon(true);
        return t;
    });
    public static final int MIN_MOVING=10;
    private final Path directory;
    public final NeuroLibrary library;
    private final int[] initialSize=new int[2];
    private final Track[] tracks;
    private final ArrayDeque<Pending> buffer=new ArrayDeque<>();
    private record Pending(Frame frame,boolean mace) {}
    private boolean teaching,paused,cut=true,mace;
    private int opponent=-1,combat,hitAge=60;
    private Observation previous;
    private float lastYaw,lastPitch;
    private Status status=Status.OFF;
    private int pending=-1;

    public DuelTraining() { this(null); }
    DuelTraining(Path folder) {
        directory=folder;
        library=new NeuroLibrary(this::directory,WORKER);
        tracks=new Track[]{new Track(false),new Track(true)};
    }

    public Track track(boolean heavy) { return tracks[heavy?1:0]; }
    private Path directory() {
        return directory!=null ? directory : FabricLoader.getInstance().getConfigDir().resolve("workuta-duels");
    }
    public DuelModel active(boolean heavy) {
        return library.selected()==NeuroLibrary.CURRENT ? track(heavy).active() : library.model(heavy);
    }
    public boolean busy() { return library.busy() || tracks[0].busy() || tracks[1].busy(); }
    public boolean hasModel() { return tracks[0].model!=null || tracks[1].model!=null; }
    public void fitRecording(boolean heavy) {
        if (busy() || teaching || !track(heavy).canFit()) return;
        track(heavy).fit(true);
        library.select(NeuroLibrary.CURRENT);
    }
    public void saveSlot(int index) {
        if (!busy() && !teaching) library.save(index,active(false),active(true));
    }
    public void useCurrent() {
        if (busy() || teaching || !hasModel()) return;
        for (Track t:tracks) if (t.model!=null && !t.enabled) t.enable(true);
        library.select(NeuroLibrary.CURRENT);
    }
    public boolean teaching() { return teaching; }
    public boolean paused() { return paused; }
    public boolean mace() { return mace; }
    public Status status() { return status; }

    public void start() {
        if (teaching || busy()) return;
        for (int i=0;i<2;i++) initialSize[i]=tracks[i].size();
        teaching=true;
        paused=false;
        interrupt(Status.ARMED);
    }

    public void pause(boolean pause) {
        if (!teaching) return;
        paused=pause;
        interrupt(pause ? Status.PAUSED : Status.ARMED);
        if (pause) save();
    }

    public void finish() {
        if (!teaching) return;
        teaching=paused=false;
        interrupt(Status.OFF);
        save();
        boolean changed=false;
        for(int i=0;i<2;i++) {
            Track track=tracks[i];
            if (track.size()>initialSize[i] && track.canFit()) {
                track.fit(true);
                changed=true;
            }
        }
        if (changed) library.select(NeuroLibrary.CURRENT);
    }

    public void interrupt(Status reason) {
        buffer.clear();
        older=previous=null;
        cut=true;
        opponent=pending=-1;
        lastYaw=lastPitch=0;
        combat=0;
        hitAge=60;
        status=!teaching ? Status.OFF : paused ? Status.PAUSED : reason;
    }

    public void attacked(int id) {
        if (teaching && !paused) pending=id;
    }
    public int preferred() { return pending>=0 ? pending : (combat>0 || hitAge<=10) ? opponent : -1; }

    public record Observation(Rotation camera,Rotation aim,float range,float vertical,float strength) {
        public static Observation of(Rotation camera,Vec3 eye,AABB box,double velocity,float strength) {
            Vec3 center=box.getCenter();
            var focus=new Vec3(center.x,box.minY+.63*box.getYsize(),center.z);
            return new Observation(camera,Rotation.between(eye,focus),(float)Math.sqrt(box.distanceToSqr(eye)),
                    (float)velocity,strength);
        }
        Frame frame(Observation old,float lastYaw,float lastPitch,int sinceHit,float yaw,float pitch,boolean cut) {
            return new Frame(Mth.wrapDegrees(aim.yaw()-camera.yaw()),aim.pitch()-camera.pitch(),
                    Mth.wrapDegrees(aim.yaw()-old.aim.yaw()),aim.pitch()-old.aim.pitch(),lastYaw,lastPitch,
                    range,vertical,strength,sinceHit,yaw,pitch,cut);
        }
    }

    // A short uncommitted lead-in catches acquisition. A mere nearby avatar never starts a recording.
    public void observe(int id,boolean heavy,boolean hurt,Observation current) {
        if (!teaching || paused) return;
        if (track(heavy).loading) {
            interrupt(Status.ARMED);
            return;
        }
        boolean swing=pending==id;
        pending=-1;
        if (id!=opponent) {
            interrupt(Status.WAIT);
            opponent=id;
        }
        if (heavy!=mace) {
            previous=null;
            lastYaw=lastPitch=0;
            cut=true;
            mace=heavy;
        }
        hitAge=swing ? 0 : Math.min(60,hitAge+1);
        if (hurt && hitAge<=10) combat=35;
        else if (combat>0) combat--;
        if (previous!=null) {
            float yaw=Mth.wrapDegrees(current.camera.yaw()-previous.camera.yaw());
            float pitch=current.camera.pitch()-previous.camera.pitch();
            Frame f=previous.frame(older==null ? previous : older,lastYaw,lastPitch,previousAge,yaw,pitch,cut);
            buffer.addLast(new Pending(f,mace));
            if (buffer.size()>32) {
                buffer.removeFirst();
                var head=buffer.removeFirst();
                Frame h=head.frame;
                if (!h.cut()) h=new Frame(h.yawError(),h.pitchError(),h.targetYaw(),h.targetPitch(),h.lastYaw(),
                        h.lastPitch(),h.range(),h.vertical(),h.strength(),h.sinceHit(),h.yaw(),h.pitch(),true);
                buffer.addFirst(new Pending(h,head.mace));
            }
            cut=false;
            lastYaw=yaw;
            lastPitch=pitch;
        }
        older=previous;
        previous=current;
        previousAge=hitAge;
        if (combat==0) {
            status=hitAge<=10 ? Status.CONFIRM : Status.WAIT;
            return;
        }
        while (!buffer.isEmpty()) {
            Pending entry=buffer.removeFirst();
            track(entry.mace).append(entry.frame);
        }
        status=track(mace).size()>=LIMIT ? Status.FULL : Status.ACTIVE;
    }
    private int previousAge;
    private Observation older;

    public void open() { for (Track t:tracks) t.open(); library.open(); }
    public void poll() { for (Track t:tracks) t.poll(); library.poll(); }
    public void save() { for (Track t:tracks) t.flush(); }
    public void close() {
        if (teaching) finish();
        save();
        library.close();
        for (Track t:tracks) {
            // Complete a fit requested just before closing, then persist the selected generation.
            if (t.future!=null) {
                t.future.handle((v,ex)->null).join();
                t.poll();
            }
            if (t.write!=null) t.write.join();
        }
    }

    public final class Track {
        private final boolean heavy;
        private final ArrayList<Frame> samples=new ArrayList<>();
        private DuelModel model;
        private boolean enabled,dirty,opened,loading;
        private volatile boolean failed;
        private CompletableFuture<Result> future;
        private CompletableFuture<Void> write;
        private int rests,flicks,trainedMoving;
        private Track(boolean heavy) { this.heavy=heavy; }
        public int size() { return samples.size(); }
        public int rests() { return rests; }
        public int flicks() { return flicks; }
        public boolean busy() { return future!=null; }
        public boolean writing() { return write!=null && !write.isDone(); }
        public boolean canFit() {
            return !busy() && size()>=DuelModel.MIN_SAMPLES && size()-rests-trainedMoving>=MIN_MOVING;
        }
        public boolean loading() { return loading; }
        public boolean failed() { return failed; }
        public DuelModel model() { return model; }
        public DuelModel active() { return enabled ? model : null; }
        public void enable(boolean value) {
            enabled=value && model!=null;
            dirty=true;
            flush();
        }
        private Path path() {
            return directory().resolve(heavy ? "mace.bin.gz" : "standard.bin.gz");
        }
        private void add(Frame f) {
            samples.add(f);
            if (Math.abs(f.yaw())<.05f && Math.abs(f.pitch())<.05f) rests++;
            if (Math.hypot(f.yaw(),f.pitch())>=14) flicks++;
        }
        private void append(Frame f) {
            if (loading || size()>=LIMIT) return;
            add(f);
            dirty=true;
            if (size()%600==0 || size()==LIMIT) flush();
        }
        public void clear() {
            if (busy()) return;
            interrupt(Status.WAIT);
            model=null;
            enabled=false;
            samples.clear();
            initialSize[heavy?1:0]=0;
            rests=flicks=trainedMoving=0;
            dirty=true;
            flush();
        }
        public void train() { fit(false); }
        private void fit(boolean activate) {
            if (!canFit()) return;
            Frame[] data=samples.toArray(Frame[]::new);
            flush();
            future=CompletableFuture.supplyAsync(()->new Result(null,new DuelModel(data),activate),WORKER);
        }
        private void open() {
            if (opened) return;
            opened=loading=true;
            Path file=path();
            future=CompletableFuture.supplyAsync(()->read(file),WORKER);
        }
        private void poll() {
            if (future==null || !future.isDone()) return;
            try {
                Result result=future.join();
                if (loading) {
                    for (Frame f:result.frames) add(f);
                    enabled=result.enabled;
                } else if (result.enabled) enabled=true;
                model=result.model;
                trainedMoving=0;
                for (int i=0;model!=null && i<model.size();i++) {
                    Frame frame=samples.get(i);
                    if (Math.abs(frame.yaw())>=.05f || Math.abs(frame.pitch())>=.05f) trainedMoving++;
                }
                if (!loading) {
                    dirty=true;
                    flush();
                }
            } catch (CompletionException ex) {
                failed=true;
                System.getLogger("Workuta").log(System.Logger.Level.WARNING,"Could not load or train rotation data",ex);
            } finally {
                loading=false;
                future=null;
            }
        }
        private void flush() {
            if (!dirty || loading) return;
            dirty=false;
            Path file=path();
            Frame[] data=samples.toArray(Frame[]::new);
            int trained=model==null ? 0 : model.size();
            boolean selected=enabled;
            write=CompletableFuture.runAsync(()->{
                try {
                    store(file,data,trained,selected);
                    failed=false;
                } catch (IOException ex) {
                    failed=true;
                    System.getLogger("Workuta").log(System.Logger.Level.WARNING,"Could not save rotation data",ex);
                }
            },WORKER);
        }
    }

    private record Result(Frame[] frames,DuelModel model,boolean enabled) {}
    private static Result read(Path file) {
        if (!Files.exists(file)) return new Result(new Frame[0],null,false);
        try (var in=new DataInputStream(new BufferedInputStream(new GZIPInputStream(Files.newInputStream(file))))) {
            if (in.readInt()!=MAGIC) throw new IOException("Unknown recording format");
            int n=in.readInt(),trained=in.readInt();
            boolean active=in.readBoolean();
            if (n<0 || n>LIMIT || trained<0 || trained>n || (trained>0 && trained<DuelModel.MIN_SAMPLES))
                throw new IOException("Invalid recording size");
            Frame[] frames=readFrames(in,n);
            if (in.read()!=-1) throw new IOException("Trailing recording data");
            DuelModel model=trained==0 ? null : new DuelModel(java.util.Arrays.copyOf(frames,trained));
            return new Result(frames,model,active && model!=null);
        } catch (IOException ex) { throw new UncheckedIOException(ex); }
    }

    static Frame[] readFrames(DataInputStream in,int count) throws IOException {
        if (count<0 || count>LIMIT) throw new IOException("Invalid frame count");
        Frame[] frames=new Frame[count];
        for (int i=0;i<count;i++) {
            frames[i]=new Frame(number(in),number(in),number(in),number(in),number(in),number(in),
                    number(in),number(in),number(in),number(in),number(in),number(in),in.readBoolean());
        }
        return frames;
    }

    static void writeFrames(DataOutputStream out,Frame[] data) throws IOException {
        for (Frame f:data) {
            out.writeFloat(f.yawError()); out.writeFloat(f.pitchError());
            out.writeFloat(f.targetYaw()); out.writeFloat(f.targetPitch());
            out.writeFloat(f.lastYaw()); out.writeFloat(f.lastPitch());
            out.writeFloat(f.range()); out.writeFloat(f.vertical());
            out.writeFloat(f.strength()); out.writeFloat(f.sinceHit());
            out.writeFloat(f.yaw()); out.writeFloat(f.pitch());
            out.writeBoolean(f.cut());
        }
    }

    private static float number(DataInputStream in) throws IOException {
        float f=in.readFloat();
        if (!Float.isFinite(f) || Math.abs(f)>360) throw new IOException("Invalid rotation");
        return f;
    }

    private static void store(Path file,Frame[] data,int trained,boolean active) throws IOException {
        if (data.length==0) { Files.deleteIfExists(file); return; }
        Files.createDirectories(file.getParent());
        Path temp=Files.createTempFile(file.getParent(),"capture-",".tmp");
        try {
            try (var out=new DataOutputStream(new BufferedOutputStream(new GZIPOutputStream(Files.newOutputStream(temp))))) {
                out.writeInt(MAGIC);
                out.writeInt(data.length);
                out.writeInt(trained);
                out.writeBoolean(active);
                writeFrames(out,data);
            }
            try { Files.move(temp,file,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING); }
            catch (AtomicMoveNotSupportedException ex) { Files.move(temp,file,StandardCopyOption.REPLACE_EXISTING); }
        } finally { Files.deleteIfExists(temp); }
    }
}
