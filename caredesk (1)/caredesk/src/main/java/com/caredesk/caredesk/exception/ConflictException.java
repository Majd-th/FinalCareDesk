package com.caredesk.caredesk.exception;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.bind.annotation.ResponseStatus;

@ResponseStatus(HttpStatus.CONFLICT)
public class ConflictException extends RuntimeException {
    public ConflictException(String message) {
        super(message);
    }

    /** A concurrent change requires the client to reload the appointment. */
    public static final class StaleVersion extends ConflictException {
        public StaleVersion(String message) { super(message); }
    }

    /** The target's current state prevents the requested operation. */
    public static final class InvalidState extends ConflictException {
        public InvalidState(String message) { super(message); }
    }
}

