package com.caredesk.caredesk.controller;

import com.caredesk.caredesk.dto.UserDto;
import com.caredesk.caredesk.service.UsersService;
import jakarta.validation.Valid;
import com.caredesk.caredesk.security.CustomUserDetails;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;

// REST Controller handling administrative staff account operations
/** Exposes administrator-only staff management using DTOs that omit password hashes. */
@RestController
@RequestMapping("/api/users")
public class UsersController {

    // Injecting UsersService dependency
    private final UsersService usersService;

    // Explicit constructor injection
    public UsersController(UsersService usersService) {
        this.usersService = usersService;
    }

    // Handles POST requests to /api/users to create user profile using UserDto.Request
    /** Creates a staff account with the supplied role and a hashed password. */
    @PostMapping
    public UserDto.Response create(
            @AuthenticationPrincipal CustomUserDetails actor,
            @Valid
            @RequestBody
            UserDto.Request request) {
        return usersService.create(actor.getId(), request);
    }

    // Handles GET requests to /api/users returning all user profiles as UserDto.Response objects
    /** Lists staff accounts, including soft-deleted accounts. */
    @GetMapping
    public List<UserDto.Response> findAll() {
        return usersService.findAll();
    }

    // Handles GET requests to /api/users/{id} for retrieving a specific user by ID
    /** Retrieves staff account details by user ID. */
    @GetMapping("/{id}")
    public UserDto.Response findById(@PathVariable Long id) {
        return usersService.findById(id);
    }

    // Handles GET requests to /api/users/doctors returning staff users filtered by DOCTOR role
    /** Returns the administrative doctor list. Staff workflows use the separate doctor directory. */
    @GetMapping("/doctors")
    public List<UserDto.Response> findDoctors() {
        return usersService.findDoctors();
    }

    // Handles PUT requests to /api/users/{id} for updating user profile details
    /** Updates staff details and their assigned role, subject to administrator safeguards. */
    @PutMapping("/{id}")
    public UserDto.Response update(
            @AuthenticationPrincipal CustomUserDetails actor,
            @PathVariable Long id,
            @Valid
            @RequestBody
            UserDto.Request request) {
        return usersService.update(actor.getId(), id, request);
    }

    // Handles DELETE requests to /api/users/{id} for removing a user account
    /** Deactivates a staff account while preserving its appointment and schedule references. */
    @DeleteMapping("/{id}")
    @ResponseStatus(org.springframework.http.HttpStatus.NO_CONTENT)
    public void delete(@AuthenticationPrincipal CustomUserDetails actor, @PathVariable Long id) {
        usersService.deactivate(actor.getId(), id);
    }
}
