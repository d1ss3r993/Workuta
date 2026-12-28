package dev.workutadlc.module;

import dev.workutadlc.event.MovementInput;
import dev.workutadlc.event.PlayerSync;
import dev.workutadlc.module.impl.ElytraBoosterModule;
import dev.workutadlc.module.impl.NoWebModule;
import dev.workutadlc.module.impl.PulseEmuModule;
import dev.workutadlc.module.impl.TargetPearlModule;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.Packet;
import dev.workutadlc.module.impl.AimAssistModule;
import dev.workutadlc.module.impl.AimBotModule;
import dev.workutadlc.module.impl.AirStuckModule;
import dev.workutadlc.module.impl.AmbienceModule;
import dev.workutadlc.module.impl.AntiAfkModule;
import dev.workutadlc.module.impl.ArrowsModule;
import dev.workutadlc.module.impl.AspectRatioModule;
import dev.workutadlc.module.impl.AutoArmorModule;
import dev.workutadlc.module.impl.AutoAuthModule;
import dev.workutadlc.module.impl.AutoEatModule;
import dev.workutadlc.module.impl.AutoElytraModule;
import dev.workutadlc.module.impl.AutoFishModule;
import dev.workutadlc.module.impl.AutoGGModule;
import dev.workutadlc.module.impl.AutoJumpModule;
import dev.workutadlc.module.impl.AutoLeaveModule;
import dev.workutadlc.module.impl.AutoMaceModule;
import dev.workutadlc.module.impl.AutoPotionModule;
import dev.workutadlc.module.impl.AutoReconnectModule;
import dev.workutadlc.module.impl.AutoRespawnModule;
import dev.workutadlc.module.impl.AutoShieldModule;
import dev.workutadlc.module.impl.AutoSprintModule;
import dev.workutadlc.module.impl.AutoSwapModule;
import dev.workutadlc.module.impl.AutoToolModule;
import dev.workutadlc.module.impl.AutoTotemModule;
import dev.workutadlc.module.impl.BlinkModule;
import dev.workutadlc.module.impl.BlockEspModule;
import dev.workutadlc.module.impl.BlockOverlayModule;
import dev.workutadlc.module.impl.ChatHelperModule;
import dev.workutadlc.module.impl.ChestStealerModule;
import dev.workutadlc.module.impl.ChinaHatModule;
import dev.workutadlc.module.impl.ClientSoundModule;
import dev.workutadlc.module.impl.CriticalsModule;
import dev.workutadlc.module.impl.CrosshairModule;
import dev.workutadlc.module.impl.CrystalAuraModule;
import dev.workutadlc.module.impl.DamageNumbersModule;
import dev.workutadlc.module.impl.DeathCoordsModule;
import dev.workutadlc.module.impl.DiscordRpcModule;
import dev.workutadlc.module.impl.DragonFlyModule;
import dev.workutadlc.module.impl.ElytraTargetModule;
import dev.workutadlc.module.impl.EmotesModule;
import dev.workutadlc.module.impl.EntityEspModule;
import dev.workutadlc.module.impl.FakePlayerModule;
import dev.workutadlc.module.impl.FastBreakModule;
import dev.workutadlc.module.impl.FastLadderModule;
import dev.workutadlc.module.impl.FastPlaceModule;
import dev.workutadlc.module.impl.FreeLookModule;
import dev.workutadlc.module.impl.FreecamModule;
import dev.workutadlc.module.impl.FullbrightModule;
import dev.workutadlc.module.impl.FuntimeHelperModule;
import dev.workutadlc.module.impl.GuiMoveModule;
import dev.workutadlc.module.impl.HitBoxesModule;
import dev.workutadlc.module.impl.HitBubblesModule;
import dev.workutadlc.module.impl.HitMarkerModule;
import dev.workutadlc.module.impl.InterfaceModule;
import dev.workutadlc.module.impl.InvCleanerModule;
import dev.workutadlc.module.impl.ItemEspModule;
import dev.workutadlc.module.impl.ItemScrollerModule;
import dev.workutadlc.module.impl.JesusModule;
import dev.workutadlc.module.impl.JumpCirclesModule;
import dev.workutadlc.module.impl.KillAuraModule;
import dev.workutadlc.module.impl.KillEffectModule;
import dev.workutadlc.module.impl.MaceHelperModule;
import dev.workutadlc.module.impl.MiddleClickFunctionModule;
import dev.workutadlc.module.impl.NameProtectModule;
import dev.workutadlc.module.impl.NameTagsModule;
import dev.workutadlc.module.impl.NoFallModule;
import dev.workutadlc.module.impl.NoFriendDamageModule;
import dev.workutadlc.module.impl.NoJumpDelayModule;
import dev.workutadlc.module.impl.NoPushModule;
import dev.workutadlc.module.impl.NoRenderModule;
import dev.workutadlc.module.impl.NoSlowModule;
import dev.workutadlc.module.impl.NotifierModule;
import dev.workutadlc.module.impl.PanicModule;
import dev.workutadlc.module.impl.ParkourModule;
import dev.workutadlc.module.impl.ParticlesModule;
import dev.workutadlc.module.impl.PingSpoofModule;
import dev.workutadlc.module.impl.SafeWalkModule;
import dev.workutadlc.module.impl.ScaffoldModule;
import dev.workutadlc.module.impl.ScreenshotProtectorModule;
import dev.workutadlc.module.impl.SpeedModule;
import dev.workutadlc.module.impl.SpiderModule;
import dev.workutadlc.module.impl.StepModule;
import dev.workutadlc.module.impl.StorageEspModule;
import dev.workutadlc.module.impl.StrafeModule;
import dev.workutadlc.module.impl.SwingOrbitModule;
import dev.workutadlc.module.impl.TapModule;
import dev.workutadlc.module.impl.TargetEspModule;
import dev.workutadlc.module.impl.TimerModule;
import dev.workutadlc.module.impl.TntTimerModule;
import dev.workutadlc.module.impl.TracersModule;
import dev.workutadlc.module.impl.TrailsModule;
import dev.workutadlc.module.impl.TrajectoriesModule;
import dev.workutadlc.module.impl.TriggerBotModule;
import dev.workutadlc.module.impl.VelocityModule;
import dev.workutadlc.module.impl.ViewModelModule;
import dev.workutadlc.module.impl.WaterSpeedModule;
import dev.workutadlc.module.impl.WebTrapModule;
import dev.workutadlc.module.impl.WingsModule;
import dev.workutadlc.module.impl.WorldParticlesModule;
import dev.workutadlc.module.impl.ZoomModule;
import dev.workutadlc.module.impl.OptimizationModule;
import dev.workutadlc.render.EntityCache;
import dev.workutadlc.render.PulseDrawContext;
import dev.workutadlc.render.WorldRender3D;
import dev.workutadlc.util.SilentRotationManager;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Registry and lifecycle coordinator for all client modules.
 */
public final class ModuleManager {
    private static final ModuleManager INSTANCE = new ModuleManager();

    private final List<Module> modules = new ArrayList<>();
    private final List<Module> modulesView = Collections.unmodifiableList(modules);
    private final Map<Category, List<Module>> byCategory = new EnumMap<>(Category.class);
    private final Map<Category, List<Module>> byCategoryView = new EnumMap<>(Category.class);
    private final Map<ModuleTier, List<Module>> byTierView = new EnumMap<>(ModuleTier.class);
    private final Map<Category, Map<ModuleTier, List<Module>>> byCategoryTierView = new EnumMap<>(Category.class);
    private boolean initialized;
    private ClientLevel lastTickLevel;
    private boolean wasManualDuel;

    private AimAssistModule aimAssist;
    private AimBotModule aimBot;
    private WebTrapModule webTrap;
    private TriggerBotModule triggerBot;
    private MaceHelperModule maceHelper;
    private AutoTotemModule autoTotem;
    private CrystalAuraModule crystalAura;
    private KillAuraModule killAura;
    private ElytraTargetModule elytraTarget;
    private AutoMaceModule autoMace;
    private TapModule tap;
    private NoFriendDamageModule noFriendDamage;
    private VelocityModule velocity;
    private CriticalsModule criticals;
    private HitBoxesModule hitBoxes;
    private AutoShieldModule autoShield;

    private AutoSprintModule autoSprint;
    private NoJumpDelayModule noJumpDelay;
    private GuiMoveModule guiMove;
    private NoPushModule noPush;
    private AirStuckModule airStuck;
    private ElytraBoosterModule elytraBooster;
    private NoWebModule noWeb;
    private TargetPearlModule targetPearl;
    private PulseEmuModule pulseEmu;
    private ScaffoldModule scaffold;
    private SafeWalkModule safeWalk;
    private ParkourModule parkour;
    private NoSlowModule noSlow;
    private StrafeModule strafe;
    private DragonFlyModule dragonFly;
    private StepModule step;
    private AutoJumpModule autoJump;
    private WaterSpeedModule waterSpeed;
    private AutoElytraModule autoElytra;
    private FastLadderModule fastLadder;
    private SpeedModule speed;
    private SpiderModule spider;
    private JesusModule jesus;

    private InterfaceModule interfaceModule;
    private FullbrightModule fullbright;
    private NameTagsModule nameTags;
    private EntityEspModule entityEsp;
    private ArrowsModule arrows;
    private TargetEspModule targetEsp;
    private JumpCirclesModule jumpCircles;
    private TrailsModule trails;
    private ChinaHatModule chinaHat;
    private TrajectoriesModule trajectories;
    private ParticlesModule particles;
    private WorldParticlesModule worldParticles;
    private CrosshairModule crosshair;
    private NoRenderModule noRender;
    private ViewModelModule viewModel;
    private HitBubblesModule hitBubbles;
    private DamageNumbersModule damageNumbers;
    private ItemEspModule itemEsp;
    private StorageEspModule storageEsp;
    private BlockOverlayModule blockOverlay;
    private FreecamModule freecam;
    private FreeLookModule freeLook;
    private KillEffectModule killEffect;
    private AmbienceModule ambience;
    private dev.workutadlc.module.impl.RainCoreModule rainCore;
    private dev.workutadlc.module.impl.InspectModule inspect;
    private WingsModule wings;
    private HitMarkerModule hitMarker;
    private SwingOrbitModule swingOrbit;
    private AspectRatioModule aspectRatio;
    private EmotesModule emotes;
    private TntTimerModule tntTimer;
    private BlockEspModule blockEsp;
    private TracersModule tracers;

    private ZoomModule zoom;
    private OptimizationModule optimization;
    private FuntimeHelperModule funtimeHelper;
    private AutoSwapModule autoSwap;
    private ChestStealerModule chestStealer;
    private ItemScrollerModule itemScroller;
    private AutoToolModule autoTool;
    private MiddleClickFunctionModule middleClickFunction;
    private AutoPotionModule autoPotion;
    private AutoArmorModule autoArmor;
    private FastPlaceModule fastPlace;
    private NoFallModule noFall;
    private FastBreakModule fastBreak;
    private BlinkModule blink;
    private InvCleanerModule invCleaner;

    private ClientSoundModule clientSound;
    private FakePlayerModule fakePlayer;
    private DiscordRpcModule discordRpc;
    private ChatHelperModule chatHelper;
    private PanicModule panic;
    private AutoRespawnModule autoRespawn;
    private ScreenshotProtectorModule screenshotProtector;
    private AutoLeaveModule autoLeave;
    private AutoGGModule autoGg;
    private AntiAfkModule antiAfk;
    private NameProtectModule nameProtect;
    private AutoEatModule autoEat;
    private AutoFishModule autoFish;
    private AutoReconnectModule autoReconnect;
    private NotifierModule notifier;
    private TimerModule timer;
    private PingSpoofModule pingSpoof;
    private AutoAuthModule autoAuth;
    private DeathCoordsModule deathCoords;

    private ModuleManager() {
        for (Category c : Category.values()) {
            byCategory.put(c, new ArrayList<>());
        }
    }

    public static ModuleManager getInstance() {
        return INSTANCE;
    }

    public void init() {
        if (initialized) {
            return;
        }
        initialized = true;

        // Combat (14)
        aimAssist = register(new AimAssistModule());
        aimBot = register(new AimBotModule());
        webTrap = register(new WebTrapModule());
        triggerBot = register(new TriggerBotModule());
        maceHelper = register(new MaceHelperModule());
        autoTotem = register(new AutoTotemModule());
        crystalAura = register(new CrystalAuraModule());
        killAura = register(new KillAuraModule());
        elytraTarget = register(new ElytraTargetModule());
        autoMace = register(new AutoMaceModule());
        tap = register(new TapModule());
        noFriendDamage = register(new NoFriendDamageModule());
        velocity = register(new VelocityModule());
        criticals = register(new CriticalsModule());
        hitBoxes = register(new HitBoxesModule());
        autoShield = register(new AutoShieldModule());

        // Movement (19)
        autoSprint = register(new AutoSprintModule());
        noJumpDelay = register(new NoJumpDelayModule());
        guiMove = register(new GuiMoveModule());
        noPush = register(new NoPushModule());
        airStuck = register(new AirStuckModule());
        elytraBooster = register(new ElytraBoosterModule());
        noWeb = register(new NoWebModule());
        scaffold = register(new ScaffoldModule());
        safeWalk = register(new SafeWalkModule());
        parkour = register(new ParkourModule());
        noSlow = register(new NoSlowModule());
        strafe = register(new StrafeModule());
        dragonFly = register(new DragonFlyModule());
        step = register(new StepModule());
        autoJump = register(new AutoJumpModule());
        waterSpeed = register(new WaterSpeedModule());
        autoElytra = register(new AutoElytraModule());
        fastLadder = register(new FastLadderModule());
        speed = register(new SpeedModule());
        spider = register(new SpiderModule());
        jesus = register(new JesusModule());

        // Render (33)
        interfaceModule = register(new InterfaceModule());
        fullbright = register(new FullbrightModule());
        nameTags = register(new NameTagsModule());
        entityEsp = register(new EntityEspModule());
        arrows = register(new ArrowsModule());
        targetEsp = register(new TargetEspModule());
        jumpCircles = register(new JumpCirclesModule());
        trails = register(new TrailsModule());
        chinaHat = register(new ChinaHatModule());
        trajectories = register(new TrajectoriesModule());
        particles = register(new ParticlesModule());
        worldParticles = register(new WorldParticlesModule());
        crosshair = register(new CrosshairModule());
        noRender = register(new NoRenderModule());
        viewModel = register(new ViewModelModule());
        hitBubbles = register(new HitBubblesModule());
        damageNumbers = register(new DamageNumbersModule());
        itemEsp = register(new ItemEspModule());
        storageEsp = register(new StorageEspModule());
        blockOverlay = register(new BlockOverlayModule());
        freecam = register(new FreecamModule());
        freeLook = register(new FreeLookModule());
        killEffect = register(new KillEffectModule());
        ambience = register(new AmbienceModule());
        rainCore = register(new dev.workutadlc.module.impl.RainCoreModule());
        inspect = register(new dev.workutadlc.module.impl.InspectModule());
        wings = register(new WingsModule());
        hitMarker = register(new HitMarkerModule());
        swingOrbit = register(new SwingOrbitModule());
        aspectRatio = register(new AspectRatioModule());
        emotes = register(new EmotesModule());
        tntTimer = register(new TntTimerModule());
        blockEsp = register(new BlockEspModule());
        tracers = register(new TracersModule());

        // Player (14)
        zoom = register(new ZoomModule());
        optimization = register(new OptimizationModule());
        funtimeHelper = register(new FuntimeHelperModule());
        autoSwap = register(new AutoSwapModule());
        chestStealer = register(new ChestStealerModule());
        itemScroller = register(new ItemScrollerModule());
        autoTool = register(new AutoToolModule());
        middleClickFunction = register(new MiddleClickFunctionModule());
        autoPotion = register(new AutoPotionModule());
        autoArmor = register(new AutoArmorModule());
        fastPlace = register(new FastPlaceModule());
        noFall = register(new NoFallModule());
        fastBreak = register(new FastBreakModule());
        blink = register(new BlinkModule());
        invCleaner = register(new InvCleanerModule());
        targetPearl = register(new TargetPearlModule());
        pulseEmu = register(new PulseEmuModule());

        // Misc (19)
        clientSound = register(new ClientSoundModule());
        fakePlayer = register(new FakePlayerModule());
        discordRpc = register(new DiscordRpcModule());
        chatHelper = register(new ChatHelperModule());
        panic = register(new PanicModule());
        autoRespawn = register(new AutoRespawnModule());
        screenshotProtector = register(new ScreenshotProtectorModule());
        autoLeave = register(new AutoLeaveModule());
        autoGg = register(new AutoGGModule());
        antiAfk = register(new AntiAfkModule());
        nameProtect = register(new NameProtectModule());
        autoEat = register(new AutoEatModule());
        autoFish = register(new AutoFishModule());
        autoReconnect = register(new AutoReconnectModule());
        notifier = register(new NotifierModule());
        timer = register(new TimerModule());
        pingSpoof = register(new PingSpoofModule());
        autoAuth = register(new AutoAuthModule());
        deathCoords = register(new DeathCoordsModule());

        // Sort modules alphabetically across global list and each category
        Comparator<Module> alpha = Comparator.comparing(Module::getName, String.CASE_INSENSITIVE_ORDER);
        modules.sort(alpha);
        for (List<Module> catList : byCategory.values()) {
            catList.sort(alpha);
        }
        rebuildFilterCaches();
    }

    private void rebuildFilterCaches() {
        byCategoryView.clear();
        byTierView.clear();
        byCategoryTierView.clear();
        for (Category c : Category.values()) {
            List<Module> catList = byCategory.getOrDefault(c, List.of());
            byCategoryView.put(c, Collections.unmodifiableList(catList));
            Map<ModuleTier, List<Module>> tierMap = new EnumMap<>(ModuleTier.class);
            for (ModuleTier tier : ModuleTier.values()) {
                List<Module> filtered = new ArrayList<>();
                for (Module m : catList) {
                    if (m.getTier() == tier) {
                        filtered.add(m);
                    }
                }
                tierMap.put(tier, Collections.unmodifiableList(filtered));
            }
            byCategoryTierView.put(c, Collections.unmodifiableMap(tierMap));
        }
        for (ModuleTier tier : ModuleTier.values()) {
            List<Module> filtered = new ArrayList<>();
            for (Module m : modules) {
                if (m.getTier() == tier) {
                    filtered.add(m);
                }
            }
            byTierView.put(tier, Collections.unmodifiableList(filtered));
        }
    }

    private <T extends Module> T register(T module) {
        modules.add(module);
        byCategory.get(module.getCategory()).add(module);
        return module;
    }

    public List<Module> getModules() {
        return modulesView;
    }

    public List<Module> getModules(Category category) {
        return byCategoryView.getOrDefault(category, List.of());
    }

    public List<Module> getModules(ModuleTier tier) {
        return byTierView.getOrDefault(tier, List.of());
    }

    public List<Module> getModules(Category category, ModuleTier tier) {
        Map<ModuleTier, List<Module>> map = byCategoryTierView.get(category);
        if (map == null) {
            return List.of();
        }
        return map.getOrDefault(tier, List.of());
    }

    public int getEnabledCount(Category category) {
        int count = 0;
        for (Module m : getModules(category)) {
            if (m.isEnabled()) {
                count++;
            }
        }
        return count;
    }

    public Module getById(String id) {
        if (id == null) {
            return null;
        }
        for (Module m : modules) {
            if (m.getId().equalsIgnoreCase(id)) {
                return m;
            }
        }
        return null;
    }

    @SuppressWarnings("unchecked")
    public <T extends Module> T get(Class<T> type) {
        for (Module m : modules) {
            if (type.isInstance(m)) {
                return (T) m;
            }
        }
        return null;
    }

    public AimAssistModule getAimAssist() { return aimAssist; }
    public TriggerBotModule getTriggerBot() { return triggerBot; }

    public AimBotModule getAimBot() { return aimBot; }

    public WebTrapModule getWebTrap() { return webTrap; }

    public DragonFlyModule getDragonFly() { return dragonFly; }
    public MaceHelperModule getMaceHelper() { return maceHelper; }
    public AutoTotemModule getAutoTotem() { return autoTotem; }
    public CrystalAuraModule getCrystalAura() { return crystalAura; }
    public KillAuraModule getKillAura() { return killAura; }
    public ElytraTargetModule getElytraTarget() { return elytraTarget; }
    public AutoMaceModule getAutoMace() { return autoMace; }
    public TapModule getTap() { return tap; }
    public NoFriendDamageModule getNoFriendDamage() { return noFriendDamage; }
    public VelocityModule getVelocity() { return velocity; }
    public CriticalsModule getCriticals() { return criticals; }
    public HitBoxesModule getHitBoxes() { return hitBoxes; }
    public AutoShieldModule getAutoShield() { return autoShield; }

    public AutoSprintModule getAutoSprint() { return autoSprint; }
    public NoJumpDelayModule getNoJumpDelay() { return noJumpDelay; }
    public GuiMoveModule getGuiMove() { return guiMove; }
    public NoPushModule getNoPush() { return noPush; }
    public AirStuckModule getAirStuck() { return airStuck; }
    public ElytraBoosterModule getElytraBooster() { return elytraBooster; }
    public NoWebModule getNoWeb() { return noWeb; }
    public TargetPearlModule getTargetPearl() { return targetPearl; }
    public PulseEmuModule getPulseEmu() { return pulseEmu; }
    public ScaffoldModule getScaffold() { return scaffold; }
    public SafeWalkModule getSafeWalk() { return safeWalk; }
    public ParkourModule getParkour() { return parkour; }
    public NoSlowModule getNoSlow() { return noSlow; }
    public StrafeModule getStrafe() { return strafe; }
    public StepModule getStep() { return step; }
    public AutoJumpModule getAutoJump() { return autoJump; }
    public WaterSpeedModule getWaterSpeed() { return waterSpeed; }
    public AutoElytraModule getAutoElytra() { return autoElytra; }
    public FastLadderModule getFastLadder() { return fastLadder; }
    public SpeedModule getSpeed() { return speed; }
    public SpiderModule getSpider() { return spider; }
    public JesusModule getJesus() { return jesus; }

    public InterfaceModule getInterfaceModule() { return interfaceModule; }
    public FullbrightModule getFullbright() { return fullbright; }
    public NameTagsModule getNameTags() { return nameTags; }
    public EntityEspModule getEntityEsp() { return entityEsp; }
    public ArrowsModule getArrows() { return arrows; }
    public TargetEspModule getTargetEsp() { return targetEsp; }
    public JumpCirclesModule getJumpCircles() { return jumpCircles; }
    public TrailsModule getTrails() { return trails; }
    public ChinaHatModule getChinaHat() { return chinaHat; }
    public TrajectoriesModule getTrajectories() { return trajectories; }
    public ParticlesModule getParticles() { return particles; }
    public WorldParticlesModule getWorldParticles() { return worldParticles; }
    public CrosshairModule getCrosshair() { return crosshair; }
    public NoRenderModule getNoRender() { return noRender; }
    public ViewModelModule getViewModel() { return viewModel; }
    public HitBubblesModule getHitBubbles() { return hitBubbles; }
    public DamageNumbersModule getDamageNumbers() { return damageNumbers; }
    public ItemEspModule getItemEsp() { return itemEsp; }
    public StorageEspModule getStorageEsp() { return storageEsp; }
    public BlockOverlayModule getBlockOverlay() { return blockOverlay; }
    public FreecamModule getFreecam() { return freecam; }
    public FreeLookModule getFreeLook() { return freeLook; }
    public KillEffectModule getKillEffect() { return killEffect; }
    public dev.workutadlc.module.impl.RainCoreModule getRainCore() {return rainCore;}
    public dev.workutadlc.module.impl.InspectModule getInspect() {return inspect;}
    public AmbienceModule getAmbience() { return ambience; }
    public WingsModule getWings() { return wings; }
    public HitMarkerModule getHitMarker() { return hitMarker; }
    public SwingOrbitModule getSwingOrbit() { return swingOrbit; }
    public AspectRatioModule getAspectRatio() { return aspectRatio; }
    public EmotesModule getEmotes() { return emotes; }
    public TntTimerModule getTntTimer() { return tntTimer; }
    public BlockEspModule getBlockEsp() { return blockEsp; }
    public TracersModule getTracers() { return tracers; }

    public ZoomModule getZoom() { return zoom; }
    public OptimizationModule getOptimization() { return optimization; }
    public FuntimeHelperModule getFuntimeHelper() { return funtimeHelper; }
    public AutoSwapModule getAutoSwap() { return autoSwap; }
    public ChestStealerModule getChestStealer() { return chestStealer; }
    public ItemScrollerModule getItemScroller() { return itemScroller; }
    public AutoToolModule getAutoTool() { return autoTool; }
    public MiddleClickFunctionModule getMiddleClickFunction() { return middleClickFunction; }
    public AutoPotionModule getAutoPotion() { return autoPotion; }
    public AutoArmorModule getAutoArmor() { return autoArmor; }
    public FastPlaceModule getFastPlace() { return fastPlace; }
    public NoFallModule getNoFall() { return noFall; }
    public FastBreakModule getFastBreak() { return fastBreak; }
    public BlinkModule getBlink() { return blink; }
    public InvCleanerModule getInvCleaner() { return invCleaner; }

    public ClientSoundModule getClientSound() { return clientSound; }
    public FakePlayerModule getFakePlayer() { return fakePlayer; }
    public DiscordRpcModule getDiscordRpc() { return discordRpc; }
    public ChatHelperModule getChatHelper() { return chatHelper; }
    public PanicModule getPanic() { return panic; }
    public AutoRespawnModule getAutoRespawn() { return autoRespawn; }
    public ScreenshotProtectorModule getScreenshotProtector() { return screenshotProtector; }
    public AutoLeaveModule getAutoLeave() { return autoLeave; }
    public AutoGGModule getAutoGg() { return autoGg; }
    public AntiAfkModule getAntiAfk() { return antiAfk; }
    public NameProtectModule getNameProtect() { return nameProtect; }
    public AutoEatModule getAutoEat() { return autoEat; }
    public AutoFishModule getAutoFish() { return autoFish; }
    public AutoReconnectModule getAutoReconnect() { return autoReconnect; }
    public NotifierModule getNotifier() { return notifier; }
    public TimerModule getTimer() { return timer; }
    public PingSpoofModule getPingSpoof() { return pingSpoof; }
    public AutoAuthModule getAutoAuth() { return autoAuth; }
    public DeathCoordsModule getDeathCoords() { return deathCoords; }

    public void notifyToggled(Module module) {
        if (PanicManager.isPanicked()) {
            return;
        }
        if (interfaceModule != null && module != interfaceModule) {
            interfaceModule.pushModuleToggle(module);
        }
        if (clientSound != null) {
            clientSound.playToggle(module.isEnabled());
        }
    }

    public boolean dispatchPacketSend(Packet<?> packet) {
        for (Module m : modules) {
            if (m.isEnabled() && m.onPacketSend(packet)) {
                return true;
            }
        }
        return false;
    }

    public boolean dispatchPacketReceive(Packet<?> packet) {
        for (Module m : modules) {
            if (m.isEnabled() && m.onPacketReceive(packet)) {
                return true;
            }
        }
        return false;
    }

    public void dispatchMovementInput(MovementInput input) {
        for (Module m : modules) {
            if (m.isEnabled()) {
                m.onMovementInput(input);
            }
        }
    }

    public PlayerSync dispatchSyncPosition(LocalPlayer player, PlayerSync sync) {
        for (Module m : modules) {
            if (m.isEnabled()) {
                m.onSyncPosition(player, sync);
            }
        }
        return sync;
    }

    public void dispatchSyncPositionPost(LocalPlayer player, PlayerSync sync, boolean positionMatched) {
        for (Module m : modules) {
            if (m.isEnabled()) {
                m.onSyncPositionPost(player, sync, positionMatched);
            }
        }
    }

    public boolean isManualDuel() {
        return killAura != null && killAura.isEnabled() && killAura.neuroSettings().training.teaching();
    }

    private boolean isDuelAssist(Module m) {
        return m == aimAssist || m == triggerBot || m == autoMace || m == maceHelper || m == elytraTarget;
    }

    public void tick(Minecraft mc) {
        ClientLevel curLevel = mc != null ? mc.level : null;
        if (curLevel != lastTickLevel) {
            lastTickLevel = curLevel;
            EntityCache.getInstance().clear();
            SilentRotationManager.reset();
        }
        if (mc == null || curLevel == null || mc.player == null) {
            EntityCache.getInstance().clear();
        } else {
            EntityCache.getInstance().update(mc);
        }
        if (PanicManager.isPanicked()) {
            return;
        }
        boolean manual = isManualDuel();
        if (manual && !wasManualDuel) {
            // Release pending swaps, held actions and aim before sampling, without changing
            // any toggle or saving a different profile. These assists restart on their next tick.
            for (Module m : modules) {
                if (m.isEnabled() && isDuelAssist(m)) m.onDisable();
            }
        }
        wasManualDuel = manual;
        for (Module m : modules) {
            if (manual && isDuelAssist(m)) continue;
            if (m.isEnabled() || (m instanceof EmotesModule em && em.isWheelOpen())) {
                m.onTick(mc);
            }
        }
        KillAuraModule killAura = getKillAura();
        if (killAura != null && !killAura.isEnabled() && killAura.hasPendingReturn()) {
            killAura.tickPendingReturn(mc);
        }
    }

    public void frameUpdate(Minecraft mc, float dt) {
        if (PanicManager.isPanicked()) {
            return;
        }
        boolean manual = isManualDuel();
        for (Module m : modules) {
            if (m.isEnabled() && !(manual && isDuelAssist(m))) {
                m.onFrameUpdate(mc, dt);
            }
        }
    }

    public void renderHud(PulseDrawContext ctx, DeltaTracker deltaTracker, float dt) {
        if (PanicManager.isPanicked()) {
            return;
        }
        float toggleDt = dev.workutadlc.theme.M3ThemeManager.getInstance().animationDelta(dt);
        for (Module m : modules) {
            m.updateToggleAnim(toggleDt);
            if (m.isEnabled() || !m.getToggleAnim().isSettled()
                    || (m instanceof EmotesModule em && em.shouldRenderWheel())) {
                m.onHudRender(ctx, deltaTracker, dt);
            }
        }
    }

    public void renderWorld(WorldRender3D.Context ctx) {
        if (PanicManager.isPanicked()) {
            return;
        }
        for (Module m : modules) {
            if (m.isEnabled() || !m.getToggleAnim().isSettled()) {
                m.onWorldRender(ctx);
            }
        }
    }
}
