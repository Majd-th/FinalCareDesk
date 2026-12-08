package com.caredesk.caredeskdesktop;

import com.caredesk.caredeskdesktop.api.ApiException;
import javafx.event.ActionEvent;
import javafx.scene.control.Button;
import javafx.scene.control.DatePicker;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.regex.Pattern;

/** Shared form checks and safe feedback for desktop tasks. */
final class FormFeedback {
    private static final Pattern EMAIL = Pattern.compile("[^\\s@]+@[^\\s@]+");

    private FormFeedback() {}

    static boolean validEmail(String email) {
        return email.length() <= 255 && EMAIL.matcher(email).matches();
    }

    static boolean fitsPasswordLimit(String password) {
        return password.getBytes(StandardCharsets.UTF_8).length <= 72;
    }

    /** Validates typed date text and commits it before a dialog reads the picker value. */
    static LocalDate commitDate(DatePicker picker) {
        String text = picker.getEditor().getText();
        if (text == null || text.isBlank()) {
            return null;
        }
        try {
            LocalDate date = picker.getConverter().fromString(text.trim());
            if (date != null) {
                picker.setValue(date);
            }
            return date;
        } catch (DateTimeParseException | IllegalArgumentException exception) {
            return null;
        }
    }

    static String requestError(Throwable error) {
        return error instanceof ApiException apiError ? apiError.getMessage()
                : "Could not complete the request. Please try again.";
    }

    static void validateBeforeClosing(Button submit, Supplier<String> validation, Consumer<String> showError) {
        submit.addEventFilter(ActionEvent.ACTION, event -> {
            String message = validation.get();
            if (message != null) {
                event.consume();
                showError.accept(message);
            }
        });
    }
}
