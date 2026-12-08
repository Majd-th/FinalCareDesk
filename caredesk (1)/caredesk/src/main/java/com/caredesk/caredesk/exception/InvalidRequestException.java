package com.caredesk.caredesk.exception;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/** A request rejected by checks that require input processing beyond Bean Validation. */
public class InvalidRequestException extends ResponseStatusException {
    public InvalidRequestException(String reason) {
        super(HttpStatus.BAD_REQUEST, reason);
    }
}
