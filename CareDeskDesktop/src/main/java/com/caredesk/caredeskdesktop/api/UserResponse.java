package com.caredesk.caredeskdesktop.api;

public record UserResponse(
        Long userId,
        String email,
        String fullName,
        String role,
        boolean active
) {
    public UserResponse(Long userId, String email, String fullName, String role) {
        this(userId, email, fullName, role, true);
    }
}
