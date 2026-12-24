package dev.workutadlc.render;

import org.junit.jupiter.api.Test;
import org.lwjgl.system.MemoryUtil;
import org.lwjgl.util.shaderc.Shaderc;

import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Compiles every custom WorkutaDLC GLSL shader using LWJGL's bundled Shaderc against both
 * Vulkan 1.2 (RenderPearl) and OpenGL 4.5 targets to catch any SPIR-V compatibility regressions.
 */
class ShaderSpirvVulkanTest {
    private static final List<String> SHADERS = List.of(
            "assets/workutadlc/shaders/core/workutadlc_sdf.vsh",
            "assets/workutadlc/shaders/core/workutadlc_sdf.fsh",
            "assets/workutadlc/shaders/core/workutadlc_text.vsh",
            "assets/workutadlc/shaders/core/workutadlc_text.fsh",
            "assets/workutadlc/shaders/core/workutadlc_ripple.vsh",
            "assets/workutadlc/shaders/core/workutadlc_ripple.fsh",
            "assets/workutadlc/shaders/core/workutadlc_ring_sector.vsh",
            "assets/workutadlc/shaders/core/workutadlc_ring_sector.fsh",
            "assets/workutadlc/shaders/core/workutadlc_glow.vsh",
            "assets/workutadlc/shaders/core/workutadlc_glow.fsh",
            "assets/workutadlc/shaders/core/workutadlc_glass.fsh",
            "assets/workutadlc/shaders/core/workutadlc_sky.vsh",
            "assets/workutadlc/shaders/core/workutadlc_sky.fsh",
            "assets/workutadlc/shaders/core/workutadlc_sky_bake.vsh",
            "assets/workutadlc/shaders/core/workutadlc_sky_bake.fsh"
    );

    @Test
    void allCustomShadersCompileCleanlyForVulkan12AndOpenGl45() throws Exception {
        long compiler = Shaderc.shaderc_compiler_initialize();
        assertNotEquals(0L, compiler, "Failed to initialize LWJGL Shaderc compiler");
        try {
            for (String path : SHADERS) {
                String source;
                try (InputStream in = ShaderSpirvVulkanTest.class.getClassLoader().getResourceAsStream(path)) {
                    assertNotNull(in, "Missing shader resource: " + path);
                    source = new String(in.readAllBytes(), StandardCharsets.UTF_8);
                }
                int kind = path.endsWith(".vsh")
                        ? Shaderc.shaderc_glsl_vertex_shader
                        : Shaderc.shaderc_glsl_fragment_shader;

                compileAndVerify(compiler, path, source, kind,
                        Shaderc.shaderc_target_env_vulkan,
                        Shaderc.shaderc_env_version_vulkan_1_2,
                        true, "Vulkan 1.2");

                compileAndVerify(compiler, path, source, kind,
                        Shaderc.shaderc_target_env_opengl,
                        Shaderc.shaderc_env_version_opengl_4_5,
                        false, "OpenGL 4.5");
            }
        } finally {
            Shaderc.shaderc_compiler_release(compiler);
        }
    }

    private static void compileAndVerify(
            long compiler, String path, String source, int kind,
            int targetEnv, int envVersion, boolean zeroToOne, String label
    ) {
        long options = Shaderc.shaderc_compile_options_initialize();
        assertNotEquals(0L, options);
        ByteBuffer srcBuf = null;
        ByteBuffer fileBuf = null;
        ByteBuffer entryBuf = null;
        long result = 0L;
        try {
            Shaderc.shaderc_compile_options_set_target_env(options, targetEnv, envVersion);
            Shaderc.shaderc_compile_options_set_auto_bind_uniforms(options, true);
            Shaderc.shaderc_compile_options_set_preserve_bindings(options, false);
            if (zeroToOne) {
                Shaderc.shaderc_compile_options_add_macro_definition(
                        options, "RENDERPEARL_DEPTH_IS_ZERO_TO_ONE", "");
            }

            byte[] srcBytes = source.getBytes(StandardCharsets.UTF_8);
            srcBuf = MemoryUtil.memAlloc(srcBytes.length);
            srcBuf.put(srcBytes).flip();
            fileBuf = MemoryUtil.memUTF8(path);
            entryBuf = MemoryUtil.memUTF8("main");

            result = Shaderc.shaderc_compile_into_spv(compiler, srcBuf, kind, fileBuf, entryBuf, options);
            assertNotEquals(0L, result, label + " compile returned null handle for " + path);

            int status = Shaderc.shaderc_result_get_compilation_status(result);
            String err = Shaderc.shaderc_result_get_error_message(result);
            assertEquals(Shaderc.shaderc_compilation_status_success, status,
                    label + " compilation failed for " + path + ": " + err);

            ByteBuffer spv = Shaderc.shaderc_result_get_bytes(result);
            assertNotNull(spv);
            assertTrue(spv.remaining() >= 20 && spv.remaining() % 4 == 0,
                    label + " invalid SPIR-V byte size for " + path + ": " + spv.remaining());

            int magic = spv.duplicate().order(ByteOrder.LITTLE_ENDIAN).getInt(0);
            assertEquals(0x07230203, magic,
                    label + " missing SPIR-V magic header in " + path);
        } finally {
            if (result != 0L) {
                Shaderc.shaderc_result_release(result);
            }
            if (entryBuf != null) {
                MemoryUtil.memFree(entryBuf);
            }
            if (fileBuf != null) {
                MemoryUtil.memFree(fileBuf);
            }
            if (srcBuf != null) {
                MemoryUtil.memFree(srcBuf);
            }
            Shaderc.shaderc_compile_options_release(options);
        }
    }
}
