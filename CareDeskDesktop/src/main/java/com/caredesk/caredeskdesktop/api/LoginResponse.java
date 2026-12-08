package com.caredesk.caredeskdesktop.api;


public record LoginResponse(
        Long id,
        String email,
        String fullName,
        String role,
        String token
) {}