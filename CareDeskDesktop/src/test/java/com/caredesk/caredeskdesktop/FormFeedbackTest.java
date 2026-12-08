package com.caredesk.caredeskdesktop;

import com.caredesk.caredeskdesktop.api.ApiException;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class FormFeedbackTest {

    @Test
    void validatesEmailSyntaxAndLength() {
        assertTrue(FormFeedback.validEmail("staff@example.test"));
        assertFalse(FormFeedback.validEmail("staff.example.test"));
        assertFalse(FormFeedback.validEmail("staff @example.test"));
        assertFalse(FormFeedback.validEmail("a".repeat(250) + "@example.test"));
    }

    @Test
    void checksBcryptLimitInUtf8Bytes() {
        assertTrue(FormFeedback.fitsPasswordLimit("é".repeat(36)));
        assertFalse(FormFeedback.fitsPasswordLimit("é".repeat(37)));
    }

    @Test
    void displaysApiErrorsAndHidesUnexpectedExceptionDetails() {
        assertEquals("Refresh the appointment.",
                FormFeedback.requestError(new ApiException(409, "Refresh the appointment.")));
        assertFalse(FormFeedback.requestError(new IllegalStateException("private detail"))
                .contains("private detail"));
    }
}
