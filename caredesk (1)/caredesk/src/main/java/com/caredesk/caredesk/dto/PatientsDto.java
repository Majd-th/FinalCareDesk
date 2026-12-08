package com.caredesk.caredesk.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Past;
import jakarta.validation.constraints.Size;
import lombok.Builder;
import lombok.Data;

import java.time.LocalDate;

public class PatientsDto {

    @Data
    public static class RegistrationRequest {
        @NotBlank(message = "National ID is required")
        @Size(max = 50)
        private String nationalId;

        @NotBlank(message = "Full name is required")
        @Size(max = 255)
        private String fullName;

        @NotNull(message = "Date of birth is required")
        @Past(message = "Date of birth must be in the past")
        private LocalDate dateOfBirth;

        @NotNull(message = "Phone number must be supplied")
        @Size(max = 255)
        private String phoneNumber;
        private String allergies;
    }

    @Data
    @Builder
    public static class Response {
        private Long patientId;
        private String nationalId;
        private String fullName;
        private LocalDate dateOfBirth;
        private String phoneNumber;
        private String allergies;
        private String status;
        private String message;
    }
}
