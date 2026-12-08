package com.caredesk.caredesk.controller;

import com.caredesk.caredesk.security.CustomUserDetails;
import com.caredesk.caredesk.service.FaceEnrollmentService;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.Map;

/** Accepts face enrollment uploads for the authenticated staff account. */
@RestController
@RequestMapping("/api/face-enrollments")
public class FaceEnrollmentController {

    private final FaceEnrollmentService faceEnrollmentService;

    public FaceEnrollmentController(
            FaceEnrollmentService faceEnrollmentService
    ) {
        this.faceEnrollmentService = faceEnrollmentService;
    }

    /** Links the uploaded face image to the authenticated user and returns a confirmation. */
    @PostMapping(consumes = "multipart/form-data")
    public ResponseEntity<Map<String, String>> enroll(
            @AuthenticationPrincipal CustomUserDetails currentUser,
            @RequestParam("file") MultipartFile image
    ) {
        faceEnrollmentService.enroll(currentUser.getId(), image);

        return ResponseEntity.ok(
                Map.of("message", "Face registered successfully.")
        );
    }
}