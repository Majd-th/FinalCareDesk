package com.caredesk.caredesk.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Builder;
import lombok.Data;

public class MedicalNotesDto {

    @Data
    public static class CreateRequest {
        @NotBlank(message = "Diagnosis cannot be blank")
        private String diagnosis;

        private String prescription;
    }

    @Data
    @Builder
    public static class Response {
        private Long noteId;
        private Long appointmentId;
        private String diagnosis;
        private String prescription;
        private String newStatus;
    }
}
