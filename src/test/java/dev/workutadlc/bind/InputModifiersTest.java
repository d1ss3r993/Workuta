package dev.workutadlc.bind;

import com.mojang.blaze3d.platform.InputConstants;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class InputModifiersTest {
    @Test void eitherSideOfAKeyHasTheSameStableConfigMask() {
        int[] input = {InputConstants.MOD_SHIFT, InputConstants.MOD_CONTROL, InputConstants.MOD_ALT};
        int[] stored = {Bind.MOD_SHIFT, Bind.MOD_CTRL, Bind.MOD_ALT};
        for (int i=0; i<input.length; i++) {
            assertEquals(stored[i], Bind.fromInputModifiers(Integer.lowestOneBit(input[i])));
            assertEquals(stored[i], Bind.fromInputModifiers(Integer.highestOneBit(input[i])));
            assertEquals(stored[i], Bind.fromInputModifiers(input[i]));
        }
        int locks = InputConstants.MOD_CAPS_LOCK | InputConstants.MOD_NUM_LOCK;
        assertEquals(0,Bind.fromInputModifiers(locks));
        assertEquals(Bind.MOD_CTRL | Bind.MOD_ALT, Bind.fromInputModifiers(locks | input[1] | input[2]));
        assertEquals(Bind.MOD_MASK, Bind.fromInputModifiers(input[0] | input[1] | input[2]));
    }
}
