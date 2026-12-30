package dev.workutadlc.module.impl.killaura;

import dev.workutadlc.module.impl.killaura.DuelModel.Frame;
import java.io.*;
import java.nio.file.*;
import java.util.concurrent.*;
import java.util.function.Supplier;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/**
 * Local-only snapshots. A slot owns the exact training generations for both weapons.
 * Rebuilding from the deterministic training set keeps the file independent of JVM serialization.
 * Only the selected slot needs a live network and search index.
 */
public final class NeuroLibrary {
    public static final int SIZE=3, AUTO=-2, CURRENT=-1;
    private static final int MAGIC=0x574e5231;
    private record Slot(String name, Frame[] standard, Frame[] mace) {
        Frame[] frames(boolean heavy) { return heavy ? mace : standard; }
        DuelModel fit(boolean heavy) {
            var data=frames(heavy);
            return data.length==0 ? null : new DuelModel(data);
        }
    }
    private record State(Slot[] slots,int selected,DuelModel standard,DuelModel mace) {
        static State select(Slot[] slots,int index) {
            if (index<0) return new State(slots,index,null,null);
            var slot=slots[index];
            return new State(slots,index,slot.fit(false),slot.fit(true));
        }
    }

    private final Supplier<Path> directory;
    private final Executor worker;
    private State state=new State(new Slot[SIZE],CURRENT,null,null);
    private CompletableFuture<State> pending;
    private boolean opened,loading,failed,unreadable;

    NeuroLibrary(Supplier<Path> directory,Executor worker) {
        this.directory=directory;
        this.worker=worker;
    }

    public boolean busy() { return pending!=null; }
    public boolean failed() { return failed; }
    public int selected() { return state.selected; }
    public boolean filled(int index) { return state.slots[index]!=null; }
    public String name(int index) { return filled(index) ? state.slots[index].name : ""; }
    public int size(int index,boolean heavy) { return filled(index) ? state.slots[index].frames(heavy).length : 0; }
    DuelModel model(boolean heavy) { return heavy ? state.mace : state.standard; }

    void open() {
        if (opened) return;
        opened=loading=true;
        submit(null);
    }

    public void select(int index) {
        if (busy() || index==selected() || index<AUTO || index>=SIZE || (index>=0 && !filled(index))) return;
        var slots=state.slots;
        if (unreadable) {
            // Still allow use of the working recordings without overwriting a damaged archive.
            state=State.select(slots,index);
            return;
        }
        submit(()->State.select(slots,index));
    }

    public void save(int index,DuelModel standard,DuelModel mace) {
        if (busy() || unreadable) return;
        Slot[] slots=state.slots.clone();
        slots[index]=new Slot(name(index),snapshot(standard),snapshot(mace));
        int selected=selected();
        var next=selected==index ? new State(slots,index,standard,mace)
                : new State(slots,selected,state.standard,state.mace);
        submit(()->next);
    }

    private static Frame[] snapshot(DuelModel model) {
        return model==null ? new Frame[0] : model.snapshot();
    }

    public void rename(int index,String name) {
        if (busy() || unreadable || !filled(index)) return;
        String label=RotationPresets.label(name).strip();
        if (label.equals(name(index))) return;
        Slot[] slots=state.slots.clone();
        Slot previous=slots[index];
        slots[index]=new Slot(label,previous.standard,previous.mace);
        var next=new State(slots,selected(),state.standard,state.mace);
        submit(()->next);
    }

    public void clear(int index) {
        if (busy() || unreadable || !filled(index)) return;
        Slot[] slots=state.slots.clone();
        slots[index]=null;
        var next=selected()==index ? State.select(slots,AUTO) : new State(slots,selected(),state.standard,state.mace);
        submit(()->next);
    }

    private void submit(Supplier<State> change) {
        Path path=directory.get().resolve("rotations.bin.gz");
        pending=CompletableFuture.supplyAsync(()->{
            try {
                if (change==null) return read(path);
                State next=change.get();
                store(path,next);
                return next;
            } catch (IOException ex) { throw new UncheckedIOException(ex); }
        },worker);
    }

    void poll() {
        if (pending==null || !pending.isDone()) return;
        try {
            state=pending.join();
            failed=false;
        } catch (CompletionException ex) {
            failed=true;
            unreadable=loading;
            System.getLogger("Workuta").log(System.Logger.Level.WARNING,"Could not update Neuro rotations",ex);
        } finally {
            pending=null;
            loading=false;
        }
    }

    void close() {
        if (pending!=null) {
            pending.handle((value,ex)->null).join();
            poll();
        }
    }

    private static Frame[] readTrack(DataInputStream in) throws IOException {
        int count=in.readInt();
        if (count!=0 && count<DuelModel.MIN_SAMPLES) throw new IOException("Incomplete Neuro model");
        return DuelTraining.readFrames(in,count);
    }

    private static State read(Path path) throws IOException {
        Slot[] slots=new Slot[SIZE];
        if (Files.notExists(path)) return State.select(slots,CURRENT);
        try (var in=new DataInputStream(new BufferedInputStream(new GZIPInputStream(Files.newInputStream(path))))) {
            if (in.readInt()!=MAGIC) throw new IOException("Unknown rotation archive");
            int selected=in.readByte();
            for (int i=0;i<SIZE;i++) {
                if (in.readBoolean()) slots[i]=new Slot(RotationPresets.label(in.readUTF()),readTrack(in),readTrack(in));
            }
            if (in.read()!=-1 || selected<AUTO || selected>=SIZE || (selected>=0 && slots[selected]==null))
                throw new IOException("Invalid rotation archive");
            return State.select(slots,selected);
        }
    }

    private static void store(Path file,State state) throws IOException {
        Files.createDirectories(file.getParent());
        Path temp=Files.createTempFile(file.getParent(),"rotations-",".tmp");
        try {
            try (var out=new DataOutputStream(new BufferedOutputStream(new GZIPOutputStream(Files.newOutputStream(temp))))) {
                out.writeInt(MAGIC);
                out.writeByte(state.selected);
                for (Slot slot:state.slots) {
                    out.writeBoolean(slot!=null);
                    if (slot==null) continue;
                    out.writeUTF(slot.name);
                    out.writeInt(slot.standard.length);
                    DuelTraining.writeFrames(out,slot.standard);
                    out.writeInt(slot.mace.length);
                    DuelTraining.writeFrames(out,slot.mace);
                }
            }
            try { Files.move(temp,file,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING); }
            catch (AtomicMoveNotSupportedException ex) { Files.move(temp,file,StandardCopyOption.REPLACE_EXISTING); }
        } finally { Files.deleteIfExists(temp); }
    }
}
