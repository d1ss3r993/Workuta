package dev.workutadlc.neuro;

import com.google.gson.Gson;
import java.io.IOException;
import java.nio.file.*;
import java.time.Instant;
import java.util.*;

record NeuroModel(int version, String date, int frames, double exactError, double stableError,
                  int microSteps, int speedChanges, List<Sample> samples) {
    static final Gson JSON = new Gson();
    enum Scene { OPEN, SLAB, STAIRS, WALL, MOVING, DISTANCE, ANGLES }
    record Tape(String name, String date, Scene[] scenarios, String conditions, List<Frame> frames) {}
    record Frame(int tick, double[] player, double[] target, double[] direction, double distance,
                 double yaw, double pitch, double[] velocity, boolean obstacle, Scene scene, boolean hit, Double relativeHeight) {
        Frame {
            if (relativeHeight==null) relativeHeight=target[1]-player[1];
        }
        double[] features() {
            double x = direction[0], y = direction[1], z = direction[2];
            double dy = wrap(Math.toDegrees(Math.atan2(-x, z)) - yaw);
            double dp = Math.toDegrees(Math.atan2(-y, Math.hypot(x,z))) - pitch;
            return new double[]{dy/20, dp/15, x*.15, y*.15, z*.15, distance*.1,
                    Math.sin(Math.toRadians(yaw))*.1, Math.cos(Math.toRadians(yaw))*.1, pitch/180,
                    velocity[0], velocity[1], velocity[2], obstacle ? .35 : 0, scene.ordinal(), relativeHeight*.45};
        }
    }
    record Sample(double[] input, double[] exact, double[] stable, boolean strike) {}

    static double wrap(double angle) {
        return angle - 360 * Math.floor((angle + 180)/360);
    }

    // Weighted nearest-neighbour regression. The last feature is categorical.
    double[] predict(double[] input, boolean stable) {
        Sample[] best = new Sample[6];
        double[] distances = new double[best.length];
        Arrays.fill(distances, Double.POSITIVE_INFINITY);
        for (Sample s : samples) {
            double d = input[13] == s.input[13] ? 0 : .12;
            if (s.input.length>14) {
                double height=input[14]-s.input[14];
                d+=height*height;
            }
            for (int j=0; j<13 && d<distances[5]; j++) {
                double delta = input[j]-s.input[j];
                d += delta*delta;
            }
            if (d >= distances[5]) continue;
            int k=5;
            while (k>0 && d<distances[k-1]) {
                distances[k]=distances[k-1];
                best[k]=best[k-1];
                k--;
            }
            distances[k]=d;
            best[k]=s;
        }
        double[] out = new double[2];
        double total=0;
        for (int i=0; i<best.length && best[i]!=null; i++) {
            double weight = 1/(.00001+distances[i]);
            // Give the final correction before contact more weight near the target.
            if (best[i].strike && Math.hypot(input[0],input[1])<.4) weight*=2;
            double[] step = stable ? best[i].stable : best[i].exact;
            for (int a=0; a<2; a++) out[a]+=step[a]*weight;
            total+=weight;
        }
        for (int a=0; a<2; a++) out[a]/=total;
        return out;
    }

    private static void check(double[] v, int size) {
        if (v==null || v.length!=size) throw new IllegalArgumentException("Размер данных");
        for (double x:v) if (!Double.isFinite(x) || Math.abs(x)>1e8)
            throw new IllegalArgumentException("Некорректное число");
    }

    private static void prepare(Tape tape, List<Sample> train, List<List<Sample>> validation) {
        for (Frame f:tape.frames) {
            check(f.direction,3);
            check(f.features(),15);
        }
        // Split contiguous runs separately so each scenario contributes unseen ticks.
        for (int start=0, end; start<tape.frames.size(); start=end) {
            end=start+1;
            while (end<tape.frames.size() && tape.frames.get(end).scene==tape.frames.get(start).scene) end++;
            // Hold out the middle, keeping the approach and the final strike in training.
            int length=end-start;
            int split=start+length*2/5;
            int resume=length<8 ? start : split+Math.max(3,length/5);
            if (length<8) split=start;
            List<Sample> hold = new ArrayList<>();
            validation.add(hold);
            double[] previous = new double[2];
            for (int i=start; i+1<end; i++) {
                if (i==split-1 || i==resume-1 || tape.frames.get(i).hit) continue;
                if (i==split || i==resume) Arrays.fill(previous,0);
                Frame f=tape.frames.get(i), next=tape.frames.get(i+1);
                double[] in=f.features();
                double[] raw={wrap(next.yaw-f.yaw), next.pitch-f.pitch};
                double[] smooth=new double[2];
                for (int a=0; a<2; a++) {
                    double error=in[a]*(a==0 ? 20 : 15);
                    double limit=a==0 ? 26 : 16;
                    double guided=limit*Math.tanh(error*.23/limit);
                    double filtered=.36*previous[a]+.64*raw[a];
                    double detail=Math.clamp(raw[a]-filtered,-.25,.25);
                    smooth[a]=.55*guided+.45*limit*Math.tanh(filtered/limit)+.3*detail;
                    previous[a]=filtered;
                }
                Sample s=new Sample(in,raw,smooth,next.hit);
                if (i<split || i>=resume) train.add(s);
                else hold.add(s);
            }
        }
    }

    static boolean validName(String name) {
        return !name.isBlank() && name.length()<=100 && !name.endsWith(".")
                && !name.matches("(?i)(CON|PRN|AUX|NUL|COM[1-9]|LPT[1-9])(\\..*)?")
                && name.chars().noneMatch(c-> c<32 || "<>:\"/\\\\|?*".indexOf(c)>=0);
    }

    static NeuroModel train(Path root) throws IOException { return train(root,null); }

    static NeuroModel train(Path root,String name) throws IOException {
        return train(root,name,new ArrayList<>());
    }

    static void saveTape(Path file,Tape tape) throws IOException {
        if (tape.frames.isEmpty()) throw new IOException("Нет кадров для сохранения");
        Path temp=Files.createTempFile(file.getParent(),"recording-", ".tmp");
        try {
            try (var writer=Files.newBufferedWriter(temp)) { JSON.toJson(tape,writer); }
            Files.move(temp,file);
        } finally { Files.deleteIfExists(temp); }
    }

    static NeuroModel train(Path root,String name,List<String> skipped) throws IOException {
        List<Sample> all=new ArrayList<>();
        List<List<Sample>> validation=new ArrayList<>();
        try (var files=Files.list(root)) {
            List<Path> available=files.filter(Files::isRegularFile)
                    .filter(p->p.getFileName().toString().endsWith(".fcfg")).sorted().toList();
            List<Path> selected=available.stream().filter(p->name==null ||
                    p.getFileName().toString().equalsIgnoreCase(name+".fcfg")).toList();
            if (selected.isEmpty()) {
                String choices=String.join(", ",available.stream().map(p->p.getFileName().toString())
                        .map(n->n.substring(0,n.length()-5)).toList());
                throw new IOException(choices.isEmpty() ? "Нет записей. Используйте .neuro record <имя>"
                        : "Запись не найдена. Доступны: "+choices);
            }
            for (Path file:selected) {
                // Merge only complete, validated files. A bad tail must not leak partial samples.
                List<Sample> local=new ArrayList<>();
                List<List<Sample>> held=new ArrayList<>();
                try (var reader=Files.newBufferedReader(file)) {
                    Tape tape=JSON.fromJson(reader,Tape.class);
                    if (tape==null || tape.frames==null || tape.frames.isEmpty())
                        throw new IOException("нет кадров");
                    prepare(tape,local,held);
                    if (local.isEmpty()) throw new IOException("нет пар кадров");
                } catch (IOException | RuntimeException e) {
                    String reason=e instanceof IOException ? e.getMessage() : "повреждён формат";
                    String detail=file.getFileName()+" ("+reason+")";
                    if (name!=null) throw new IOException("Не удалось прочитать "+detail,e);
                    skipped.add(detail);
                    continue;
                }
                all.addAll(local);
                validation.addAll(held);
            }
        }
        if (all.isEmpty()) throw new IOException("Нет пригодных записей. Пропущены: "+String.join(", ",skipped));
        if (all.size()<40 || all.stream().noneMatch(s->Math.hypot(s.exact[0],s.exact[1])>.1))
            throw new IOException("Недостаточно записей с движением прицела");
        Collections.shuffle(all,new Random(42));
        List<Sample> data=List.copyOf(all.subList(0,Math.min(4096,all.size())));
        String date=Instant.now().toString();
        NeuroModel candidate=new NeuroModel(2,date,all.size(),0,0,0,0,data);
        double exact=0, stable=0;
        int count=0,micro=0,changes=0;
        for (var run:validation) {
            double last=-1;
            for (Sample s:run) {
                double[] p=candidate.predict(s.input,false), q=candidate.predict(s.input,true);
                exact+=Math.hypot(p[0]-s.exact[0],p[1]-s.exact[1]);
                stable+=Math.hypot(q[0]-s.exact[0],q[1]-s.exact[1]);
                double speed=Math.hypot(q[0],q[1]);
                if (speed>.005 && speed<.6) micro++;
                if (last>=0 && Math.abs(speed-last)>.015) changes++;
                last=speed;
                count++;
            }
        }
        if (micro<2 || changes<2 || !Double.isFinite(exact+stable))
            throw new IOException("Проверка не пройдена. Запишите плавные доводки и смену скорости");
        NeuroModel model=new NeuroModel(2,date,all.size(),exact/count,stable/count,micro,changes,data);
        Path dir=Files.createDirectories(root.resolve("models"));
        Path temp=Files.createTempFile(dir,"training",".tmp");
        try {
            try (var writer=Files.newBufferedWriter(temp)) { JSON.toJson(model,writer); }
            Files.move(temp,dir.resolve(System.currentTimeMillis()+".json"),StandardCopyOption.ATOMIC_MOVE);
        } finally { Files.deleteIfExists(temp); }
        return model;
    }

    static NeuroModel load(Path root) throws IOException {
        Path dir=root.resolve("models");
        if (Files.isDirectory(dir)) try (var files=Files.list(dir)) {
            for (Path file:files.filter(p->p.toString().endsWith(".json")).sorted(Comparator.reverseOrder()).toList()) {
                try (var reader=Files.newBufferedReader(file)) {
                    NeuroModel model=JSON.fromJson(reader,NeuroModel.class);
                    if ((model.version!=1 && model.version!=2) || model.samples.size()<6 || model.samples.size()>4096) continue;
                    for (Sample s:model.samples) {
                        check(s.input,model.version==1 ? 14 : 15);
                        check(s.exact,2);
                        check(s.stable,2);
                    }
                    return model;
                } catch (IOException | RuntimeException ignored) {
                    // An older checkpoint may still be usable.
                }
            }
        }
        throw new IOException("Нет исправных моделей. Сначала .neuro train");
    }
}