package com.caredesk.caredesk.controller;

import com.caredesk.caredesk.service.CompreFaceException;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.Map;

@RestControllerAdvice
public class ApiExceptionHandler {

    @ExceptionHandler(CompreFaceException.class)
    public ResponseEntity<Map<String, String>> handleCompreFaceFailure(
            CompreFaceException exception
    ) {
        return ResponseEntity.status(exception.getStatusCode())
                .body(Map.of("error", exception.getReason()));
    }
}
