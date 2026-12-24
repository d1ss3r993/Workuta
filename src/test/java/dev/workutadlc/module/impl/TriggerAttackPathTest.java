package dev.workutadlc.module.impl;

import java.lang.classfile.ClassFile;
import java.lang.classfile.instruction.InvokeInstruction;
import net.minecraft.client.Minecraft;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class TriggerAttackPathTest {
    @Test void delegatesToTheMinecraftClickPathExactlyOnce() throws Exception {
        assertEquals(boolean.class, Minecraft.class.getDeclaredMethod("startAttack").getReturnType());
        try (var in = TriggerBotModule.class.getResourceAsStream("TriggerBotModule.class")) {
            assertNotNull(in);
            var tick = ClassFile.of().parse(in.readAllBytes()).methods().stream()
                    .filter(m -> m.methodName().equalsString("onTick")).findFirst().orElseThrow();
            var calls = tick.code().orElseThrow().elementStream()
                    .filter(InvokeInstruction.class::isInstance).map(InvokeInstruction.class::cast)
                    .map(i -> i.name().stringValue()).toList();
            assertEquals(1, java.util.Collections.frequency(calls, "workutadlc$invokeStartAttack"));
            assertFalse(calls.contains("attack") || calls.contains("piercingAttack") || calls.contains("swing"));
        }
    }
}
