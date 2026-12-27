package dev.workutadlc.gui;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ConfirmActionTest {
    @Test void confirmationIsSpecificToActionAndProfileAndCanOnlyBeUsedOnce() {
        var check = new ConfirmAction();
        assertFalse(check.accept("save:first"));
        assertFalse(check.accept("delete:first"));
        assertFalse(check.accept("delete:second"));
        assertTrue(check.pending("delete:second"));
        assertTrue(check.accept("delete:second"));
        assertFalse(check.accept("delete:second"));
        check.cancel();
        assertFalse(check.accept("delete:second"));
    }
}
