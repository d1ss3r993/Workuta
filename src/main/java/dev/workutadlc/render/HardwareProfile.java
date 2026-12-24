package dev.workutadlc.render;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.device.DeviceInfo;
import com.mojang.renderpearl.api.device.DeviceType;
import dev.workutadlc.config.PulseConfig;

import java.util.Locale;

/**
 * Hardware-aware performance tuning profile across AMD, NVIDIA, and Intel GPUs/CPUs
 * on both Vulkan and OpenGL RenderPearl backends.
 */
public final class HardwareProfile {
    public enum GpuVendor {
        AMD("AMD Radeon"),
        NVIDIA("NVIDIA GeForce"),
        INTEL("Intel Graphics"),
        UNKNOWN("GPU");

        private final String label;

        GpuVendor(String label) {
            this.label = label;
        }

        public String getLabel() {
            return label;
        }
    }

    public enum GraphicsBackend {
        VULKAN("Vulkan"),
        OPENGL("OpenGL"),
        UNKNOWN("Unknown");

        private final String label;

        GraphicsBackend(String label) {
            this.label = label;
        }

        public String getLabel() {
            return label;
        }
    }

    public enum PerformanceMode {
        AUTO("Авто"),
        QUALITY("Качество"),
        BALANCED("Баланс"),
        MAX_FPS("Макс. FPS");

        private final String label;

        PerformanceMode(String label) {
            this.label = label;
        }

        public String getLabel() {
            return label;
        }
    }

    private static final HardwareProfile INSTANCE = new HardwareProfile();

    private volatile PerformanceMode mode = PerformanceMode.AUTO;
    private volatile boolean detected;
    private GpuVendor vendor = GpuVendor.UNKNOWN;
    private GraphicsBackend backend = GraphicsBackend.UNKNOWN;
    private String deviceName = "";
    private boolean integratedGpu;
    private final int cpuThreads = Math.max(1, Runtime.getRuntime().availableProcessors());

    private HardwareProfile() {
    }

    public static HardwareProfile getInstance() {
        return INSTANCE;
    }

    private void ensureDetected() {
        if (detected) {
            return;
        }
        try {
            var device = RenderSystem.tryGetDevice();
            if (device == null) {
                return;
            }
            DeviceInfo info = device.getDeviceInfo();
            if (info == null) {
                return;
            }
            String vName = info.vendorName() != null ? info.vendorName() : "";
            String dName = info.name() != null ? info.name() : "";
            String bName = info.backendName() != null ? info.backendName() : "";
            DeviceType dType = info.type();
            boolean typeIntOrCpu = dType == DeviceType.INTEGRATED
                    || dType == DeviceType.CPU
                    || dType == DeviceType.VIRTUAL;

            this.vendor = detectVendor(vName, dName);
            this.backend = detectBackend(bName);
            this.deviceName = dName.trim();
            this.integratedGpu = detectIntegrated(typeIntOrCpu, dName);
            this.detected = true;
        } catch (Throwable ignored) {
        }
    }

    public static GpuVendor detectVendor(String vendorName, String deviceName) {
        String combined = ((vendorName != null ? vendorName : "") + " " + (deviceName != null ? deviceName : ""))
                .toLowerCase(Locale.ROOT);
        if (combined.contains("nvidia") || combined.contains("geforce") || combined.contains("quadro") || combined.contains("rtx") || combined.contains("gtx")) {
            return GpuVendor.NVIDIA;
        }
        if (combined.contains("amd") || combined.contains("radeon") || combined.contains("ati technologies") || combined.contains("advanced micro devices")) {
            return GpuVendor.AMD;
        }
        if (combined.contains("intel") || combined.contains("iris") || combined.contains("uhd graphics") || combined.contains("arc")) {
            return GpuVendor.INTEL;
        }
        return GpuVendor.UNKNOWN;
    }

    public static GraphicsBackend detectBackend(String backendName) {
        if (backendName == null) {
            return GraphicsBackend.UNKNOWN;
        }
        String lower = backendName.toLowerCase(Locale.ROOT);
        if (lower.contains("vulkan")) {
            return GraphicsBackend.VULKAN;
        }
        if (lower.contains("opengl") || lower.contains("gl")) {
            return GraphicsBackend.OPENGL;
        }
        return GraphicsBackend.UNKNOWN;
    }

    public static boolean detectIntegrated(boolean typeIsIntegratedOrCpu, String deviceName) {
        String lower = deviceName != null ? deviceName.toLowerCase(Locale.ROOT) : "";
        boolean clearlyDiscrete = lower.contains("rtx") || lower.contains("gtx")
                || lower.contains("rx 5") || lower.contains("rx 6") || lower.contains("rx 7")
                || lower.contains("rx 8") || lower.contains("rx 9")
                || lower.contains("arc a") || lower.contains("arc b");
        if (clearlyDiscrete && !typeIsIntegratedOrCpu) {
            return false;
        }
        if (typeIsIntegratedOrCpu) {
            return true;
        }
        return lower.contains("uhd") || lower.contains("hd graphics") || lower.contains("iris")
                || lower.contains("radeon(tm) graphics")
                || lower.contains("vega 3") || lower.contains("vega 6") || lower.contains("vega 7")
                || lower.contains("vega 8") || lower.contains("vega 10") || lower.contains("vega 11")
                || lower.contains("660m") || lower.contains("680m") || lower.contains("760m")
                || lower.contains("780m") || lower.contains("880m") || lower.contains("890m")
                || lower.contains("llvmpipe") || lower.contains("microsoft basic");
    }

    public PerformanceMode getMode() {
        return mode;
    }

    public void setMode(PerformanceMode mode) {
        setModeQuiet(mode);
        PulseConfig.getInstance().markDirty();
    }

    public void setModeQuiet(PerformanceMode mode) {
        this.mode = mode == null ? PerformanceMode.AUTO : mode;
    }

    public PerformanceMode getEffectiveMode() {
        PerformanceMode cur = this.mode;
        if (cur != PerformanceMode.AUTO) {
            return cur;
        }
        ensureDetected();
        if (integratedGpu) {
            return PerformanceMode.BALANCED;
        }
        if (vendor == GpuVendor.AMD && backend == GraphicsBackend.OPENGL) {
            return PerformanceMode.BALANCED;
        }
        return PerformanceMode.QUALITY;
    }

    public float getSegmentScale() {
        return switch (getEffectiveMode()) {
            case MAX_FPS -> 0.50f;
            case BALANCED -> 0.72f;
            default -> 1.0f;
        };
    }

    public float getParticleScale() {
        return switch (getEffectiveMode()) {
            case MAX_FPS -> 0.40f;
            case BALANCED -> 0.65f;
            default -> 1.0f;
        };
    }

    public int scaleSegments(int base, int min) {
        return Math.max(min, Math.round(base * getSegmentScale()));
    }

    public int scaleParticles(int base, int min) {
        return Math.max(min, Math.round(base * getParticleScale()));
    }

    public int effectiveShadowLayers(int requested) {
        if (requested <= 0) {
            return 0;
        }
        return switch (getEffectiveMode()) {
            case MAX_FPS -> 0;
            case BALANCED -> Math.min(1, requested);
            default -> Math.min(2, requested);
        };
    }

    public boolean allowHeavyGlow() {
        return getEffectiveMode() != PerformanceMode.MAX_FPS;
    }

    public String getHardwareSummary() {
        ensureDetected();
        String gpuLabel = (deviceName != null && !deviceName.isEmpty()) ? deviceName : vendor.getLabel();
        return gpuLabel + " • " + backend.getLabel() + " • " + cpuThreads + "T";
    }

    public String getTuningSummary() {
        return switch (getEffectiveMode()) {
            case MAX_FPS -> "Тени: выкл • Сегменты: 50% • Частицы: 40%";
            case BALANCED -> "Тени: 1 слой • Сегменты: 72% • Частицы: 65%";
            default -> "Тени: 2 слоя • Сегменты: 100% • Частицы: 100%";
        };
    }
}
