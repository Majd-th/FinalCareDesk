package com.caredesk.caredeskdesktop.api;


public record LoginRequest(
        String email,
        String password
) {}