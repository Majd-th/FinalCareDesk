package com.caredesk.caredesk.controller;

import com.caredesk.caredesk.dto.AuthDto;
import com.caredesk.caredesk.service.AuthService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import com.caredesk.caredesk.security.CustomUserDetails;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.multipart.MultipartFile;
// Marks this class as a REST Controller where handler methods return JSON responses
/** Exposes password login, multipart face login, and administrator-initiated registration. */
@RestController
// Maps all base HTTP requests starting with /api/auth to this controller
@RequestMapping("/api/auth")
public class AuthController {

    // Reference to the AuthService for authentication business logic
    private final AuthService authService;

    // Explicit constructor injection to inject AuthService dependency
    public AuthController(AuthService authService) {
        this.authService = authService;
    }

    // Handles HTTP POST requests to /api/auth/login
    /** Authenticates a password login and returns the staff identity and JWT. */
    @io.swagger.v3.oas.annotations.security.SecurityRequirements
    @PostMapping("/login")
    public AuthDto.AuthResponse login(
            // Triggers Jakarta Bean Validation on incoming JSON payload fields
            @Valid
            // Binds incoming JSON request body to AuthDto.LoginRequest object
            @RequestBody
            AuthDto.LoginRequest request) {
        // Delegates authentication and token generation to AuthService
        return authService.login(request);
    }
    // Handles face-based authentication without requiring an existing JWT
    /** Authenticates a staff member using a face upload before a session exists. */
    @io.swagger.v3.oas.annotations.security.SecurityRequirements
    @PostMapping(
            value = "/face-login",
            consumes = MediaType.MULTIPART_FORM_DATA_VALUE
    )
    public AuthDto.AuthResponse loginWithFace(
            @RequestParam("file") MultipartFile image
    ) {
        return authService.loginWithFace(image);
    }
    // Handles HTTP POST requests to /api/auth/register
    /** Creates a staff account with the role identified by the request parameter. */
    @PostMapping("/register")
    public AuthDto.AuthResponse register(
            @AuthenticationPrincipal CustomUserDetails actor,
            // Validates request payload constraint annotations
            @Valid
            // Deserializes JSON request body into AuthDto.RegisterRequest
            @RequestBody
            AuthDto.RegisterRequest request,
            // Binds URL query parameter 'roleId' (e.g., /api/auth/register?roleId=2)
            @RequestParam @Positive Integer roleId) {
        // Delegates account registration and role assignment to AuthService
        return authService.register(actor.getId(), request, roleId);
    }
}
