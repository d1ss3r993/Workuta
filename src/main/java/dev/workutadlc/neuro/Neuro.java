package dev.workutadlc.neuro;

import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.arguments.StringArgumentType;
import dev.workutadlc.module.ModuleManager;
import dev.workutadlc.module.PanicManager;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.message.v1.ClientSendMessageEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import java.io.IOException;
import java.nio.file.*;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.Callable;
import java.util.function.Consumer;

import static dev.workutadlc.neuro.NeuroModel.*;
import static net.fabricmc.fabric.api.client.command.v2.ClientCommands.*;

public final class Neuro {
    private static final Path ROOT=FabricLoader.getInstance().getConfigDir().resolve("workutadlc/neuro");
    private static volatile NeuroModel active;
    // All session state and world changes are confined to the client thread.
    private static Session session;
    private static boolean busy;

    public static void init() {
        ClientSendMessageEvents.ALLOW_CHAT.register(message -> {
            String[] args=message.strip().split("\\s+",3);
            if (!args[0].equalsIgnoreCase(".neuro")) return true;
            command(args);
            return false;
        });
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, context) ->
            dispatcher.register(literal("neuro")
                .then(literal("train").executes(c->command("neuro","train"))
                    .then(argument("name",StringArgumentType.greedyString())
                        .executes(c->command("neuro","train",StringArgumentType.getString(c,"name")))))
                .then(literal("load").executes(c->command("neuro","load")))
                .then(literal("stop").executes(c->command("neuro","stop")))
                .then(literal("record").then(argument("name",StringArgumentType.greedyString())
                    .executes(c->command("neuro","record",StringArgumentType.getString(c,"name")))))));
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            if (session==null) return;
            if (mc.player!=session.owner || mc.level!=session.level || !mc.player.isAlive() || PanicManager.isPanicked()) {
                finish();
                return;
            }
            if (mc.isPaused()) return;
            try { session.tick(); }
            catch (RuntimeException e) {
                say("Запись прервана: "+e.getMessage());
                finish();
            }
        });
    }

    private static void say(String text) {
        LocalPlayer player=Minecraft.getInstance().player;
        if (player!=null) player.sendSystemMessage(Component.literal("[Neuro] "+text));
    }

    private static <T> void background(Callable<T> work, Consumer<T> done) {
        busy=true;
        Minecraft mc=Minecraft.getInstance();
        Thread.startVirtualThread(()->{
            try {
                T value=work.call();
                mc.execute(()->{ busy=false; done.accept(value); });
            } catch (Exception e) {
                mc.execute(()->{ busy=false; say("Ошибка: "+e.getMessage()); });
            }
        });
    }

    private static int command(String... args) {
        Minecraft mc=Minecraft.getInstance();
        if (mc.player==null || PanicManager.isPanicked()) return 0;
        String sub=args.length>1 ? args[1].toLowerCase(Locale.ROOT) : "";
        if (args.length==3) {
            String name=args[2].strip();
            if (name.length()>=2 && name.startsWith("\"") && name.endsWith("\""))
                name=name.substring(1,name.length()-1).strip();
            if (!validName(name)) {
                say("Недопустимое имя файла. Используйте до 100 символов без разделителей пути.");
                return 0;
            }
            args[2]=name;
        }
        if (sub.equals("stop") && session!=null) finish();
        else if (busy || session!=null) say("Уже идёт операция. Остановить запись: .neuro stop");
        else if (args.length>=2 && sub.equals("train")) {
            say("Обучение…");
            List<String> skipped=new ArrayList<>();
            background(()->NeuroModel.train(Files.createDirectories(ROOT),args.length==3 ? args[2] : null,skipped), m -> {
                if (!skipped.isEmpty()) say("Пропущены: "+String.join(", ",skipped));
                say(String.format(Locale.ROOT,"Готово. Ошибка точного / стабильного режима %.2f° / %.2f°, микрошагов %d, смен скорости %d. .neuro load",
                    m.exactError(),m.stableError(),m.microSteps(),m.speedChanges()));
            });
        } else if (args.length==2 && sub.equals("load")) {
            background(()->NeuroModel.load(ROOT), m -> {
                active=m;
                say("Модель Neuro загружена: "+m.date());
            });
        } else if (sub.equals("record") && args.length==3) {
            String name=args[2];
            LocalPlayer owner=mc.player;
            background(()->{
                Files.createDirectories(ROOT);
                Path file=ROOT.resolve(name+".fcfg");
                if (Files.exists(file)) throw new IOException("Запись уже существует");
                return file;
            }, file->{
                if (owner!=mc.player) return;
                session=new Session(owner,mc.level,name,file);
                say("Через 5 секунд камера отделится и поднимется. Смотрите к горизонту. Один удар — новая цель.");
                say("Желательно набрать от 2 000 сэмплов. Завершение: .neuro stop");
            });
        } else say(".neuro record <имя> | stop | train [имя] | load");
        return 1;
    }

    public static boolean recording() { return session!=null; }

    public static Vec3 cameraPosition() {
        return session!=null && session.skyReady ? session.origin : null;
    }

    public static float cameraYaw() { return session.yaw; }
    public static float cameraPitch() { return session.pitch; }

    public static boolean turnCamera(double dx,double dy,double sensitivity) {
        if (cameraPosition()==null) return false;
        double f=sensitivity*.6+.2;
        double scale=f*f*f*8*.15;
        session.yaw+=(float)(dx*scale);
        session.pitch=Math.clamp(session.pitch+(float)(dy*scale),-90f,90f);
        return true;
    }

    // Local picking for the current dummy only. Normal entity reach stays unchanged.
    public static boolean trainingClick(LocalPlayer player) {
        Session s=session;
        if (s==null || s.owner!=player || !s.skyReady) return false;
        if (s.spawned && !s.practice.waiting()) {
            Vec3 eye=s.origin;
            Vec3 end=eye.add(Vec3.directionFromRotation(s.pitch,s.yaw).scale(Practice.RANGE));
            s.bot.getBoundingBox().clip(eye,end).filter(s::clearShot).ifPresent(point->hit(s.bot));
            player.swing(net.minecraft.world.InteractionHand.MAIN_HAND,
                    player.getMainHandItem().getAttackAnimation(),false);
        }
        return true;
    }

    public static boolean hit(Entity entity) {
        if (!(entity instanceof Bot bot)) return false;
        if (session!=null && session.bot==bot && session.practice.strike()) {
            bot.hurtTime=bot.hurtDuration=Practice.DELAY;
            session.combo=session.age<=25 ? session.combo+1 : 0;
            session.capture(true);
        }
        return true;
    }

    public static boolean obstacle(BlockPos pos) {
        return session!=null && pos.equals(session.block);
    }

    private static void finish() {
        Session s=session;
        session=null;
        s.clearBlock();
        if (s.bot!=null && s.level.getEntity(s.bot.getId())==s.bot)
            s.level.removeEntity(s.bot.getId(),Entity.RemovalReason.DISCARDED);
        if (!s.frames.isEmpty() && s.frames.size()<Practice.RECOMMENDED)
            say("Меньше 2 000 сэмплов. Данных для обучения может быть недостаточно. Сохраняю запись.");
        background(()->{
            if (s.frames.isEmpty()) {
                return "Запись отменена";
            }
            Tape tape=new Tape(s.name,s.date,s.frames.stream().map(Frame::scene).distinct().toArray(Scene[]::new),
                    "20 ticks/s, detached camera, virtual feet 1.62 below eye, 9 block picking range, angles in degrees",s.frames);
            NeuroModel.saveTape(s.file,tape);
            return "Сохранено "+s.file.getFileName()+", кадров "+s.frames.size();
        },Neuro::say);
    }

    private static double[] xyz(Vec3 v) { return new double[]{v.x,v.y,v.z}; }

    private static Frame frame(Vec3 feet, Vec3 eye, Entity target, Vec3 velocity, Scene scene,
                               double yaw, double pitch, int tick, boolean hit) {
        Vec3 delta=target.getBoundingBox().getCenter().subtract(eye);
        return new Frame(tick,xyz(feet),xyz(target.position()),xyz(delta.normalize()),
                delta.length(),yaw,pitch,xyz(velocity),scene==Scene.SLAB || scene==Scene.STAIRS || scene==Scene.WALL,scene,hit,target.getY()-feet.y);
    }

    public static float[] rotate(LocalPlayer player, Entity target, float yaw, float pitch, float[] desired,
                                 boolean stable, float[] fallback) {
        NeuroModel model=active;
        if (model==null) return fallback;
        Vec3 v=target.position().subtract(target.oldPosition());
        BlockPos nearPos=BlockPos.containing(target.position().lerp(player.position(),.4));
        BlockState near=player.level().getBlockState(nearPos);
        BlockState support=player.level().getBlockState(BlockPos.containing(target.position().add(0,-.05,0)));
        double dy=wrap(desired[0]-yaw), dp=desired[1]-pitch;
        Scene scene=support.getBlock() instanceof SlabBlock ? Scene.SLAB :
                support.getBlock() instanceof StairBlock ? Scene.STAIRS :
                near.getBlock() instanceof SlabBlock ? Scene.SLAB :
                near.getBlock() instanceof StairBlock ? Scene.STAIRS :
                !near.isAir() && !near.getCollisionShape(player.level(),nearPos).isEmpty() ? Scene.WALL :
                v.lengthSqr()>.001 ? Scene.MOVING : Math.abs(dy)>60 ? Scene.ANGLES :
                player.distanceTo(target)>2.6 ? Scene.DISTANCE : Scene.OPEN;
        double[] step=model.predict(frame(player.position(),player.getEyePosition(),target,v,scene,yaw,pitch,0,false).features(),stable);
        if (!Double.isFinite(step[0]+step[1]) || Math.abs(step[0])>90 || Math.abs(step[1])>60 ||
                Math.hypot(dy-step[0],dp-step[1])>Math.hypot(dy,dp)+.75) return fallback;
        if (stable) {
            step[0]=.8*step[0]+.2*dy;
            step[1]=.8*step[1]+.2*dp;
        }
        return new float[]{(float)(yaw+step[0]),(float)Math.clamp(pitch+step[1],-90,90)};
    }

    private static final class Bot extends RemotePlayer {
        Bot(ClientLevel level,int index) {
            super(level,new GameProfile(UUID.randomUUID(),"Neuro"+index));
            setId(-733000-index);
            setNoGravity(true);
        }
        @Override public void tick() {
            tickCount++;
            if (hurtTime>0) hurtTime--;
            setOldPosAndRot();
        }
    }

    private static final class Session {
        final LocalPlayer owner;
        final ClientLevel level;
        final String name,date=Instant.now().toString();
        final Path file;
        final List<Frame> frames=new ArrayList<>();
        final Practice practice=new Practice();
        Bot bot;
        Vec3 origin,anchor,velocity=Vec3.ZERO;
        double facing,bearing;
        float yaw,pitch;
        int combo;
        Scene scene;
        boolean skyReady;
        Vec3 lastPosition;
        boolean spawned;
        BlockPos block;
        BlockState placed,original;
        int time=-100,age;

        Session(LocalPlayer owner,ClientLevel level,String name,Path file) {
            this.owner=owner;
            this.level=level;
            this.name=name;
            this.file=file;
        }

        void clearBlock() {
            if (block!=null && level.getBlockState(block)==placed) level.setBlock(block,original,18,0);
            block=null;
        }

        void capture(boolean hit) {
            frames.add(frame(origin.add(0,-1.62,0),origin,bot,velocity,scene,yaw,pitch,time,hit));
        }

        void pose(Vec3 pos,boolean teleport) {
            Vec3 previous=bot.position();
            velocity=teleport ? Vec3.ZERO : pos.subtract(previous);
            bot.setPos(pos);
            bot.setDeltaMovement(Vec3.ZERO);
            Vec3 look=origin.subtract(bot.getEyePosition());
            float yaw=(float)Math.toDegrees(Math.atan2(-look.x,look.z));
            float pitch=(float)Math.toDegrees(Math.atan2(-look.y,Math.hypot(look.x,look.z)));
            bot.setYRot(yaw);
            bot.setXRot(pitch);
            bot.setYHeadRot(yaw);
            bot.setYBodyRot(yaw);
            if (teleport || practice.scene()!=Scene.MOVING) {
                bot.setOldPosAndRot();
                bot.yHeadRotO=bot.yBodyRotO=yaw;
            }
        }

        Vec3 movingPosition() {
            double angle=practice.angle(facing,age);
            return origin.add(-Math.sin(angle)*practice.radius(),practice.height()+practice.jump(age),
                    Math.cos(angle)*practice.radius());
        }

        boolean clearShot(Vec3 point) {
            return level.clip(new net.minecraft.world.level.ClipContext(origin,point,
                    net.minecraft.world.level.ClipContext.Block.COLLIDER,
                    net.minecraft.world.level.ClipContext.Fluid.NONE,owner)).getType()
                    ==net.minecraft.world.phys.HitResult.Type.MISS;
        }

        // Only accept cover that hides part of the silhouette and leaves a direct hit available.
        boolean cover(BlockState state,Vec3 pos,double angle) {
            Vec3 eye=origin;
            Vec3 chest=pos.add(0,1.24,0);
            Vec3 side=new Vec3(Math.cos(angle)*.26,0,Math.sin(angle)*.26);
            Vec3[] samples={pos.add(0,.12,0),pos.add(0,.6,0),chest.add(side),chest.subtract(side)};
            var body=new net.minecraft.world.phys.AABB(pos.add(-.3,0,-.3),pos.add(.3,1.8,.3));
            for (Vec3 sample:samples) {
                for (double fraction:new double[]{.65,.45,.8}) {
                    BlockPos place=BlockPos.containing(eye.lerp(sample,fraction));
                    BlockState old=level.getBlockState(place);
                    if (!old.isAir()) continue;
                    var shape=state.getCollisionShape(level,place);
                    var box=shape.bounds().move(place);
                    if (box.contains(origin) || box.intersects(body)) continue;
                    if (shape.clip(eye,sample,place)==null ||
                            shape.clip(eye,chest,place)!=null ||
                            shape.clip(eye,pos.add(0,1.62,0),place)!=null) continue;
                    if (!level.setBlock(place,state,18,0)) continue;
                    placed=state;
                    original=old;
                    block=place;
                    return true;
                }
            }
            return false;
        }

        boolean setup() {
            clearBlock();
            age=0;
            scene=practice.scene();
            BlockState state=switch(scene) {
                case SLAB -> Blocks.STONE_SLAB.defaultBlockState();
                case STAIRS -> Blocks.STONE_STAIRS.defaultBlockState();
                case WALL -> Blocks.STONE.defaultBlockState();
                default -> null;
            };
            var camera=Minecraft.getInstance().gameRenderer.mainCamera();
            var projection=camera.getViewRotationProjectionMatrix(new org.joml.Matrix4f());
            Vec3 eye=camera.position();
            var forward=camera.forwardVector();
            double center=Math.atan2(-forward.x(),forward.z());
            // Try both sides and several depths before falling back to an uncovered target.
            for (int pass=0;pass<(state==null ? 1 : 2);pass++) {
                for (int attempt=0;attempt<108;attempt++) {
                    int k=attempt/3;
                    int offset=k%2==0 ? k/2 : -(k+1)/2;
                    double angle=center+Math.toRadians(bearing+offset*6);
                    double radius=practice.radius();
                    if (scene!=Scene.MOVING) radius+=switch(attempt%3) {
                        case 1 -> -.25;
                        case 2 -> .2;
                        default -> 0;
                    };
                    Vec3 pos=origin.add(-Math.sin(angle)*radius,practice.height(),Math.cos(angle)*radius);
                    if (pos.distanceTo(origin)>Practice.RANGE || (lastPosition!=null && pos.distanceTo(lastPosition)<.85)) continue;
                    if (!Practice.visible(projection,pos.x-eye.x,pos.y-eye.y,pos.z-eye.z,true)) continue;
                    if (!level.noCollision(bot,new net.minecraft.world.phys.AABB(pos.add(-.3,0,-.3),pos.add(.3,1.8,.3)))) continue;
                    Vec3 chest=pos.add(0,1.24,0);
                    if (origin.distanceTo(chest)>Practice.RANGE || !clearShot(chest)) continue;
                    if (state!=null && pass==0 && !cover(state,pos,angle)) continue;
                    pose(pos,true);
                    if (clearShot(bot.getEyePosition()) && clearShot(chest)) {
                        if (pass==1) scene=Scene.OPEN;
                        anchor=pos;
                        facing=angle;
                        return true;
                    }
                    clearBlock();
                }
            }
            return false;
        }

        void tick() {
            if (time<0) {
                owner.sendOverlayMessage(Component.literal("Neuro • "+((-time+19)/20)));
                time++;
                return;
            }
            if (!skyReady) {
                // Keep the real player's transform intact. A session owns its camera until finish().
                Vec3 eye=owner.getEyePosition();
                double surface=level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.WORLD_SURFACE,
                        owner.blockPosition().getX(),owner.blockPosition().getZ());
                double altitude=Math.min(level.getMaxY()-5,Math.max(eye.y+Practice.CAMERA_LIFT,surface+24));
                origin=new Vec3(eye.x,altitude,eye.z);
                yaw=owner.getYRot();
                pitch=owner.getXRot();
                skyReady=true;
                return; // Wait for the renderer to update the projection.
            }
            if (practice.advance()) {
                bearing=(practice.round()%2==0 ? 1 : -1)*java.util.concurrent.ThreadLocalRandom.current().nextDouble(32,76);
                lastPosition=bot.position();
                level.removeEntity(bot.getId(),Entity.RemovalReason.DISCARDED);
                spawned=false;
                bot=null;
                clearBlock();
            }
            if (!spawned) {
                if (bot==null) bot=new Bot(level,1);
                if (level.getEntity(bot.getId())!=null) throw new IllegalStateException("ID занят");
                if (!setup()) {
                    owner.sendOverlayMessage(Component.literal("Neuro • Направьте камеру к горизонту • "+frames.size()));
                    return;
                }
                level.addEntity(bot);
                spawned=true;
            } else if (!practice.waiting()) {
                age++;
                if (scene==Scene.MOVING) {
                    Vec3 next=movingPosition();
                    if (level.noCollision(bot,bot.getBoundingBox().move(next.subtract(bot.position())))
                            && clearShot(next.add(0,1.24,0))) pose(next,false);
                    else pose(bot.position(),false);
                } else pose(anchor,false);
            }
            time++;
            boolean inRange=origin.distanceTo(bot.getBoundingBox().getCenter())<=Practice.RANGE && clearShot(bot.getEyePosition());
            if (!practice.waiting() && inRange) capture(false);
            int hits=practice.round()+(practice.waiting() ? 1 : 0);
            String hint=practice.waiting() ? "§aПопадание! "+(age+1)*50+" мс" :
                    !inRange ? "Вернитесь к цели" : scene==Scene.MOVING ? "§bДвижение" :
                    block!=null ? "§6Укрытие" : "§fЦель";
            owner.sendOverlayMessage(Component.literal(hint+" §f• Удары "+hits+" §e×"+combo+
                    " §f• Сэмплы "+frames.size()+" / "+Practice.RECOMMENDED+"+"));
        }
    }
}