package com.caredesk.caredesk.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

public class UserDto {
    public record DoctorDirectoryEntry(Long userId, String fullName) {}

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Request {
        @jakarta.validation.constraints.NotBlank
        @jakarta.validation.constraints.Email
        @jakarta.validation.constraints.Size(max = 255)
        private String email;
        @lombok.ToString.Exclude
        @jakarta.validation.constraints.Size(min = 12, max = 72)
        private String password;
        @jakarta.validation.constraints.NotBlank
        @jakarta.validation.constraints.Size(max = 255)
        private String fullName;
        @jakarta.validation.constraints.Positive
        private Integer roleId;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Response {
        private Long userId;
        private String email;
        private String fullName;
        private String role;
        private boolean active;
    }
}
