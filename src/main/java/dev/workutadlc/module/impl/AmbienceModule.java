package dev.workutadlc.module.impl;

import dev.workutadlc.bind.Bind;
import dev.workutadlc.media.MediaPlayerService;
import dev.workutadlc.module.Category;
import dev.workutadlc.module.Module;
import dev.workutadlc.module.ModuleManager;
import dev.workutadlc.module.setting.BooleanSetting;
import dev.workutadlc.module.setting.ColorSetting;
import dev.workutadlc.module.setting.ModeSetting;
import dev.workutadlc.module.setting.NumberSetting;
import dev.workutadlc.render.ColorUtil;
import dev.workutadlc.render.Draw3D;
import dev.workutadlc.render.WorldRender3D;
import dev.workutadlc.render.anim.SpringAnimation;
import dev.workutadlc.theme.M3ThemeManager;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.server.level.ParticleStatus;
import net.minecraft.client.renderer.fog.FogData;
import net.minecraft.client.renderer.state.LightmapRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.state.level.SkyRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.world.level.material.FogType;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.joml.Vector3fc;
import org.joml.Vector4f;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Render module: unified Ambience controller for GPU procedural volumetric Sky Shaders
 * (Nebula, Aurora, Caustic, Sunset, Cyber Void), custom distance Fog, World Time, Weather & World Color.
 */
public final class AmbienceModule extends Module {
    // Retain the old module id and all manual controls when switching scenes.
    private record Scene(String title, int horizon, int zenith, int ticks, String shader) {}
    private static final List<Scene> SCENES=List.of(
            new Scene("Вручную",0,0,0,""),
            new Scene("Рассвет",0xffffcd9e,0xff547bbe,23400,"Sunset"),
            new Scene("Пыль",0xffedc697,0xff898198,11200,"Sunset"),
            new Scene("Снег",0xffd0e4fa,0xff7289aa,8500,"Aurora"),
            new Scene("Угли",0xffc45a4d,0xff25182e,13400,"Nebula"),
            new Scene("Япония",0xffffb3cc,0xff584299,12600,"Sunset"),
            new Scene("Осень",0xffffcf86,0xff5795be,10900,"Sunset"),
            new Scene("Гроза",0xff647792,0xff18223c,13700,"Nebula"),
            new Scene("Ночь",0xff384a76,0xff090c27,18000,"Nebula"),
            new Scene("Полярное сияние",0xff316080,0xff080c27,18000,"Aurora"),
            new Scene("Золотой час",0xffffb471,0xff524776,12100,"Sunset"),
            new Scene("Высокогорье",0xffc7e7fa,0xff265faf,5200,"Sunset"),
            new Scene("Млечный путь",0xff574976,0xff080922,17700,"Nebula"),
            new Scene("Зима",0xff638dbc,0xff081533,17500,"Aurora"),
            new Scene("Светлячки",0xff395d7a,0xff080e2a,16900,"Nebula"),
            new Scene("Хэллоуин",0xff515977,0xff100f22,18600,"Nebula"),
            new Scene("Золотое поле",0xffffe2b9,0xff658fc1,9500,"Cumulus"),
            new Scene("Альпийский луг",0xffd5e0ed,0xff396eb0,5400,"Cumulus"));
    private final ModeSetting atmosphere=addSetting(new ModeSetting("Atmosphere","Палитра, время и частицы",
            SCENES.stream().map(Scene::title).toList(),"Вручную"));
    private final NumberSetting clouds = addSetting(new NumberSetting(
            "Облачность", "Количество облаков в готовых сценах", 0, 1, .05, .5, ""), () -> !manual());
    private final NumberSetting azimuth = addSetting(new NumberSetting(
            "Направление света", "Положение солнца или луны по горизонту", -180, 180, 5, -25, "°"), () -> !manual());
    private final BooleanSetting meteors = addSetting(new BooleanSetting(
            "Метеоры", "Падающие звёзды в ночном небе", true),
            () -> atmosphere.is("Ночь") || atmosphere.is("Полярное сияние")
                    || atmosphere.is("Зима") || atmosphere.is("Светлячки") || atmosphere.is("Млечный путь") || manual() && shader().equals("Starry Sunset"));
    private final NumberSetting seasonalDensity=addSetting(new NumberSetting(
            "Частицы сезона","Снежинки, пыль, лепестки и искры",0,2,.1,1,"x"),()->in("Пыль","Япония","Осень","Угли","Снег","Зима","Светлячки","Хэллоуин","Гроза"));
    private final BooleanSetting groundCover=addSetting(new BooleanSetting(
            "Покров","Иней, листва, лепестки сакуры, колосья и луговые цветы",true),
            ()->in("Снег","Зима","Осень","Япония","Хэллоуин","Золотое поле","Альпийский луг"));
    final NumberSetting meadow = pct("Густота травы","Колосья или ромашки на открытой траве",76,"Золотое поле","Альпийский луг");
    private boolean in(String... names) {
        for (String name : names) if (atmosphere.is(name)) return true;
        return false;
    }

    private NumberSetting pct(String name, String description, int value, String... modes) {
        return addSetting(new NumberSetting(name, description, 0, 100, 1, value, "%"),
                () -> modes.length == 0 ? !manual() : in(modes));
    }
    static float fraction(NumberSetting value) { return value.getFloat() * .01f; }

    private final NumberSetting haze = pct("Дымка", "Плотность воздуха у горизонта", 50);
    private final NumberSetting tint = pct("Тонировка", "Насыщенность освещения мира", 100);
    private final NumberSetting vignette = pct("Виньетка", "Затемнение по краям экрана", 40);
    final NumberSetting wind = pct("Ветер", "Боковое движение осадков", 30, "Зима","Гроза","Снег","Пыль","Осень","Золотое поле","Альпийский луг");
    final NumberSetting litter = pct("На земле", "Плотность лепестков и листьев", 100,"Осень","Япония","Хэллоуин");
    final NumberSetting drift = pct("У стен", "Сугробы и скопления листьев у препятствий", 50,"Зима","Осень");
    final NumberSetting shade = pct("Холодные тени", "Глубина теней у стен и под кронами", 60,"Зима","Хэллоуин");
    final NumberSetting roof = pct("Под кронами", "Снег под деревьями", 10,"Зима");
    final NumberSetting thickness = pct("Толщина снега", "Высота слоя на поверхности", 30,"Зима");
    final NumberSetting texture = pct("Фактура", "Неоднородность снежного покрова", 50,"Зима");
    final NumberSetting glints = pct("Блёстки", "Мерцание снега в лунном свете", 50,"Зима");
    final NumberSetting caps = pct("Снег на листьях", "Иней на верхушках деревьев", 100,"Зима");
    final NumberSetting ice = pct("Лёд", "Ледяная плёнка на стоячей воде", 85,"Зима");
    final NumberSetting cloudShadow = pct("Тени облаков", "Движение теней по снегу", 100,"Зима");
    final NumberSetting flakes = addSetting(new NumberSetting("Размер снежинок","Размер кристаллов в воздухе",25,200,5,100,"%"),()->in("Зима","Снег"));
    final NumberSetting clumps = pct("Хлопья", "Крупные снежинки вблизи", 25,"Зима","Снег");
    final NumberSetting crystals = pct("Кристаллы", "Доля шестилучевых снежинок", 50,"Зима","Снег");
    final NumberSetting warm = pct("Огоньки", "Тёплые огни на ветвях", 100,"Зима");
    final ColorSetting bulb = addSetting(new ColorSetting("Цвет огоньков","Цвет света на ветвях",0xffffa24a),()->atmosphere.is("Зима"));
    final NumberSetting glow = pct("Свечение", "Радиус ореола вокруг огней", 60,"Зима","Светлячки");
    final NumberSetting lunar = pct("Лунные тени", "Ночное освещение снега", 70,"Зима");
    private final NumberSetting moon = pct("Луна", "Яркость диска и ореола", 60,"Зима","Светлячки","Япония","Ночь","Хэллоуин");
    private final NumberSetting aurora = pct("Сияние", "Световые ленты в небе", 60,"Зима","Полярное сияние","Япония");
    private final NumberSetting rays = pct("Лучи солнца", "Свет сквозь облака", 75,"Рассвет","Осень","Пыль","Золотое поле","Альпийский луг");
    private final NumberSetting raySoft = pct("Рассеивание", "Мягкость лучей", 60,"Рассвет","Осень","Пыль","Золотое поле","Альпийский луг");
    private final ColorSetting rayColor = addSetting(new ColorSetting("Цвет лучей","Тон солнечного света",0xffffad7a),()->in("Рассвет","Осень","Пыль","Золотое поле","Альпийский луг"));
    private final NumberSetting mist = pct("Приземный туман", "Плотность низкого тумана",35,"Рассвет","Хэллоуин","Япония","Золотое поле","Альпийский луг","Лунная долина");
    private final NumberSetting altitude = addSetting(new NumberSetting("Высота дымки","Уровень рассеивания по Y",-64,320,1,76," м"),()->in("Рассвет","Хэллоуин","Япония","Золотое поле","Альпийский луг","Лунная долина"));
    final ColorSetting flower = addSetting(new ColorSetting("Сакура","Цвет лепестков и крон",0xfff6c3d5),()->atmosphere.is("Япония"));
    final NumberSetting blossom = pct("Цветение", "Цветы на деревьях",70,"Япония");
    final NumberSetting flowers = pct("Целые цветы", "Цветки с пятью лепестками",5,"Япония");
    final NumberSetting gusts = pct("Порывы", "Колебания лепестков на ветру",40,"Япония");
    final NumberSetting nearTrees = pct("У деревьев", "Больше лепестков под ветвями",60,"Япония");
    final NumberSetting flies = pct("Светлячки", "Светящиеся точки над травой",50,"Япония","Светлячки");
    final NumberSetting floating = pct("На воде", "Плавающие лепестки",50,"Япония");
    final NumberSetting reflection = pct("Лунная дорожка", "Отражение луны на воде",55,"Япония","Светлячки");
    final NumberSetting variety = pct("Разноцветная листва", "От жёлтого до багряного",70,"Осень");
    final BooleanSetting evergreen = addSetting(new BooleanSetting("Зелёные ели","Сохранять цвет хвои",true),()->atmosphere.is("Осень"));
    final NumberSetting bare = pct("Редкая листва", "Пропуски в цвете крон",25,"Осень");
    final NumberSetting grass = pct("Сухая трава", "Золотистый оттенок травы",40,"Осень");
    final NumberSetting dew = pct("Роса", "Блики на траве",30,"Осень");
    final NumberSetting puddles = pct("Лужи", "Отражения на поверхности",20,"Осень");
    private final BooleanSetting lockNight = addSetting(new BooleanSetting("Вечная ночь","Зафиксировать ночное время",true),()->atmosphere.is("Хэллоуин"));
    private final NumberSetting blue = pct("Синева", "Оттенок ночного света",60,"Хэллоуин");
    final NumberSetting wither = pct("Увядание", "Потемнение крон и травы",70,"Хэллоуин");
    final NumberSetting bats = pct("Летучие мыши", "Силуэты над землёй",45,"Хэллоуин");
    final NumberSetting darkPuddles = pct("Ночные лужи", "Отражения при свете луны",40,"Хэллоуин");
    final NumberSetting darkWet = pct("Сырость", "Блеск земли ночью",45,"Хэллоуин");
    final NumberSetting frequency = pct("Частота молний", "Интервал между разрядами",50,"Гроза","Хэллоуин");
    final NumberSetting nearby = pct("Близкие разряды", "Вероятность молнии поблизости",35,"Гроза","Хэллоуин");
    final NumberSetting flashes = pct("Вспышки", "Яркость молний и подсветки неба",60,"Гроза","Хэллоуин");
    final BooleanSetting rain = addSetting(new BooleanSetting("Дождь","Дождь и круги на земле",true),()->atmosphere.is("Гроза"));
    final NumberSetting wet = pct("Мокрая земля", "Сила отражений после дождя",60,"Гроза");
    private final BooleanSetting noFog = addSetting(new BooleanSetting("Убрать туман","Убрать дымку вдали, кроме тумана в воде и лаве",false));
    public void installFoliage(Minecraft mc) {
        SeasonalFoliage.install(mc, this);
    }

    String foliageScene() {
        return isEnabled() && groundCover.get() ? atmosphere.get() : "";
    }

    private final SeasonalGround season=new SeasonalGround();

    public void invalidateSurface(ClientLevel level, BlockPos pos) {
        season.invalidate(level,pos);
        var rainCore = ModuleManager.getInstance().getRainCore();
        if (rainCore != null) rainCore.invalidateSurface(level, pos);
    }

    public void forgetSurface(ClientLevel level, net.minecraft.world.level.ChunkPos chunk) {
        season.forget(level,chunk);
    }
    // Own only particles created by this module. Never clear vanilla or other mods' effects.
    private final List<Particle> seasonalParticles = new ArrayList<>();
    private WeakReference<ClientLevel> particleLevel = new WeakReference<>(null);

    private void clearSeasonalParticles() {
        for (Particle particle : seasonalParticles) particle.remove();
        seasonalParticles.clear();
        particleLevel.clear();
    }

    private Scene scene() {
        for (Scene p:SCENES) if (p.title.equals(atmosphere.get())) return p;
        return SCENES.getFirst();
    }
    private boolean manual() { return atmosphere.is("Вручную"); }
    private String shader() { return manual()?skyStyle.get():scene().shader; }
    private final BooleanSetting fog = addSetting(new BooleanSetting(
            "Туман", "Custom atmosphere fog color and density", true
    ));
    private final ModeSetting fogPalette = addSetting(new ModeSetting(
            "Палитра тумана", "Можно выбрать оттенок тумана независимо от неба",
            List.of("Как небо", "Цвет клиента", "Свой цвет"), "Как небо"), fog::get);
    private final ColorSetting fogTint = addSetting(new ColorSetting(
            "Цвет тумана", "Оттенок дымки на горизонте", 0xffb5c5df),
            () -> fog.get() && fogPalette.is("Свой цвет"));
    private final BooleanSetting time = addSetting(new BooleanSetting(
            "Время", "Override client world time of day", true
    ));
    private final BooleanSetting ownTime = addSetting(new BooleanSetting("Своё время","Установить время отдельно от сцены",false),()->!manual() && time.get());
    private final BooleanSetting sky = addSetting(new BooleanSetting(
            "Небо", "Custom volumetric GPU sky dome & horizon", true
    ));
    private final BooleanSetting worldColor = addSetting(new BooleanSetting(
            "Цвет мира", "Tint world lighting & ambient colors", true
    ));
    private final ModeSetting skyStyle = addSetting(new ModeSetting(
            "Sky Style", "Volumetric GPU procedural skybox shader",
            List.of("Vanilla", "Nebula", "Aurora", "Caustic", "Sunset", "Cyber Void", "Starry Sunset"), "Nebula"
    ),this::manual);
    private final ModeSetting mode = addSetting(new ModeSetting(
            "Режим", "Ambience color source (Theme or Custom colors)",
            List.of("Theme", "Custom"), "Theme"
    ),this::manual);
    private final ModeSetting scenePalette = addSetting(new ModeSetting(
            "Палитра неба", "Цвет горизонта и верхней части неба в готовой сцене",
            List.of("По сцене", "Цвет клиента", "Свои цвета"), "По сцене"), () -> !manual());
    private boolean customPalette() {
        return manual() ? mode.is("Custom") : scenePalette.is("Свои цвета");
    }
    private final ColorSetting firstColor = addSetting(new ColorSetting(
            "Первый цвет", "Цвет горизонта", 0xFF22E58B
    ), this::customPalette);
    private final ColorSetting secondColor = addSetting(new ColorSetting(
            "Второй цвет", "Цвет верхней части неба", 0xFF8B4DFF
    ), this::customPalette);
    private final NumberSetting intensity = addSetting(new NumberSetting(
            "Интенсивность", "Color tint intensity multiplier", 0.2, 3.0, 0.1, 1.5, "x"
    ));
    private final NumberSetting softness = addSetting(new NumberSetting(
            "Мягкость", "Softness of color blending", 0.0, 1.0, 0.05, 0.4, ""
    ));
    private final NumberSetting coverage = addSetting(new NumberSetting(
            "Покрытие", "Fog density & sky horizon coverage", 0.0, 1.0, 0.05, 0.5, ""
    ));
    private final NumberSetting fogStart = addSetting(new NumberSetting(
            "Fog Start", "Custom fog near start distance", 0.0, 128.0, 2.0, 12.0, "m"
    ));
    private final NumberSetting fogEnd = addSetting(new NumberSetting(
            "Fog End", "Custom fog far end distance", 16.0, 256.0, 4.0, 96.0, "m"
    ));
    private final NumberSetting starDensity = addSetting(new NumberSetting(
            "Star Density", "Sky starfield density multiplier", 0.0, 2.0, 0.1, 1.0, "x"
    ));
    private final NumberSetting speed = addSetting(new NumberSetting(
            "Скорость", "Chroma / Gradient & sky cycle speed multiplier", 0.1, 5.0, 0.1, 1.0, "x"
    ));
    private final ModeSetting downscale = addSetting(new ModeSetting(
            "Даунскейл", "Atmosphere noise detail octaves / pass quality",
            List.of("1x", "2x", "4x"), "1x"
    ));
    private final ModeSetting weather = addSetting(new ModeSetting(
            "Weather", "Override client precipitation weather",
            List.of("Vanilla", "Clear", "Rain", "Thunder"), "Vanilla"
    ),this::manual);
    private final NumberSetting timeOfDay = addSetting(new NumberSetting(
            "Время суток", "Client world time in ticks", 0.0, 24000.0, 250.0, 18000.0, "t"
    ),()->manual() || ownTime.get());
    private final BooleanSetting worldMusic = addSetting(new BooleanSetting(
            "Музыка в мире", "Spawn monumental 3D song lyrics at random world positions around the player", false
    ));
    private final NumberSetting musicDistance = addSetting(new NumberSetting(
            "Дистанция текста", "Base spawn distance of 3D world lyrics", 3.0, 18.0, 0.5, 7.0, "m"
    ), worldMusic::get);
    private final NumberSetting musicScale = addSetting(new NumberSetting(
            "Размер текста", "3D world lyric monument size multiplier", 0.5, 2.5, 0.1, 1.4, "x"
    ), worldMusic::get);
    private final NumberSetting musicDepth = addSetting(new NumberSetting(
            "Объём текста", "3D volumetric extrusion depth layers", 1.0, 8.0, 1.0, 5.0, ""
    ), worldMusic::get);
    private final BooleanSetting musicContext = addSetting(new BooleanSetting(
            "Соседние строки", "Keep previous world lyric lines lingering briefly where they spawned", true
    ), worldMusic::get);

    private static final int MAX_WRAP_WIDTH_PX = 200;
    private static final int MAX_LYRIC_ROWS = 3;
    private static final float LINE_SPACING_PX = 11.5f;
    private static final float BASE_PIXEL_SCALE = 0.044f;
    public static final ScreenRect SAFE_VIEWPORT_NDC = new ScreenRect(-0.86, 0.86, -0.72, 0.84);

    public record ScreenRect(double minX, double maxX, double minY, double maxY) {
        public double width() {
            return maxX - minX;
        }

        public double height() {
            return maxY - minY;
        }

        public boolean isValid() {
            return maxX > minX && maxY > minY;
        }

        public boolean intersects(ScreenRect other) {
            return other != null
                    && minX < other.maxX && maxX > other.minX
                    && minY < other.maxY && maxY > other.minY;
        }

        public boolean isInside(ScreenRect bounds) {
            return bounds != null
                    && minX >= bounds.minX && maxX <= bounds.maxX
                    && minY >= bounds.minY && maxY <= bounds.maxY;
        }
    }

    public record ProjectedBox(ScreenRect ndc, double minVz, double maxVz) {
    }

    public record MeasuredTextBounds(float widthPx, float heightPx, float depthPx, int rowCount) {
    }

    private static final class WorldLyricInstance {
        final String text;
        List<MediaPlayerService.LyricWord> words;
        final Vec3 worldPos;
        final float worldYawDeg;
        final float scaleMul;
        float measuredWidthPx;
        final long spawnMs;
        long fadeOutStartMs = -1L;
        boolean active = true;

        WorldLyricInstance(
                String text, List<MediaPlayerService.LyricWord> words,
                Vec3 worldPos, float worldYawDeg, float scaleMul, float measuredWidthPx, long spawnMs
        ) {
            this.text = text;
            this.words = words;
            this.worldPos = worldPos;
            this.worldYawDeg = worldYawDeg;
            this.scaleMul = scaleMul;
            this.measuredWidthPx = measuredWidthPx;
            this.spawnMs = spawnMs;
        }
    }

    public record SpawnTransform(Vec3 worldPos, float yawDeg, float scaleMul) {
    }

    private long lastSkyStep;
    private double skySeconds;
    private Scene previousScene;
    private long paletteStart;
    private int previousHorizon, previousZenith;
    private float blendProgress = 1;

    private void updatePalette() {
        Scene next = scene();
        long now = System.nanoTime();
        if (previousScene != next) {
            if (previousScene == null || next == SCENES.getFirst() || previousScene == SCENES.getFirst()) {
                previousHorizon = next.horizon;
                previousZenith = next.zenith;
            } else {
                previousHorizon = ColorUtil.lerp(previousHorizon, previousScene.horizon, blendProgress);
                previousZenith = ColorUtil.lerp(previousZenith, previousScene.zenith, blendProgress);
            }
            paletteStart = now;
            previousScene = next;
        }
        float u = Math.clamp((now - paletteStart) / 650_000_000f, 0f, 1f);
        blendProgress = u*u*(3-2*u);
    }
    private final List<WorldLyricInstance> worldLyrics = new ArrayList<>(6);
    private final Vector3f cachedSkyColor = new Vector3f();
    private final Vector4f cachedSunriseColor = new Vector4f();
    private String lastWorldLyricLine = "";
    private int lastSpawnSide = 1;
    private boolean lastWorldMusicState;

    public AmbienceModule() {
        super("ambience", "Atmosphere", "Volumetric GPU sky shaders, custom fog, time, weather & world lighting",
                Category.RENDER, Bind.NONE, false);
    }

    @Override
    protected void onEnable() {
        previousScene = null;
        lastSkyStep = System.nanoTime();
        skySeconds = 0;
        updatePalette();
        if (worldMusic.get()) {
            MediaPlayerService.getInstance().ensureStarted();
        }
    }

    @Override
    protected void onDisable() {
        season.clear();
        clearSeasonalParticles();
        resetWorldMusicState();
        InterfaceModule iface = ModuleManager.getInstance().getInterfaceModule();
        if (iface == null || !iface.isMediaPlayerActive()) {
            MediaPlayerService.getInstance().shutdown();
        }
    }

    private void resetWorldMusicState() {
        worldLyrics.clear();
        lastWorldLyricLine = "";
    }

    public boolean stormScene() { return isEnabled() && atmosphere.is("Гроза"); }
    long stormInterval() { return 18000 - frequency.getInt() * 145L; }

    float lightning(long now) {
        if (!frequency.isVisible() || frequency.getInt() == 0 || flashes.getInt() == 0) return 0;
        long phase = Math.floorMod(now, stormInterval());
        if (phase > 490) return 0;
        // Two brief strokes in one burst. Shared by the sky composite and the world geometry.
        return fraction(flashes) * Math.max(0, Math.max(1 - phase / 220f, .73f - Math.abs(phase - 236) / 340f));
    }

    float rainScale() { return rain.get() ? seasonalDensity.getFloat() : 0; }
    float stormWind() { return fraction(wind); }
    float wetGround() { return fraction(wet); }
    public int reflectionTint() { return isEnabled()?activeColor():0xffaecae2; }

    public boolean isWorldMusicActive() {
        return isEnabled() && worldMusic.get();
    }

    public boolean isFogEnabled() {
        return fog.get() || noFog.get();
    }

    public boolean isTimeEnabled() {
        return time.get() && (!atmosphere.is("Хэллоуин") || lockNight.get() || ownTime.get());
    }

    public boolean isSkyEnabled() {
        return sky.get();
    }

    public boolean isWorldColorEnabled() {
        return worldColor.get();
    }

    public boolean isCustomSkyShaderActive() {
        return isEnabled() && sky.get() && !shader().equals("Vanilla");
    }

    public boolean shouldClearWeather() {
        return isEnabled() && (!manual() || weather.is("Clear"));
    }

    public long getTimeTicks() {
        return manual() || ownTime.get() ? timeOfDay.getInt() : scene().ticks;
    }

    public ModeSetting getModeSetting() {
        return mode;
    }

    public ModeSetting getSkyStyleSetting() {
        return skyStyle;
    }

    @Override
    public void onTick(Minecraft mc) {
        if (scene() != previousScene || (!seasonalParticles.isEmpty()
                && (mc.level != particleLevel.get() || seasonalDensity.getFloat() <= 0))) {
            clearSeasonalParticles();
        }
        updatePalette();
        boolean musicOn = worldMusic.get();
        if (musicOn) {
            MediaPlayerService.getInstance().ensureStarted();
        } else if (lastWorldMusicState) {
            resetWorldMusicState();
            InterfaceModule iface = ModuleManager.getInstance().getInterfaceModule();
            if (iface == null || !iface.isMediaPlayerActive()) {
                MediaPlayerService.getInstance().shutdown();
            }
        }
        lastWorldMusicState = musicOn;

        if (mc.level == null) {
            return;
        }
        if (atmosphere.is("Угли") && mc.player != null && seasonalDensity.getFloat() > 0
                && mc.level.dimension() == net.minecraft.world.level.Level.OVERWORLD) {
            spawnEmbers(mc);
        }
        // Presets leave the server weather intact. RainCore supplies its own precipitation.
        if (!manual()) return;
        String w = weather.get();
        if ("Clear".equals(w)) {
            mc.level.setRainLevel(0.0f);
            mc.level.setThunderLevel(0.0f);
        } else if ("Rain".equals(w)) {
            mc.level.setRainLevel(1.0f);
            mc.level.setThunderLevel(0.0f);
        } else if ("Thunder".equals(w)) {
            mc.level.setRainLevel(1.0f);
            mc.level.setThunderLevel(1.0f);
        }
    }

    private void spawnEmbers(Minecraft mc) {
        ParticleStatus quality = mc.options.particles().get();
        if (quality == ParticleStatus.MINIMAL) {
            clearSeasonalParticles();
            return;
        }
        if (particleLevel.get() != mc.level) particleLevel = new WeakReference<>(mc.level);
        Vec3 eye = mc.gameRenderer.mainCamera().position();
        seasonalParticles.removeIf(p -> !p.isAlive());
        var rng = ThreadLocalRandom.current();
        float rate = seasonalDensity.getFloat() * 2;
        if (quality == ParticleStatus.DECREASED) rate *= .5f;
        int count = (int) (rate + rng.nextFloat());
        for (int i = 0; i < count && seasonalParticles.size() < 384; i++) {
            double x = eye.x + rng.nextDouble(-9, 9);
            double z = eye.z + rng.nextDouble(-9, 9);
            double y = eye.y + rng.nextDouble(-1.45, .4);
            // Keep the sparks away from the first-person hand and watch.
            double dist = eye.distanceToSqr(x, y, z);
            if (dist < 2.25 || dist > 1024) continue;
            BlockPos pos = BlockPos.containing(x, y, z);
            if (!mc.level.hasChunkAt(pos) || !mc.level.canSeeSky(pos)) continue;
            Particle particle = mc.particleEngine.createParticle(ParticleTypes.SMALL_FLAME, x, y, z, .022, .04, .01);
            if (particle != null) seasonalParticles.add(particle);
        }
    }

    public static int computeLiveColor(String modeName, int c1, int c2, double spd, long timeMs, int themePrimary) {
        if ("Custom".equals(modeName) || "Static".equals(modeName)) {
            return c1;
        }
        if ("Theme".equals(modeName)) {
            return themePrimary;
        }
        if ("Gradient".equals(modeName)) {
            float t = (float) (0.5 + 0.5 * Math.sin(timeMs * 0.0012 * spd));
            return ColorUtil.lerp(c1, c2, t);
        }
        // Legacy Chroma fallback
        float hue = (float) ((timeMs * 0.00018 * spd) % 1.0);
        if (hue < 0.0f) hue += 1.0f;
        return hsvToArgb(hue, 0.78f, 0.98f);
    }

    private int activeColor() {
        if (!manual() && scenePalette.is("По сцене")) {
            Scene current = scene();
            return previousScene == current ? ColorUtil.lerp(previousHorizon, current.horizon, blendProgress) : current.horizon;
        }
        if (customPalette()) {
            return firstColor.get();
        }
        return M3ThemeManager.getInstance().getScheme().primary();
    }

    private int activeSecondaryColor() {
        if (!manual() && scenePalette.is("По сцене")) {
            Scene current = scene();
            return previousScene == current ? ColorUtil.lerp(previousZenith, current.zenith, blendProgress) : current.zenith;
        }
        if (customPalette()) {
            return secondColor.get();
        }
        return M3ThemeManager.getInstance().getScheme().tertiary();
    }

    /**
     * Resolves cached equirectangular GPU sky texture dimensions from the Downscale setting.
     */
    public static int[] resolveSkyCacheDimensions(String downscaleMode) {
        if ("4x".equals(downscaleMode)) {
            return new int[]{256, 128};
        }
        if ("2x".equals(downscaleMode)) {
            return new int[]{448, 224};
        }
        return new int[]{640, 320};
    }

    public static long resolveSkyCacheIntervalNanos(double speedSetting) {
        return speedSetting >= 2.0 ? 22_000_000L : 33_333_333L;
    }

    public static boolean shouldRebakeSkyCache(
            boolean hasCache,
            int cachedW,
            int cachedH,
            int targetW,
            int targetH,
            int cachedHash,
            int currentHash,
            long elapsedNanos,
            long intervalNanos
    ) {
        return !hasCache
                || cachedW != targetW
                || cachedH != targetH
                || cachedHash != currentHash
                || elapsedNanos >= intervalNanos
                || elapsedNanos < 0L;
    }

    public int getSkyCacheWidth() {
        return resolveSkyCacheDimensions(downscale.get())[0];
    }

    public int getSkyCacheHeight() {
        return resolveSkyCacheDimensions(downscale.get())[1];
    }

    public long getSkyCacheIntervalNanos() {
        return resolveSkyCacheIntervalNanos(speed.get());
    }

    public int getSkyBakeConfigHash() {
        int h = 31*shader().hashCode()+Float.floatToIntBits(softness.getFloat());
        h=31*h+mode.get().hashCode();
        h=31*h+atmosphere.get().hashCode();
        h=31*h+Float.floatToIntBits(clouds.getFloat());
        h=31*h+azimuth.getInt();
        h=31*h+moon.getInt();
        h=31*h+aurora.getInt();
        h=31*h+rays.getInt();
        h=31*h+raySoft.getInt();
        h=31*h+rayColor.get();
        h = 31 * h + activeColor();
        h = 31 * h + activeSecondaryColor();
        h = 31 * h + Float.floatToIntBits(intensity.getFloat());
        h = 31 * h + Float.floatToIntBits(coverage.getFloat());
        h = 31 * h + downscale.get().hashCode();
        return h;
    }

    public int getWorldColorSignature() {
        boolean active = isEnabled() && worldColor.get();
        if (!active) {
            return 0;
        }
        int h = 1;
        h = 31 * h + activeColor();
        h = 31 * h + activeSecondaryColor();
        h = 31 * h + tint.getInt();
        h = 31 * h + blue.getInt();
        h = 31 * h + shade.getInt();
        h = 31 * h + Float.floatToIntBits(coverage.getFloat());
        h = 31 * h + Float.floatToIntBits(intensity.getFloat());
        h = 31 * h + Float.floatToIntBits(softness.getFloat());
        return h;
    }

    /**
     * Fills the DynamicTransforms fields for {@code workutadlc_sky.vsh/.fsh} and {@code workutadlc_sky_bake.fsh}.
     */
    public void populateSkyUniforms(Vector4f colorModulatorOut, Vector3f modelOffsetOut, Matrix4f packedTexMatOut) {
        boolean twilight=shader().equals("Starry Sunset") && !mode.is("Custom");
        int prim = twilight ? 0xfff9a4a8 : activeColor();
        int sec = twilight ? 0xff524883 : activeSecondaryColor();
        int hor = rays.isVisible() ? rayColor.get() : ColorUtil.lerp(prim, sec, 0.5f);

        float cov = Mth.clamp(coverage.getFloat(), 0.0f, 1.0f);
        float opacity = Mth.clamp(0.45f + cov * 0.55f, 0.2f, 1.0f);
        if (shader().equals("Starry Sunset")) opacity=.89f+.11f*cov;
        if (!manual()) opacity=1;
        colorModulatorOut.set(
                ColorUtil.red(prim) / 255.0f,
                ColorUtil.green(prim) / 255.0f,
                ColorUtil.blue(prim) / 255.0f,
                opacity
        );

        // Integrate speed so dragging the slider never jumps to a different sky.
        long now = System.nanoTime();
        skySeconds += Math.clamp((now - lastSkyStep) * 1e-9, 0.0, .25) * speed.getFloat();
        lastSkyStep = now;
        float elapsedSec = (float)skySeconds;
        float modeIdx = switch (shader()) {
            case "Aurora" -> 1.0f;
            case "Caustic" -> 2.0f;
            case "Sunset" -> 3.0f;
            case "Cyber Void" -> 4.0f;
            case "Starry Sunset" -> 5.0f;
            default -> 0.0f; // Nebula
        };
        float inten = Mth.clamp(intensity.getFloat(), 0.25f, 3.0f);
        if (!manual()) modeIdx=5+SCENES.indexOf(scene());
        modelOffsetOut.set(elapsedSec, modeIdx, inten);

        float octaves = switch (downscale.get()) {
            case "4x" -> 2.0f;
            case "2x" -> 3.0f;
            default -> 4.0f;
        };

        packedTexMatOut.identity();
        packedTexMatOut.m00(ColorUtil.red(sec) / 255.0f);
        packedTexMatOut.m01(ColorUtil.green(sec) / 255.0f);
        packedTexMatOut.m02(ColorUtil.blue(sec) / 255.0f);
        packedTexMatOut.m03(starDensity.getFloat());

        packedTexMatOut.m10(ColorUtil.red(hor) / 255.0f);
        packedTexMatOut.m11(ColorUtil.green(hor) / 255.0f);
        packedTexMatOut.m12(ColorUtil.blue(hor) / 255.0f);
        packedTexMatOut.m13(octaves);
        packedTexMatOut.m20(manual() ? cov : clouds.getFloat());
        packedTexMatOut.m22((float)Math.toRadians(azimuth.getFloat()));
        packedTexMatOut.m23(meteors.get() ? 1f : 0f);
        packedTexMatOut.m21(softness.getFloat());
        packedTexMatOut.m30(moon.isVisible() ? fraction(moon) : .6f);
        packedTexMatOut.m31(aurora.isVisible() ? fraction(aurora) : .6f);
        packedTexMatOut.m32(rays.isVisible() ? fraction(rays) : lightning(System.currentTimeMillis()));
        packedTexMatOut.m33(raySoft.isVisible() ? fraction(raySoft) : .6f);
    }

    public void applyFog(FogData data) {
        applyFog(data, null);
    }

    public void applyFog(FogData data, Camera camera) {
        if (!isEnabled() || !isFogEnabled() || data == null) {
            return;
        }
        if (camera != null && camera.getFluidInCamera() != FogType.NONE) {
            return;
        }
        float cov = Mth.clamp(coverage.getFloat(), 0.0f, 1.0f);
        if (noFog.get()) {
            data.environmentalStart = data.renderDistanceStart = 4096f;
            data.environmentalEnd = data.renderDistanceEnd = data.skyEnd = data.cloudEnd = 8192f;
            return;
        }
        float startDist = fogStart.getFloat();
        float endDist = Math.max(startDist + 4.0f, fogEnd.getFloat());
        if (!manual()) {
            float density = fraction(haze) - .5f;
            if (mist.isVisible() && camera != null) {
                float low = Math.clamp((altitude.getFloat() + 16f - (float)camera.position().y()) / 32f, 0f, 1f);
                density += low * fraction(mist) * .56f;
            }
            endDist = Math.max(startDist + 4f, endDist * (1f - .8f * density));
        }
        // Override atmospheric/weather fog directly so rain never pulls fog closer (-160m vanilla offset)
        data.environmentalStart = startDist;
        data.environmentalEnd = endDist;
        data.renderDistanceStart = startDist;
        data.renderDistanceEnd = endDist;
        data.skyEnd = Math.max(endDist * 1.35f, 48.0f);
        data.cloudEnd = Math.max(endDist * 1.35f, 48.0f);

        int col = switch (fogPalette.get()) {
            case "Свой цвет" -> fogTint.get();
            case "Цвет клиента" -> M3ThemeManager.getInstance().getScheme().primary();
            default -> sky.get() && shader().equals("Starry Sunset") && !mode.is("Custom") ? 0xffffc1a6 : activeColor();
        };
        float r = ColorUtil.red(col) / 255.0f;
        float g = ColorUtil.green(col) / 255.0f;
        float b = ColorUtil.blue(col) / 255.0f;
        float blend = Mth.clamp((0.35f + (1.0f - softness.getFloat()) * 0.40f) * (intensity.getFloat() / 1.5f), 0.10f, 0.96f);

        if (!manual()) blend = .68f + cov * .25f;
        if (data.color == null) {
            data.color = new Vector4f(r, g, b, 1.0f);
        } else {
            data.color.x = Mth.lerp(blend, data.color.x, r);
            data.color.y = Mth.lerp(blend, data.color.y, g);
            data.color.z = Mth.lerp(blend, data.color.z, b);
        }
    }

    public void applySky(SkyRenderState state) {
        if (!isEnabled() || !sky.get() || state == null) {
            return;
        }
        int col = shader().equals("Starry Sunset") && !mode.is("Custom") ? 0xffffc1a6 : activeColor();
        float inten = Mth.clamp(intensity.getFloat() * 0.55f, 0.25f, 1.35f);
        float r = Mth.clamp((ColorUtil.red(col) / 255.0f) * inten, 0.0f, 1.0f);
        float g = Mth.clamp((ColorUtil.green(col) / 255.0f) * inten, 0.0f, 1.0f);
        float b = Mth.clamp((ColorUtil.blue(col) / 255.0f) * inten, 0.0f, 1.0f);
        float blend = Mth.clamp(0.45f + coverage.getFloat() * 0.50f, 0.2f, 0.95f);

        Vector3fc baseSky = state.skyColor != null ? state.skyColor : cachedSkyColor.set(0.2f, 0.35f, 0.7f);
        cachedSkyColor.set(
                Mth.lerp(blend, baseSky.x(), r),
                Mth.lerp(blend, baseSky.y(), g),
                Mth.lerp(blend, baseSky.z(), b)
        );
        state.skyColor = cachedSkyColor;
        cachedSunriseColor.set(r, g, b,
                Mth.clamp(0.45f + (1.0f - softness.getFloat()) * 0.45f, 0.2f, 0.95f));
        state.sunriseAndSunsetColor = cachedSunriseColor;
        state.starBrightness = Math.max(state.starBrightness, 0.65f * coverage.getFloat() * starDensity.getFloat());
    }

    public void applyWorldLightmap(LightmapRenderState state) {
        if (!isEnabled() || !worldColor.get() || state == null) {
            return;
        }
        int col = activeColor();
        float tr = ColorUtil.red(col) / 255.0f;
        float tg = ColorUtil.green(col) / 255.0f;
        float tb = ColorUtil.blue(col) / 255.0f;

        float strength = Mth.clamp((0.25f + coverage.getFloat() * 0.40f) * (intensity.getFloat() / 1.5f)
                * (1.0f - softness.getFloat() * 0.35f), 0.08f, 0.85f);

        // Keep the shadows readable while giving the skylight the colour of the sky dome.
        if (!manual()) {
            strength *= fraction(tint);
            int light = ColorUtil.lerp(col, activeSecondaryColor(), .30f);
            if (atmosphere.is("Хэллоуин")) {
                light = ColorUtil.lerp(light, 0xff4c76d1, fraction(blue));
                light = ColorUtil.lerp(light, 0xff141e43, fraction(shade) * .68f);
            }
            tr = ColorUtil.red(light)/255f;
            tg = ColorUtil.green(light)/255f;
            tb = ColorUtil.blue(light)/255f;
        }
        state.skyLightColor = blendVec(state.skyLightColor, tr, tg, tb, strength);
        state.ambientColor = blendVec(state.ambientColor, tr, tg, tb, strength * 0.75f);
        state.blockLightTint = blendVec(state.blockLightTint, tr, tg, tb, strength * 0.18f);
    }

    private static Vector3fc blendVec(Vector3fc src, float tr, float tg, float tb, float t) {
        if (src == null) {
            return new Vector3f(tr, tg, tb);
        }
        return new Vector3f(
                Mth.lerp(t, src.x(), tr),
                Mth.lerp(t, src.y(), tg),
                Mth.lerp(t, src.z(), tb)
        );
    }

    private static int hsvToArgb(float h, float s, float v) {
        float h6 = (h - (float) Math.floor(h)) * 6.0f;
        int sector = (int) Math.floor(h6);
        float f = h6 - sector;
        float p = v * (1.0f - s);
        float q = v * (1.0f - s * f);
        float t = v * (1.0f - s * (1.0f - f));
        float r, g, b;
        switch (sector % 6) {
            case 0 -> { r = v; g = t; b = p; }
            case 1 -> { r = q; g = v; b = p; }
            case 2 -> { r = p; g = v; b = t; }
            case 3 -> { r = p; g = q; b = v; }
            case 4 -> { r = t; g = p; b = v; }
            default -> { r = v; g = p; b = q; }
        }
        return ColorUtil.argb(255, Math.round(r * 255.0f), Math.round(g * 255.0f), Math.round(b * 255.0f));
    }

    // ---- Volumetric 3D "Музыка в мире" (Music in World) ----

    public static Vector3f computeCameraForward(Quaternionf orientation) {
        Vector3f forward = new Vector3f(0.0f, 0.0f, -1.0f);
        if (orientation != null) {
            forward.rotate(orientation);
        }
        if (forward.lengthSquared() > 1e-6f) {
            forward.normalize();
        }
        return forward;
    }

    public static Vec3 computeTargetLyricAnchor(
            Vec3 camPos, Quaternionf camOrientation, double distance, double verticalOffset
    ) {
        if (camPos == null) {
            return Vec3.ZERO;
        }
        Vector3f forward = computeCameraForward(camOrientation);
        Vector3f up = new Vector3f(0.0f, 1.0f, 0.0f);
        if (camOrientation != null) {
            up.rotate(camOrientation);
        }
        return new Vec3(
                camPos.x + forward.x * distance + up.x * verticalOffset,
                camPos.y + forward.y * distance + up.y * verticalOffset,
                camPos.z + forward.z * distance + up.z * verticalOffset
        );
    }

    /**
     * Computes a random fixed world-space spawn transform in front of the player
     * (horizontal spread around camera gaze, elevated above ground, upright facing player).
     */
    public static SpawnTransform computeRandomLyricSpawn(
            Vec3 camPos,
            Quaternionf camOrientation,
            double baseDistance,
            double angleOffsetDeg,
            double distFactor,
            double verticalOffset,
            double yawSlantDeg,
            float scaleMul
    ) {
        if (camPos == null) {
            return new SpawnTransform(Vec3.ZERO, 0.0f, scaleMul);
        }
        Vector3f forward = computeCameraForward(camOrientation);
        double fx = forward.x;
        double fz = forward.z;
        double fLen = Math.hypot(fx, fz);
        if (fLen < 1e-4) {
            fx = 0.0;
            fz = -1.0;
        } else {
            fx /= fLen;
            fz /= fLen;
        }
        double angRad = Math.toRadians(angleOffsetDeg);
        double cos = Math.cos(angRad);
        double sin = Math.sin(angRad);
        // Rotate horizontal forward around Y: (x*cos + z*sin, z*cos - x*sin)
        double dirX = fx * cos + fz * sin;
        double dirZ = -fx * sin + fz * cos;
        double dist = Math.max(2.0, baseDistance * distFactor);
        Vec3 worldPos = new Vec3(
                camPos.x + dirX * dist,
                camPos.y + verticalOffset,
                camPos.z + dirZ * dist
        );
        // Upright yaw whose local +Z points directly toward camPos (+ slight natural slant)
        double toCamX = camPos.x - worldPos.x;
        double toCamZ = camPos.z - worldPos.z;
        float facingYaw = (float) Math.toDegrees(Math.atan2(toCamX, toCamZ)) + (float) yawSlantDeg;
        return new SpawnTransform(worldPos, Mth.wrapDegrees(facingYaw), scaleMul);
    }

    public static double[] extractFrustumTangents(
            Matrix4f proj, float fallbackFovDeg, int winW, int winH
    ) {
        if (proj != null && Math.abs(proj.m33()) < 0.01f
                && Math.abs(proj.m00()) > 1e-4f && Math.abs(proj.m11()) > 1e-4f) {
            double tanHalfH = Mth.clamp(1.0 / Math.abs(proj.m00()), 0.30, 3.5);
            double tanHalfV = Mth.clamp(1.0 / Math.abs(proj.m11()), 0.20, 2.5);
            return new double[]{tanHalfH, tanHalfV};
        }
        double fovDeg = Mth.clamp(fallbackFovDeg, 30.0f, 140.0f);
        double aspect = (winW > 0 && winH > 0) ? (double) winW / winH : (16.0 / 9.0);
        double tanHalfV = Math.tan(Math.toRadians(fovDeg * 0.5));
        double tanHalfH = tanHalfV * aspect;
        return new double[]{tanHalfH, tanHalfV};
    }

    public static ScreenRect projectTextBoxToNdc(
            Vec3 worldPos,
            float yawDeg,
            double halfW,
            double halfH,
            double halfD,
            Vec3 camPos,
            Vector3f camRight,
            Vector3f camUp,
            Vector3f camForward,
            double tanHalfH,
            double tanHalfV
    ) {
        if (worldPos == null || camPos == null || camRight == null || camUp == null || camForward == null
                || tanHalfH <= 1e-5 || tanHalfV <= 1e-5) {
            return null;
        }
        double yawRad = Math.toRadians(yawDeg);
        double rightX = Math.cos(yawRad);
        double rightZ = -Math.sin(yawRad);
        double normX = Math.sin(yawRad);
        double normZ = Math.cos(yawRad);

        double baseX = worldPos.x - camPos.x;
        double baseY = worldPos.y - camPos.y;
        double baseZ = worldPos.z - camPos.z;

        double minX = Double.POSITIVE_INFINITY;
        double maxX = Double.NEGATIVE_INFINITY;
        double minY = Double.POSITIVE_INFINITY;
        double maxY = Double.NEGATIVE_INFINITY;

        for (int sx = -1; sx <= 1; sx += 2) {
            for (int sy = -1; sy <= 1; sy += 2) {
                for (int sz = -1; sz <= 1; sz += 2) {
                    double dx = baseX + rightX * (sx * halfW) + normX * (sz * halfD);
                    double dy = baseY + (sy * halfH);
                    double dz = baseZ + rightZ * (sx * halfW) + normZ * (sz * halfD);

                    double vx = dx * camRight.x + dy * camRight.y + dz * camRight.z;
                    double vy = dx * camUp.x + dy * camUp.y + dz * camUp.z;
                    double vz = dx * camForward.x + dy * camForward.y + dz * camForward.z;
                    if (vz <= 0.4) {
                        return null;
                    }
                    double ndcX = vx / (vz * tanHalfH);
                    double ndcY = vy / (vz * tanHalfV);
                    if (ndcX < minX) minX = ndcX;
                    if (ndcX > maxX) maxX = ndcX;
                    if (ndcY < minY) minY = ndcY;
                    if (ndcY > maxY) maxY = ndcY;
                }
            }
        }
        return new ScreenRect(minX, maxX, minY, maxY);
    }

    public static ProjectedBox projectAabbToNdc(
            double minX, double minY, double minZ,
            double maxX, double maxY, double maxZ,
            Vec3 camPos,
            Vector3f camRight,
            Vector3f camUp,
            Vector3f camForward,
            double tanHalfH,
            double tanHalfV,
            double ndcPadding
    ) {
        if (camPos == null || camRight == null || camUp == null || camForward == null
                || tanHalfH <= 1e-5 || tanHalfV <= 1e-5) {
            return null;
        }
        double nMinX = Double.POSITIVE_INFINITY;
        double nMaxX = Double.NEGATIVE_INFINITY;
        double nMinY = Double.POSITIVE_INFINITY;
        double nMaxY = Double.NEGATIVE_INFINITY;
        double minVz = Double.POSITIVE_INFINITY;
        double maxVz = Double.NEGATIVE_INFINITY;

        for (int ix = 0; ix < 2; ix++) {
            double wx = (ix == 0 ? minX : maxX) - camPos.x;
            for (int iy = 0; iy < 2; iy++) {
                double wy = (iy == 0 ? minY : maxY) - camPos.y;
                for (int iz = 0; iz < 2; iz++) {
                    double wz = (iz == 0 ? minZ : maxZ) - camPos.z;
                    double vx = wx * camRight.x + wy * camRight.y + wz * camRight.z;
                    double vy = wx * camUp.x + wy * camUp.y + wz * camUp.z;
                    double vz = wx * camForward.x + wy * camForward.y + wz * camForward.z;
                    if (vz < minVz) minVz = vz;
                    if (vz > maxVz) maxVz = vz;

                    double safeVz = Math.max(0.20, vz);
                    double ndcX = vx / (safeVz * tanHalfH);
                    double ndcY = vy / (safeVz * tanHalfV);
                    if (ndcX < nMinX) nMinX = ndcX;
                    if (ndcX > nMaxX) nMaxX = ndcX;
                    if (ndcY < nMinY) nMinY = ndcY;
                    if (ndcY > nMaxY) nMaxY = ndcY;
                }
            }
        }
        if (maxVz <= 0.15) {
            return null;
        }
        ScreenRect padded = new ScreenRect(
                Mth.clamp(nMinX - ndcPadding, -1.5, 1.5),
                Mth.clamp(nMaxX + ndcPadding, -1.5, 1.5),
                Mth.clamp(nMinY - ndcPadding, -1.5, 1.5),
                Mth.clamp(nMaxY + ndcPadding, -1.5, 1.5)
        );
        if (!padded.intersects(new ScreenRect(-1.0, 1.0, -1.0, 1.0))) {
            return null;
        }
        return new ProjectedBox(padded, Math.max(0.0, minVz), maxVz);
    }

    private static double computeZoneFitScale(
            ScreenRect zone,
            double depth,
            double tanHalfH,
            double tanHalfV,
            double worldW,
            double worldH
    ) {
        if (zone == null || !zone.isValid()) {
            return 0.0;
        }
        double fitX = (0.92 * zone.width() * depth * tanHalfH) / Math.max(0.05, worldW);
        double fitY = (0.90 * zone.height() * depth * tanHalfV) / Math.max(0.05, worldH);
        return Math.min(fitX, fitY);
    }

    public static SpawnTransform computeFittedLyricSpawn(
            Vec3 camPos,
            Quaternionf camOrientation,
            double tanHalfH,
            double tanHalfV,
            double baseDistance,
            float basePixelScale,
            double textWidthPx,
            double textHeightPx,
            double textDepthPx,
            ProjectedBox playerExclusion,
            int preferredSide,
            double zoneRoll,
            double distRoll,
            double posXRoll,
            double posYRoll,
            double slantRoll,
            double scaleRoll
    ) {
        if (camPos == null) {
            return new SpawnTransform(Vec3.ZERO, 0.0f, 1.0f);
        }
        Vector3f camRight = new Vector3f(1.0f, 0.0f, 0.0f);
        Vector3f camUp = new Vector3f(0.0f, 1.0f, 0.0f);
        if (camOrientation != null) {
            camRight.rotate(camOrientation);
            camUp.rotate(camOrientation);
        }
        if (camRight.lengthSquared() > 1e-6f) camRight.normalize();
        if (camUp.lengthSquared() > 1e-6f) camUp.normalize();
        Vector3f camForward = computeCameraForward(camOrientation);

        double safeTanH = Math.max(0.25, tanHalfH);
        double safeTanV = Math.max(0.18, tanHalfV);

        double d = Math.max(2.6, baseDistance * Mth.lerp(distRoll, 0.90, 1.22));
        if (playerExclusion != null) {
            d = Math.max(d, Math.max(baseDistance * 0.95, playerExclusion.maxVz() + 1.8));
        }

        double worldW1 = Math.max(0.10, textWidthPx * basePixelScale);
        double worldH1 = Math.max(0.10, textHeightPx * basePixelScale + 0.16);
        float targetScaleMul = (float) Mth.lerp(scaleRoll, 0.92, 1.12);

        List<ScreenRect> candidates = new ArrayList<>(4);
        if (playerExclusion != null) {
            ScreenRect ex = playerExclusion.ndc();
            double sideMinY = Math.max(SAFE_VIEWPORT_NDC.minY, -0.42);
            ScreenRect leftZone = new ScreenRect(SAFE_VIEWPORT_NDC.minX, Math.min(SAFE_VIEWPORT_NDC.maxX, ex.minX), sideMinY, SAFE_VIEWPORT_NDC.maxY);
            ScreenRect rightZone = new ScreenRect(Math.max(SAFE_VIEWPORT_NDC.minX, ex.maxX), SAFE_VIEWPORT_NDC.maxX, sideMinY, SAFE_VIEWPORT_NDC.maxY);
            ScreenRect aboveZone = new ScreenRect(SAFE_VIEWPORT_NDC.minX, SAFE_VIEWPORT_NDC.maxX, Math.max(SAFE_VIEWPORT_NDC.minY, ex.maxY), SAFE_VIEWPORT_NDC.maxY);
            ScreenRect belowZone = new ScreenRect(SAFE_VIEWPORT_NDC.minX, SAFE_VIEWPORT_NDC.maxX, SAFE_VIEWPORT_NDC.minY, Math.min(SAFE_VIEWPORT_NDC.maxY, ex.minY));

            ScreenRect primarySide = preferredSide < 0 ? leftZone : rightZone;
            ScreenRect oppositeSide = preferredSide < 0 ? rightZone : leftZone;
            if (zoneRoll < 0.22) {
                candidates.add(aboveZone);
                candidates.add(primarySide);
                candidates.add(oppositeSide);
                candidates.add(belowZone);
            } else {
                candidates.add(primarySide);
                candidates.add(oppositeSide);
                candidates.add(aboveZone);
                candidates.add(belowZone);
            }
        } else {
            ScreenRect leftHalf = new ScreenRect(SAFE_VIEWPORT_NDC.minX, 0.20, -0.30, 0.80);
            ScreenRect rightHalf = new ScreenRect(-0.20, SAFE_VIEWPORT_NDC.maxX, -0.30, 0.80);
            ScreenRect prefHalf = preferredSide < 0 ? leftHalf : rightHalf;
            if (computeZoneFitScale(prefHalf, d, safeTanH, safeTanV, worldW1, worldH1) >= 0.78) {
                candidates.add(prefHalf);
            }
            candidates.add(SAFE_VIEWPORT_NDC);
        }

        ScreenRect chosenZone = null;
        double bestFit = -1.0;
        double minAcceptableFit = playerExclusion != null ? 0.72 : 0.78;
        for (ScreenRect cand : candidates) {
            if (cand != null && cand.width() > 0.14 && cand.height() > 0.12) {
                double fit = computeZoneFitScale(cand, d, safeTanH, safeTanV, worldW1, worldH1);
                if (fit >= minAcceptableFit) {
                    chosenZone = cand;
                    bestFit = fit;
                    break;
                }
                if (fit > bestFit) {
                    chosenZone = cand;
                    bestFit = fit;
                }
            }
        }
        if (chosenZone == null) {
            chosenZone = SAFE_VIEWPORT_NDC;
            bestFit = computeZoneFitScale(chosenZone, d, safeTanH, safeTanV, worldW1, worldH1);
        }
        if (bestFit < 0.85) {
            double pushedD = Math.min(16.0, Math.max(d, baseDistance * 1.45));
            if (pushedD > d) {
                d = pushedD;
                bestFit = computeZoneFitScale(chosenZone, d, safeTanH, safeTanV, worldW1, worldH1);
            }
        }

        float scaleMul = Math.max(0.24f, (float) Math.min(targetScaleMul, bestFit * 0.96));
        double estHalfW = 0.5 * textWidthPx * basePixelScale * scaleMul;
        double estHalfH = 0.5 * textHeightPx * basePixelScale * scaleMul + 0.08;
        double insetX = Math.min(chosenZone.width() * 0.48, (estHalfW * 1.08) / (d * safeTanH));
        double insetY = Math.min(chosenZone.height() * 0.48, (estHalfH * 1.08) / (d * safeTanV));
        double uMinX = chosenZone.minX + insetX;
        double uMaxX = chosenZone.maxX - insetX;
        double uMinY = chosenZone.minY + insetY;
        double uMaxY = chosenZone.maxY - insetY;

        double cx = uMinX <= uMaxX ? Mth.lerp(posXRoll, uMinX, uMaxX) : 0.5 * (chosenZone.minX + chosenZone.maxX);
        double cy = uMinY <= uMaxY ? Mth.lerp(posYRoll, uMinY, uMaxY) : 0.5 * (chosenZone.minY + chosenZone.maxY);

        double yawSlant = -(cx >= 0.0 ? 1.0 : -1.0) * Mth.lerp(slantRoll, 1.5, 6.0);
        Vec3 worldPos = Vec3.ZERO;
        float yawDeg = 0.0f;

        for (int iter = 0; iter < 10; iter++) {
            worldPos = new Vec3(
                    camPos.x + camForward.x * d + camRight.x * (cx * d * safeTanH) + camUp.x * (cy * d * safeTanV),
                    camPos.y + camForward.y * d + camRight.y * (cx * d * safeTanH) + camUp.y * (cy * d * safeTanV),
                    camPos.z + camForward.z * d + camRight.z * (cx * d * safeTanH) + camUp.z * (cy * d * safeTanV)
            );
            double toCamX = camPos.x - worldPos.x;
            double toCamZ = camPos.z - worldPos.z;
            double baseYaw = Math.hypot(toCamX, toCamZ) > 0.25
                    ? Math.toDegrees(Math.atan2(toCamX, toCamZ))
                    : Math.toDegrees(Math.atan2(-camRight.z, camRight.x));
            yawDeg = Mth.wrapDegrees((float) (baseYaw + yawSlant));

            double curPixelScale = basePixelScale * scaleMul;
            double halfW = 0.5 * textWidthPx * curPixelScale;
            double halfH = 0.5 * textHeightPx * curPixelScale + 0.08;
            double halfD = 0.5 * textDepthPx * curPixelScale;

            ScreenRect box = projectTextBoxToNdc(
                    worldPos, yawDeg, halfW, halfH, halfD,
                    camPos, camRight, camUp, camForward, safeTanH, safeTanV
            );
            boolean insideSafe = box != null && box.isInside(SAFE_VIEWPORT_NDC);
            boolean clearPlayer = playerExclusion == null || (box != null && !box.intersects(playerExclusion.ndc()));
            if (insideSafe && clearPlayer) {
                break;
            }
            if (iter == 9) {
                break;
            }

            if (box == null) {
                scaleMul = Math.max(0.20f, scaleMul * 0.84f);
                yawSlant = 0.0;
                cx = 0.5 * (chosenZone.minX + chosenZone.maxX);
                cy = 0.5 * (chosenZone.minY + chosenZone.maxY);
                continue;
            }

            double overLeft = chosenZone.minX - box.minX;
            double overRight = box.maxX - chosenZone.maxX;
            double overBottom = chosenZone.minY - box.minY;
            double overTop = box.maxY - chosenZone.maxY;

            if ((overLeft > 0.0 && overRight > 0.0) || (overBottom > 0.0 && overTop > 0.0)) {
                scaleMul = Math.max(0.20f, scaleMul * 0.84f);
                yawSlant = 0.0;
                cx = 0.5 * (chosenZone.minX + chosenZone.maxX);
                cy = 0.5 * (chosenZone.minY + chosenZone.maxY);
            } else {
                double shiftX = 0.0;
                if (overLeft > 0.0) shiftX += overLeft * 1.08;
                if (overRight > 0.0) shiftX -= overRight * 1.08;
                double shiftY = 0.0;
                if (overBottom > 0.0) shiftY += overBottom * 1.08;
                if (overTop > 0.0) shiftY -= overTop * 1.08;
                if (Math.abs(shiftX) < 1e-4 && Math.abs(shiftY) < 1e-4) {
                    scaleMul = Math.max(0.20f, scaleMul * 0.86f);
                    yawSlant = 0.0;
                } else {
                    cx = Mth.clamp(cx + shiftX, chosenZone.minX, chosenZone.maxX);
                    cy = Mth.clamp(cy + shiftY, chosenZone.minY, chosenZone.maxY);
                    if (iter >= 4) {
                        scaleMul = Math.max(0.20f, scaleMul * 0.88f);
                        yawSlant = 0.0;
                    }
                }
            }
        }
        return new SpawnTransform(worldPos, Mth.wrapDegrees(yawDeg), scaleMul);
    }

    public static int computeExtrusionLayerColor(
            int primaryCol, int secondaryCol, int layerIndex, int totalLayers, float alpha
    ) {
        if (layerIndex <= 0 || totalLayers <= 0) {
            return ColorUtil.scaleAlpha(ColorUtil.lerp(0xFFFFFFFF, primaryCol, 0.16f), alpha);
        }
        float u = Mth.clamp(layerIndex / (float) totalLayers, 0.0f, 1.0f);
        int grad = ColorUtil.lerp(primaryCol, secondaryCol, u * 0.78f);
        int shaded = ColorUtil.lerp(grad, 0xFF0A0612, 0.18f + 0.54f * u);
        return ColorUtil.scaleAlpha(shaded, alpha * (0.94f - 0.18f * u));
    }

    /**
     * Computes volumetric extrusion color for a single word based on its karaoke progress:
     * active word glows bright luminous white+primary, sung word stays crisp, upcoming stays muted.
     */
    public static int computeWordExtrusionColor(
            int primaryCol, int secondaryCol, int layerIndex, int totalLayers, float wordProgress, float alpha
    ) {
        if (wordProgress < 0.0f) {
            float dimAlpha = alpha * 0.36f;
            if (layerIndex <= 0 || totalLayers <= 0) {
                return ColorUtil.scaleAlpha(ColorUtil.lerp(0xFFC8C2D6, primaryCol, 0.25f), dimAlpha);
            }
            float u = Mth.clamp(layerIndex / (float) totalLayers, 0.0f, 1.0f);
            int dark = ColorUtil.lerp(primaryCol, 0xFF0A0612, 0.55f + 0.35f * u);
            return ColorUtil.scaleAlpha(dark, dimAlpha * (0.80f - 0.25f * u));
        }
        if (wordProgress < 1.0f) {
            if (layerIndex <= 0 || totalLayers <= 0) {
                return ColorUtil.scaleAlpha(ColorUtil.lerp(0xFFFFFFFF, primaryCol, 0.10f), alpha);
            }
            float u = Mth.clamp(layerIndex / (float) totalLayers, 0.0f, 1.0f);
            int grad = ColorUtil.lerp(primaryCol, secondaryCol, u * 0.62f);
            int brightSide = ColorUtil.lerp(grad, 0xFF0A0612, 0.08f + 0.36f * u);
            return ColorUtil.scaleAlpha(brightSide, alpha * (0.98f - 0.14f * u));
        }
        return computeExtrusionLayerColor(primaryCol, secondaryCol, layerIndex, totalLayers, alpha * 0.84f);
    }

    @Override
    public void onHudRender(dev.workutadlc.render.PulseDrawContext ctx, net.minecraft.client.DeltaTracker delta, float dt) {
        if (!isEnabled() || manual() || vignette.getInt() == 0) return;
        float w=ctx.getLogicalWidth(), h=ctx.getLogicalHeight();
        int col=ColorUtil.scaleAlpha(0x98030a16, fraction(vignette));
        ctx.fillRoundedRectGradientV(0,0,w,h*.24f,0,col,0);
        ctx.fillRoundedRectGradientV(0,h*.76f,w,h*.24f,0,0,col);
        ctx.fillRoundedRectGradientH(0,0,w*.17f,h,0,col,0);
        ctx.fillRoundedRectGradientH(w*.83f,0,w*.17f,h,0,0,col);
    }

    @Override
    public void onWorldRender(WorldRender3D.Context ctx) {
        if (ctx!=null && isEnabled() && !manual()) {
            season.render(ctx, this, atmosphere.get(), seasonalDensity.getFloat(), groundCover.get(), speed.getFloat());
        }
        if(stormScene() && ctx!=null) {
            var rain=ModuleManager.getInstance().getRainCore();
            if(rain!=null && !rain.isEnabled()) rain.onWorldRender(ctx);
        }
        if (!isEnabled() || !worldMusic.get() || ctx == null || ctx.mc() == null || ctx.mc().font == null
                || ctx.cameraState() == null || ctx.cameraState().orientation == null) {
            return;
        }

        float modAlpha = Mth.clamp(getToggleAnim().getValue(), 0.0f, 1.0f);
        if (modAlpha <= 0.02f) {
            return;
        }

        long nowMs = ctx.nowMs();
        MediaPlayerService.LyricContext lyric = MediaPlayerService.getInstance().getLyricContext(nowMs);
        String curLine = lyric.currentLine();
        boolean hasText = lyric.active() && curLine != null && !curLine.isBlank();

        if (hasText && !curLine.equals(lastWorldLyricLine)) {
            lastWorldLyricLine = curLine;
            for (WorldLyricInstance inst : worldLyrics) {
                if (inst.active) {
                    inst.active = false;
                    inst.fadeOutStartMs = nowMs;
                }
            }
            spawnRandomWorldLyric(ctx, curLine, lyric.currentWords(), nowMs);
            while (worldLyrics.size() > 4) {
                worldLyrics.removeFirst();
            }
        } else if (hasText) {
            for (int i = worldLyrics.size() - 1; i >= 0; i--) {
                WorldLyricInstance inst = worldLyrics.get(i);
                if (inst.active && inst.text.equals(curLine) && lyric.hasWordSync()) {
                    inst.words = lyric.currentWords();
                    int dl = Math.max(1, Math.min(8, musicDepth.getInt()));
                    inst.measuredWidthPx = measureWorldLyric(ctx.mc().font, inst.text, inst.words, dl).widthPx();
                    break;
                }
            }
        } else if (!lastWorldLyricLine.isEmpty()) {
            lastWorldLyricLine = "";
            for (WorldLyricInstance inst : worldLyrics) {
                if (inst.active) {
                    inst.active = false;
                    inst.fadeOutStartMs = nowMs;
                }
            }
        }

        long fadeDurationMs = musicContext.get() ? 2200L : 350L;
        Vec3 camPos = ctx.cameraPos();
        worldLyrics.removeIf(inst ->
                inst.worldPos.distanceToSqr(camPos) > 54.0 * 54.0
                        || (!inst.active && inst.fadeOutStartMs > 0L && (nowMs - inst.fadeOutStartMs) >= fadeDurationMs)
        );
        if (worldLyrics.isEmpty()) {
            return;
        }

        int primCol = activeColor();
        int secCol = activeSecondaryColor();
        int depthLayers = Math.max(1, Math.min(8, musicDepth.getInt()));
        Font font = ctx.mc().font;
        var poseStack = ctx.poseStack();
        var collector = ctx.collector();
        Quaternionf rotScratch = new Quaternionf();

        for (WorldLyricInstance inst : worldLyrics) {
            double ageSec = Math.max(0.0, (nowMs - inst.spawnMs) / 1000.0);
            float popIn = Mth.clamp((float) (ageSec / 0.28), 0.0f, 1.0f);
            float easeOutBack = 1.0f - (float) Math.pow(1.0f - popIn, 3.0);
            float popScale = Mth.lerp(easeOutBack, 0.38f, 1.0f);
            double riseIn = (1.0 - easeOutBack) * 0.45;
            double floatBob = Math.sin(ageSec * 1.65) * 0.055;

            float fadeAlpha = 1.0f;
            double fadeDriftY = 0.0;
            if (!inst.active && inst.fadeOutStartMs > 0L) {
                float u = Mth.clamp((nowMs - inst.fadeOutStartMs) / (float) fadeDurationMs, 0.0f, 1.0f);
                fadeAlpha = (1.0f - u) * (1.0f - u);
                fadeDriftY = u * 0.65;
            }
            float alpha = modAlpha * popIn * fadeAlpha * (inst.active ? 1.0f : 0.70f);
            if (alpha <= 0.02f) {
                continue;
            }

            float rx = (float) (inst.worldPos.x - camPos.x);
            float ry = (float) (inst.worldPos.y + floatBob + fadeDriftY - riseIn - camPos.y);
            float rz = (float) (inst.worldPos.z - camPos.z);

            // Preserve fixed world orientation when walking around the text, flipping only if viewed from behind
            double yawRad = Math.toRadians(inst.worldYawDeg);
            double nX = Math.sin(yawRad);
            double nZ = Math.cos(yawRad);
            double toCamX = -rx;
            double toCamZ = -rz;
            float renderYaw = (nX * toCamX + nZ * toCamZ) < -0.15
                    ? inst.worldYawDeg + 180.0f
                    : inst.worldYawDeg;
            rotScratch.identity().rotateY((float) Math.toRadians(renderYaw));

            float pixelScale = BASE_PIXEL_SCALE * musicScale.getFloat() * inst.scaleMul * popScale;

            // Subtle luminous aura ribbon beneath active world text
            if (inst.active) {
                float rYawRad = (float) Math.toRadians(renderYaw);
                float rightX = (float) Math.cos(rYawRad);
                float rightZ = (float) -Math.sin(rYawRad);
                float ribbonHalfW = Math.min(4.2f, Math.max(0.65f, inst.measuredWidthPx * 0.48f * pixelScale));
                float ribbonY = ry - Math.max(0.32f, 12.5f * pixelScale);
                collector.submitCustomGeometry(poseStack, Draw3D.worldAdditive(), (pose, vc) -> {
                    int centerGlow = ColorUtil.scaleAlpha(primCol, 0.55f * alpha);
                    int edgeGlow = ColorUtil.withAlpha(secCol, 0);
                    Draw3D.emitBeamRibbon(pose, vc,
                            rx - rightX * ribbonHalfW, ribbonY, rz - rightZ * ribbonHalfW,
                            rx, ribbonY, rz,
                            0.02f, 0.042f, edgeGlow, centerGlow);
                    Draw3D.emitBeamRibbon(pose, vc,
                            rx, ribbonY, rz,
                            rx + rightX * ribbonHalfW, ribbonY, rz + rightZ * ribbonHalfW,
                            0.042f, 0.02f, centerGlow, edgeGlow);
                });
            }

            poseStack.pushPose();
            poseStack.translate(rx, ry, rz);
            poseStack.rotate(rotScratch);

            poseStack.scale(pixelScale, -pixelScale, pixelScale);

            float lineSpacing = LINE_SPACING_PX;
            boolean useWordHighlight = inst.active && inst.words != null && !inst.words.isEmpty();
            if (useWordHighlight) {
                submitWordSyncedExtrudedLines(
                        collector, poseStack, font, inst.words, lyric.posMs(),
                        depthLayers, lineSpacing, primCol, secCol, alpha
                );
            } else {
                List<FormattedCharSequence> mainLines = font.split(Component.literal(inst.text), MAX_WRAP_WIDTH_PX);
                int shownMain = Math.min(MAX_LYRIC_ROWS, mainLines.size());
                float mainStartY = -(shownMain * lineSpacing) * 0.5f;
                int mainColor = inst.active ? primCol : secCol;
                int subColor = inst.active ? secCol : primCol;
                int usedDepth = inst.active ? depthLayers : Math.max(1, Math.min(3, depthLayers));
                submitExtrudedLines(
                        collector, poseStack, font, mainLines, shownMain,
                        mainStartY, lineSpacing, usedDepth, mainColor, subColor, alpha
                );
            }

            poseStack.popPose();
        }
    }

    private static List<List<MediaPlayerService.LyricWord>> wrapWordSyncedRows(
            Font font, List<MediaPlayerService.LyricWord> words, int maxWidthPx, int maxRows
    ) {
        List<List<MediaPlayerService.LyricWord>> rows = new ArrayList<>(maxRows);
        List<MediaPlayerService.LyricWord> curRow = new ArrayList<>();
        int curWidth = 0;
        for (MediaPlayerService.LyricWord w : words) {
            int ww = font.width(w.text());
            if (!curRow.isEmpty() && curWidth + ww > maxWidthPx && rows.size() + 1 < maxRows) {
                rows.add(curRow);
                curRow = new ArrayList<>();
                curWidth = 0;
            }
            curRow.add(w);
            curWidth += ww;
        }
        if (!curRow.isEmpty()) {
            rows.add(curRow);
        }
        return rows;
    }

    private static MeasuredTextBounds measureWorldLyric(
            Font font, String text, List<MediaPlayerService.LyricWord> words, int depthLayers
    ) {
        float maxRowW = 0.0f;
        int rowCount;
        if (words != null && !words.isEmpty()) {
            List<List<MediaPlayerService.LyricWord>> rows = wrapWordSyncedRows(
                    font, words, MAX_WRAP_WIDTH_PX, MAX_LYRIC_ROWS
            );
            rowCount = Math.max(1, Math.min(MAX_LYRIC_ROWS, rows.size()));
            for (int r = 0; r < Math.min(rowCount, rows.size()); r++) {
                int rowW = 0;
                for (MediaPlayerService.LyricWord w : rows.get(r)) {
                    rowW += font.width(w.text());
                }
                if (rowW > maxRowW) {
                    maxRowW = rowW;
                }
            }
        } else {
            List<FormattedCharSequence> lines = font.split(Component.literal(text == null ? "" : text), MAX_WRAP_WIDTH_PX);
            rowCount = Math.max(1, Math.min(MAX_LYRIC_ROWS, lines.size()));
            for (int i = 0; i < Math.min(rowCount, lines.size()); i++) {
                int lw = font.width(lines.get(i));
                if (lw > maxRowW) {
                    maxRowW = lw;
                }
            }
        }
        if (maxRowW < 18.0f) {
            maxRowW = Math.max(18.0f, text != null ? font.width(text) : 18.0f);
        }
        float widthPx = maxRowW + depthLayers * 0.14f + 6.0f;
        float heightPx = rowCount * LINE_SPACING_PX + depthLayers * 0.16f + 10.0f;
        float depthPx = Math.max(4.0f, depthLayers * 0.72f + 3.0f);
        return new MeasuredTextBounds(widthPx, heightPx, depthPx, rowCount);
    }

    private static boolean isCollidingBlock(net.minecraft.client.multiplayer.ClientLevel level, Vec3 pos) {
        BlockPos bp = BlockPos.containing(pos);
        return !level.getBlockState(bp).getCollisionShape(level, bp).isEmpty();
    }

    private static boolean isNudgeValid(
            Vec3 pos, float yawDeg, double halfW, double halfH, double halfD,
            Vec3 camPos, Vector3f camRight, Vector3f camUp, Vector3f camForward,
            double tanHalfH, double tanHalfV, double minSafeVz, ProjectedBox playerExclusion
    ) {
        double vz = (pos.x - camPos.x) * camForward.x
                + (pos.y - camPos.y) * camForward.y
                + (pos.z - camPos.z) * camForward.z;
        if (vz <= minSafeVz) {
            return false;
        }
        ScreenRect box = projectTextBoxToNdc(
                pos, yawDeg, halfW, halfH, halfD,
                camPos, camRight, camUp, camForward, tanHalfH, tanHalfV
        );
        return box != null && box.isInside(SAFE_VIEWPORT_NDC)
                && (playerExclusion == null || !box.intersects(playerExclusion.ndc()));
    }

    private void spawnRandomWorldLyric(
            WorldRender3D.Context ctx,
            String text,
            List<MediaPlayerService.LyricWord> words,
            long nowMs
    ) {
        int depthLayers = Math.max(1, Math.min(8, musicDepth.getInt()));
        MeasuredTextBounds bounds = measureWorldLyric(ctx.mc().font, text, words, depthLayers);

        Camera cam = ctx.mc().gameRenderer != null ? ctx.mc().gameRenderer.mainCamera() : null;
        float fallbackFov = cam != null ? cam.getFov() : (float) ctx.mc().options.fov().get();
        int winW = ctx.mc().getWindow() != null ? ctx.mc().getWindow().getWidth() : 1920;
        int winH = ctx.mc().getWindow() != null ? ctx.mc().getWindow().getHeight() : 1080;
        double[] tangents = extractFrustumTangents(ctx.cameraState().projectionMatrix, fallbackFov, winW, winH);
        double tanHalfH = tangents[0];
        double tanHalfV = tangents[1];

        Vector3f camRight = new Vector3f(1.0f, 0.0f, 0.0f);
        Vector3f camUp = new Vector3f(0.0f, 1.0f, 0.0f);
        if (ctx.cameraState().orientation != null) {
            camRight.rotate(ctx.cameraState().orientation);
            camUp.rotate(ctx.cameraState().orientation);
        }
        if (camRight.lengthSquared() > 1e-6f) camRight.normalize();
        if (camUp.lengthSquared() > 1e-6f) camUp.normalize();
        Vector3f camForward = computeCameraForward(ctx.cameraState().orientation);

        ProjectedBox playerExclusion = null;
        boolean isThirdPerson = !ctx.cameraState().isFirstPerson || (cam != null && cam.isDetached());
        if (isThirdPerson && ctx.mc().player != null) {
            var p = ctx.mc().player;
            float pt = ctx.partialTicks();
            double px = Mth.lerp(pt, p.xo, p.getX());
            double py = Mth.lerp(pt, p.yo, p.getY());
            double pz = Mth.lerp(pt, p.zo, p.getZ());
            double halfXZ = Math.max(0.75, p.getBbWidth() * 0.5 + 0.45);
            playerExclusion = projectAabbToNdc(
                    px - halfXZ, py - 0.10, pz - halfXZ,
                    px + halfXZ, py + p.getBbHeight() + 0.48, pz + halfXZ,
                    ctx.cameraPos(), camRight, camUp, camForward,
                    tanHalfH, tanHalfV, 0.06
            );
        }

        ThreadLocalRandom rng = ThreadLocalRandom.current();
        lastSpawnSide = (rng.nextDouble() < 0.78) ? -lastSpawnSide : lastSpawnSide;
        float effectiveBaseScale = BASE_PIXEL_SCALE * musicScale.getFloat();

        SpawnTransform spawn = computeFittedLyricSpawn(
                ctx.cameraPos(),
                ctx.cameraState().orientation,
                tanHalfH,
                tanHalfV,
                musicDistance.get(),
                effectiveBaseScale,
                bounds.widthPx(),
                bounds.heightPx(),
                bounds.depthPx(),
                playerExclusion,
                lastSpawnSide,
                rng.nextDouble(),
                rng.nextDouble(),
                rng.nextDouble(),
                rng.nextDouble(),
                rng.nextDouble(),
                rng.nextDouble()
        );

        Vec3 safePos = spawn.worldPos();
        if (ctx.level() != null && isCollidingBlock(ctx.level(), safePos)) {
            double curPixelScale = effectiveBaseScale * spawn.scaleMul();
            double halfW = 0.5 * bounds.widthPx() * curPixelScale;
            double halfH = 0.5 * bounds.heightPx() * curPixelScale + 0.08;
            double halfD = 0.5 * bounds.depthPx() * curPixelScale;
            double minSafeVz = playerExclusion != null ? playerExclusion.maxVz() + 1.0 : 2.2;

            Vec3 candidate = null;
            Vec3 upProbe = safePos;
            for (int step = 1; step <= 2; step++) {
                upProbe = upProbe.add(0.0, 0.55, 0.0);
                if (!isCollidingBlock(ctx.level(), upProbe) && isNudgeValid(
                        upProbe, spawn.yawDeg(), halfW, halfH, halfD,
                        ctx.cameraPos(), camRight, camUp, camForward, tanHalfH, tanHalfV,
                        minSafeVz, playerExclusion
                )) {
                    candidate = upProbe;
                    break;
                }
            }
            if (candidate == null) {
                for (double pull = 0.65; pull <= 2.2; pull += 0.55) {
                    Vec3 fwdProbe = new Vec3(
                            safePos.x - camForward.x * pull,
                            safePos.y - camForward.y * pull,
                            safePos.z - camForward.z * pull
                    );
                    if (!isCollidingBlock(ctx.level(), fwdProbe) && isNudgeValid(
                            fwdProbe, spawn.yawDeg(), halfW, halfH, halfD,
                            ctx.cameraPos(), camRight, camUp, camForward, tanHalfH, tanHalfV,
                            minSafeVz, playerExclusion
                    )) {
                        candidate = fwdProbe;
                        break;
                    }
                }
            }
            if (candidate != null) {
                safePos = candidate;
            }
        }

        worldLyrics.add(new WorldLyricInstance(
                text,
                words != null ? List.copyOf(words) : List.of(),
                safePos,
                spawn.yawDeg(),
                spawn.scaleMul(),
                bounds.widthPx(),
                nowMs
        ));
    }

    private static void submitExtrudedLines(
            SubmitNodeCollector collector,
            com.mojang.blaze3d.vertex.PoseStack poseStack,
            Font font,
            List<FormattedCharSequence> lines,
            int count,
            float startY,
            float lineSpacing,
            int depthLayers,
            int primCol,
            int secCol,
            float alpha
    ) {
        if (lines == null || lines.isEmpty() || count <= 0 || alpha <= 0.01f) {
            return;
        }
        int outlineCol = ColorUtil.scaleAlpha(ColorUtil.lerp(primCol, 0xFF0A0612, 0.58f), 0.90f * alpha);
        for (int layer = depthLayers; layer >= 0; layer--) {
            poseStack.pushPose();
            if (layer > 0) {
                poseStack.translate(layer * 0.14f, layer * 0.16f, -layer * 0.72f);
            }
            int layerCol = computeExtrusionLayerColor(primCol, secCol, layer, depthLayers, alpha);
            int outline = layer == 0 ? outlineCol : 0;
            for (int i = 0; i < count; i++) {
                FormattedCharSequence seq = lines.get(i);
                float x = -font.width(seq) * 0.5f;
                float y = startY + i * lineSpacing;
                collector.submitText(
                        poseStack, x, y, seq, false,
                        Font.DisplayMode.NORMAL, Draw3D.FULL_BRIGHT,
                        layerCol, 0, outline
                );
            }
            poseStack.popPose();
        }
    }

    private static int submitWordSyncedExtrudedLines(
            SubmitNodeCollector collector,
            com.mojang.blaze3d.vertex.PoseStack poseStack,
            Font font,
            List<MediaPlayerService.LyricWord> words,
            long posMs,
            int depthLayers,
            float lineSpacing,
            int primCol,
            int secCol,
            float alpha
    ) {
        if (words == null || words.isEmpty() || alpha <= 0.01f) {
            return 1;
        }
        List<List<MediaPlayerService.LyricWord>> rows = wrapWordSyncedRows(font, words, MAX_WRAP_WIDTH_PX, MAX_LYRIC_ROWS);
        int rowCount = Math.min(MAX_LYRIC_ROWS, rows.size());
        float startY = -(rowCount * lineSpacing) * 0.5f;
        int activeOutline = ColorUtil.scaleAlpha(ColorUtil.lerp(primCol, 0xFFFFFFFF, 0.30f), 0.96f * alpha);
        int sungOutline = ColorUtil.scaleAlpha(ColorUtil.lerp(primCol, 0xFF0A0612, 0.58f), 0.80f * alpha);
        int upcomingOutline = ColorUtil.scaleAlpha(0xFF0A0612, 0.36f * alpha);

        int wordFlatIdx = 0;
        for (int r = 0; r < rowCount; r++) {
            List<MediaPlayerService.LyricWord> rowWords = rows.get(r);
            int totalW = 0;
            for (MediaPlayerService.LyricWord w : rowWords) {
                totalW += font.width(w.text());
            }
            float curX = -totalW * 0.5f;
            float baseY = startY + r * lineSpacing;

            for (MediaPlayerService.LyricWord w : rowWords) {
                long nextStart = (wordFlatIdx + 1 < words.size())
                        ? words.get(wordFlatIdx + 1).startMs()
                        : w.startMs() + 650L;
                float prog = MediaPlayerService.evaluateWordProgress(w, posMs, nextStart);
                boolean isActive = prog >= 0.0f && prog < 1.0f;
                boolean isUpcoming = prog < 0.0f;

                int wordDepth = isActive
                        ? Math.min(9, depthLayers + 1)
                        : (isUpcoming ? Math.max(1, depthLayers / 2) : depthLayers);
                float popZ = isActive ? 1.85f : (isUpcoming ? -1.10f : 0.0f);
                float popY = isActive ? -0.95f : 0.0f;
                int frontOutline = isActive ? activeOutline : (isUpcoming ? upcomingOutline : sungOutline);
                FormattedCharSequence seq = FormattedCharSequence.forward(w.text(), Style.EMPTY);

                for (int layer = wordDepth; layer >= 0; layer--) {
                    poseStack.pushPose();
                    poseStack.translate(layer * 0.14f, popY + layer * 0.16f, popZ - layer * 0.72f);
                    int layerCol = computeWordExtrusionColor(primCol, secCol, layer, wordDepth, prog, alpha);
                    int outline = layer == 0 ? frontOutline : 0;
                    collector.submitText(
                            poseStack, curX, baseY, seq, false,
                            Font.DisplayMode.NORMAL, Draw3D.FULL_BRIGHT,
                            layerCol, 0, outline
                    );
                    poseStack.popPose();
                }

                curX += font.width(w.text());
                wordFlatIdx++;
            }
        }
        return rowCount;
    }
}
