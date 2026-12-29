package dev.workutadlc.module.impl;

import java.lang.classfile.ClassFile;
import java.lang.classfile.instruction.InvokeInstruction;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class TriggerAttackPathTest {
    @Test void usesTheOriginalMeleeAndPiercingBranches() throws Exception {
        try (var in = TriggerBotModule.class.getResourceAsStream("TriggerBotModule.class")) {
            assertNotNull(in);
            var tick = ClassFile.of().parse(in.readAllBytes()).methods().stream()
                    .filter(m -> m.methodName().equalsString("onTick")).findFirst().orElseThrow();
            var calls = tick.code().orElseThrow().elementStream()
                    .filter(InvokeInstruction.class::isInstance).map(InvokeInstruction.class::cast)
                    .map(i -> i.name().stringValue()).toList();
            for (var branch : java.util.List.of("attack", "piercingAttack", "swing"))
                assertEquals(1, java.util.Collections.frequency(calls, branch));
            assertFalse(calls.contains("workutadlc$invokeStartAttack"));
        }
    }
}
