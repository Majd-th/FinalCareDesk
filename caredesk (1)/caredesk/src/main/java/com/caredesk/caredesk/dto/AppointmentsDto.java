package com.caredesk.caredesk.dto;

import lombok.*;
import jakarta.validation.constraints.*;
import java.time.OffsetDateTime;

public class AppointmentsDto {
    @Data @NoArgsConstructor @AllArgsConstructor @Builder
    public static class BookingRequest {
        @NotNull @Positive private Long patientId;
        @NotNull @Positive private Long doctorId;
        @NotNull private OffsetDateTime appointmentTime;
        @NotNull @Min(1) private Integer durationMinutes;
    }

    @Data @NoArgsConstructor @AllArgsConstructor @Builder
    public static class Response {
        private Long id;
        private Long patientId;
        private String patientName;
        private Long doctorId;
        private String doctorName;
        private OffsetDateTime appointmentTime;
        private Integer durationMinutes;
        private String status;

        private Long version;
    }
    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class StatusUpdateRequest {

        @NotBlank
        private String status;

        @NotNull
        @Min(0)
        private Long version;
    }
}

